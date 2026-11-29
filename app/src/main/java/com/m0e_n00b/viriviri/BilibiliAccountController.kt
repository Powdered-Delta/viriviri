package com.m0e_n00b.viriviri

import android.content.Context
import android.os.SystemClock
import android.webkit.CookieManager
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal enum class LoginPurpose { SMS, PASSWORD, RISK_SMS }
internal data class AccountUiState(
    val account: BilibiliAccount? = null,
    val savedInteractionUid: Long? = null,
    val sessionRevision: Long = 0,
    val busy: Boolean = false,
    val captcha: LoginCaptcha? = null,
    val purpose: LoginPurpose? = null,
    val webPage: String? = null,
    val webAttemptId: Long = 0,
    val error: LoginFailure? = null,
    @androidx.annotation.StringRes val message: Int? = null,
    val smsWaitSeconds: Int = 0,
    val hasSession: Boolean = false,
    val guestMode: Boolean = false,
    val restoring: Boolean = false,
    @androidx.annotation.StringRes val restoreError: Int? = null,
    val riskPhone: String? = null,
) {
  val interactionUid: Long? get() = if (guestMode) savedInteractionUid else account?.uid
  val cloudHistoryUid: Long? get() = if (guestMode) null else account?.uid
}

/** One process-wide account owner. Jobs use isolated cookies until /nav confirms success. */
internal class BilibiliAccountController(context: Context, private val onSessionChanged: () -> Unit) {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private val vault = BilibiliSessionVault(context.applicationContext)
  private val identity by lazy { BilibiliAppIdentity(context.applicationContext) }
  private val io = Dispatchers.IO.limitedParallelism(1)
  private val preferences = context.getSharedPreferences("account_mode", Context.MODE_PRIVATE)
  private val mutableState = MutableStateFlow(AccountUiState(guestMode = preferences.getBoolean("guest", false)))
  private var verifiedAccount: BilibiliAccount? = null
  private var restoreJob: Job? = null
  private var restoreGeneration = 0L
  private var committing = false
  val state = mutableState.asStateFlow()
  @Volatile private var session = BilibiliCookies()
  private var attempt: BilibiliLoginApi? = null
  private var job: Job? = null
  private var generation = 0L
  @Volatile private var sessionRevision = 0L
  private var smsKey: String? = null
  private var smsPhone: String? = null
  private var smsExpires = 0L
  private var smsNextSend = 0L
  private var risk: LoginRisk? = null
  private var riskKey: String? = null
  private var riskExpires = 0L
  init {
    // Native encrypted storage is the restoration source.
    runCatching { CookieManager.getInstance().removeAllCookies(null) }
    restore()
  }

  fun cookieHeader(url: String): String? =
      if (state.value.guestMode) null else session.header(url)

  fun setGuestMode(enabled: Boolean): Boolean {
    if (state.value.guestMode == enabled || state.value.busy) return false
    val needsRestore = if (enabled) state.value.restoring && !state.value.hasSession else verifiedAccount == null
    if (enabled && state.value.restoring) cancelRestore()
    ++sessionRevision
    mutableState.value = state.value.copy(
        guestMode = enabled, account = verifiedAccount.takeUnless { enabled }, sessionRevision = sessionRevision,
    )
    preferences.edit().putBoolean("guest", enabled).apply()
    if (needsRestore) restore()
    onSessionChanged()
    return true
  }

  fun engagementSession(): EngagementSession? = captureSession { it.interactionUid }
  fun historySession(): EngagementSession? = captureSession { it.cloudHistoryUid }

  private fun captureSession(actor: (AccountUiState) -> Long?): EngagementSession? {
    val snapshot = state.value
    val uid = actor(snapshot) ?: return null
    val revision = snapshot.sessionRevision
    if (sessionRevision != revision) return null
    return EngagementSession(uid, revision, session.copy()) {
      val current = state.value
      sessionRevision == revision && current.sessionRevision == revision && actor(current) == uid
    }
  }

  private fun operation(block: suspend (Long) -> Unit) {
    job?.cancel()
    val id = ++generation
    mutableState.value = state.value.copy(busy = true, error = null, message = null)
    job = scope.launch {
      try { block(id) }
      catch (e: CancellationException) { throw e }
      catch (e: LoginCaptchaRequired) {
        if (id == generation) mutableState.value = state.value.copy(captcha = e.captcha.copy(id = id))
      } catch (e: LoginRiskRequired) {
        if (id == generation) {
          risk = e.risk; riskKey = null
          mutableState.value = state.value.copy(captcha = null, riskPhone = e.risk.phone,
              message = R.string.account_verify_linked_phone)
        }
      }
      catch (e: LoginNeedsVerification) {
        if (id == generation) mutableState.value = state.value.copy(webPage = e.page, webAttemptId = id, captcha = null,
            message = R.string.account_verify_web_prompt)
      } catch (e: Exception) {
        if (id == generation) mutableState.value = state.value.copy(captcha = null,
            error = e as? LoginFailure ?: LoginFailure(R.string.account_sign_in_retry))
      } finally {
        if (id == generation) mutableState.value = state.value.copy(busy = false)
      }
    }
  }

  private fun cancelRestore() {
    ++restoreGeneration
    restoreJob?.cancel()
    restoreJob = null
    mutableState.value = state.value.copy(restoring = false, restoreError = null)
  }

  fun restore() = restore(verifyForInteraction = false)
  fun verifySavedAccount() = restore(verifyForInteraction = true)

  private fun restore(verifyForInteraction: Boolean) {
    if (restoreJob?.isActive == true || committing) return
    val id = ++restoreGeneration
    mutableState.value = state.value.copy(restoring = true, restoreError = null)
    restoreJob = scope.launch {
      try {
        val stored = withContext(io) { vault.read() }
        if (id != restoreGeneration) return@launch
        val saved = stored.cookies
        val exists = saved.value("SESSDATA", BILIBILI_NAV_URL) != null
        if (!exists) {
          if (saved.hasStoredSession()) throw LoginFailure(R.string.account_session_expired, expired = true)
          if (verifiedAccount != null) throw LoginFailure(R.string.account_session_unreadable)
          mutableState.value = state.value.copy(hasSession = false, savedInteractionUid = null)
          return@launch
        }
        if (verifiedAccount == null) session = saved
        mutableState.value = state.value.copy(hasSession = true, savedInteractionUid = verifiedAccount?.uid ?: stored.uid)
        if (state.value.guestMode && !verifyForInteraction) return@launch
        suspend fun readProfile() = withContext(io) {
          ensureActive()
          if (state.value.guestMode && !verifyForInteraction) throw CancellationException()
          BilibiliLoginApi(saved).account()
        }
        val profile = try {
          readProfile()
        } catch (failure: LoginFailure) {
          if (failure.expired) throw failure
          delay(500)
          readProfile()
        }
        if (id != restoreGeneration) return@launch
        val changed = verifiedAccount?.uid != profile.uid
        session = saved
        verifiedAccount = profile
        if (changed) ++sessionRevision
        mutableState.value = state.value.copy(
            account = profile.takeUnless { state.value.guestMode }, savedInteractionUid = profile.uid,
            sessionRevision = sessionRevision,
        )
        if (changed && !state.value.guestMode) onSessionChanged()
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (error: Exception) {
        if (id != restoreGeneration) return@launch
        if (error is LoginFailure && error.expired) {
          session = BilibiliCookies()
          verifiedAccount = null
          ++sessionRevision
          mutableState.value = state.value.copy(account = null, savedInteractionUid = null, hasSession = false, sessionRevision = sessionRevision,
              restoreError = error.messageRes)
          if (!state.value.guestMode) onSessionChanged()
        } else {
          mutableState.value = state.value.copy(restoreError = R.string.account_restore_retry)
        }
      } finally {
        if (id == restoreGeneration) mutableState.value = state.value.copy(restoring = false)
      }
    }
  }

  fun sendSms(phone: String, captcha: LoginCaptcha? = null, answer: CaptchaAnswer? = null) {
    if (state.value.busy || SystemClock.elapsedRealtime() < smsNextSend) return
    if (captcha != null && state.value.captcha?.id != captcha.id) return
    if (captcha == null) attempt = BilibiliLoginApi(BilibiliCookies(), identity)
    val client = attempt ?: return
    mutableState.value = state.value.copy(captcha = null, purpose = LoginPurpose.SMS)
    operation { id ->
      if (!phone.matches(Regex("1[0-9]{10}"))) throw LoginFailure(R.string.account_phone_invalid)
      val key = withContext(io) { client.sendSms(phone, captcha, answer) }
      if (id != generation) return@operation
      smsKey = key; smsPhone = phone; smsExpires = SystemClock.elapsedRealtime() + 300000
      smsNextSend = SystemClock.elapsedRealtime() + 60000
      mutableState.value = state.value.copy(message = R.string.account_sms_sent)
      startSmsCountdown()
    }
  }

  fun loginSms(phone: String, code: String) {
    if (state.value.busy) return
    val client = attempt ?: BilibiliLoginApi(BilibiliCookies(), identity)
    operation { id ->
      val key = smsKey?.takeIf { phone == smsPhone && SystemClock.elapsedRealtime() < smsExpires }
          ?: throw LoginFailure(R.string.account_request_code_first)
      if (!code.matches(Regex("[0-9]{4,8}"))) throw LoginFailure(R.string.account_enter_sms)
      val profile = withContext(io) { client.loginSms(phone, code, key); client.account() }
      finishLogin(id, client, profile)
    }
  }

  fun loginPassword(username: String, password: String, captcha: LoginCaptcha? = null, answer: CaptchaAnswer? = null) {
    if (state.value.busy) return
    if (captcha != null && state.value.captcha?.id != captcha.id) return
    if (captcha == null) attempt = BilibiliLoginApi(BilibiliCookies(), identity)
    val client = attempt ?: return
    mutableState.value = state.value.copy(captcha = null, purpose = LoginPurpose.PASSWORD)
    operation { id ->
      if (username.isBlank() || password.isEmpty()) throw LoginFailure(R.string.account_credentials_required)
      val profile = withContext(io) { client.loginPassword(username.trim(), password, captcha, answer); client.account() }
      finishLogin(id, client, profile)
    }
  }

  fun beginRiskSms() {
    if (state.value.busy || state.value.smsWaitSeconds > 0 || risk == null) return
    val client = attempt ?: return
    mutableState.value = state.value.copy(purpose = LoginPurpose.RISK_SMS)
    operation { id ->
      val captcha = withContext(io) { client.preCaptcha() }
      if (id == generation) mutableState.value = state.value.copy(captcha = captcha.copy(id = id))
    }
  }

  fun sendRiskSms(captcha: LoginCaptcha, answer: CaptchaAnswer) {
    if (state.value.busy || state.value.captcha?.id != captcha.id) return
    val client = attempt ?: return
    val challenge = risk ?: return
    mutableState.value = state.value.copy(captcha = null)
    operation { id ->
      val key = withContext(io) { client.sendRiskSms(challenge, captcha, answer) }
      if (id != generation) return@operation
      riskKey = key; riskExpires = SystemClock.elapsedRealtime() + 300000
      smsNextSend = SystemClock.elapsedRealtime() + 60000
      mutableState.value = state.value.copy(message = R.string.account_security_sms_sent)
      startSmsCountdown()
    }
  }

  fun verifyRiskSms(code: String) {
    if (state.value.busy) return
    val client = attempt ?: return
    val challenge = risk ?: return
    operation { id ->
      val key = riskKey?.takeIf { SystemClock.elapsedRealtime() < riskExpires }
          ?: throw LoginFailure(R.string.account_request_security_first)
      if (!code.matches(Regex("[0-9]{4,8}"))) throw LoginFailure(R.string.account_enter_security)
      val profile = withContext(io) { client.verifyRiskSms(challenge, code, key); client.account() }
      finishLogin(id, client, profile)
    }
  }

  private fun startSmsCountdown() {
    scope.launch {
      while (SystemClock.elapsedRealtime() < smsNextSend) {
        mutableState.value = state.value.copy(smsWaitSeconds = ((smsNextSend - SystemClock.elapsedRealtime() + 999) / 1000).toInt())
        delay(1000)
      }
      mutableState.value = state.value.copy(smsWaitSeconds = 0)
    }
  }

  private suspend fun finishLogin(id: Long, client: BilibiliLoginApi, account: BilibiliAccount) {
    if (id != generation) return
    committing = true
    val cookies = client.cookies.copy()
    cancelRestore()
    try {
      withContext(NonCancellable + io) { vault.write(StoredBilibiliSession(cookies, account.uid)) }
    } catch (_: Exception) {
      throw LoginFailure(R.string.account_save_failed)
    } finally {
      committing = false
    }
    session = cookies
    verifiedAccount = account
    ++sessionRevision
    attempt = null; smsKey = null; smsPhone = null; risk = null; riskKey = null
    val guestMode = state.value.guestMode
    mutableState.value = AccountUiState(account = account.takeUnless { guestMode }, savedInteractionUid = account.uid,
        sessionRevision = sessionRevision, busy = true, hasSession = true, guestMode = guestMode, message = R.string.account_signed_in)
    if (!guestMode) onSessionChanged()
  }

  fun cancelChallenge() {
    if (committing) return
    ++generation; job?.cancel(); attempt = null; risk = null; riskKey = null
    mutableState.value = state.value.copy(busy = false, captcha = null, purpose = null, webPage = null, riskPhone = null, error = null)
  }
  fun phoneChanged() { smsKey = null; smsPhone = null }
  fun openWebLogin() {
    val page = risk?.page ?: BILIBILI_WEB_LOGIN
    val cookies = attempt?.cookies?.copy() ?: BilibiliCookies()
    cancelChallenge()
    attempt = BilibiliLoginApi(cookies, identity)
    mutableState.value = state.value.copy(webPage = page, webAttemptId = generation,
        message = R.string.account_sign_in_web_prompt)
  }
  fun webCookies(): String? = attempt?.cookies?.header("https://passport.bilibili.com/")
  fun completeWebLogin(expectedAttempt: Long, automatic: Boolean = false) {
    if (state.value.busy || state.value.webPage == null || state.value.webAttemptId != expectedAttempt) return
    val client = attempt ?: return
    val web = CookieManager.getInstance()
    // Import only Bilibili cookies from known origins; validate with /nav before publishing.
    for (host in listOf("passport.bilibili.com", "www.bilibili.com", "api.bilibili.com")) {
      web.getCookie("https://$host/")?.split(';')?.forEach {
        client.cookies.accept("https://$host/", listOf(it.trim() + "; Domain=.bilibili.com; Path=/; Secure; HttpOnly"))
      }
    }
    operation { id ->
      try {
        val profile = withContext(io) { client.account() }
        finishLogin(id, client, profile)
      } catch (e: LoginFailure) {
        if (!automatic || !e.expired) throw e
        if (id == generation) mutableState.value = state.value.copy(message = R.string.account_finish_web_verify)
      }
    }
  }
  fun logout() {
    if (committing || state.value.busy) return
    cancelChallenge()
    cancelRestore()
    operation {
      committing = true
      try {
        withContext(NonCancellable + io) { vault.clear() }
      } catch (_: Exception) {
        throw LoginFailure(R.string.account_sign_out_failed)
      } finally {
        committing = false
      }
      session = BilibiliCookies()
      verifiedAccount = null
      smsKey = null
      smsPhone = null
      ++sessionRevision
      runCatching { CookieManager.getInstance().removeAllCookies(null) }
      mutableState.value = AccountUiState(sessionRevision = sessionRevision, message = R.string.account_signed_out,
          smsWaitSeconds = state.value.smsWaitSeconds, guestMode = state.value.guestMode)
      if (!state.value.guestMode) onSessionChanged()
    }
  }
}
