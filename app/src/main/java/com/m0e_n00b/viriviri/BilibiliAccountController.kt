package com.m0e_n00b.viriviri

import android.content.Context
import android.os.SystemClock
import android.webkit.CookieManager
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal enum class LoginPurpose { SMS, PASSWORD, RISK_SMS }
internal data class AccountUiState(
    val account: BilibiliAccount? = null,
    val sessionRevision: Long = 0,
    val busy: Boolean = false,
    val captcha: LoginCaptcha? = null,
    val purpose: LoginPurpose? = null,
    val webPage: String? = null,
    val webAttemptId: Long = 0,
    val error: String? = null,
    val message: String? = null,
    val smsWaitSeconds: Int = 0,
    val hasSession: Boolean = false,
    val riskPhone: String? = null,
)

/** One process-wide account owner. Jobs use isolated cookies until /nav confirms success. */
internal class BilibiliAccountController(context: Context, private val onSessionChanged: () -> Unit) {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private val vault = BilibiliSessionVault(context.applicationContext)
  private val identity by lazy { BilibiliAppIdentity(context.applicationContext) }
  private val io = Dispatchers.IO.limitedParallelism(1)
  private val mutableState = MutableStateFlow(AccountUiState())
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
  // Persist account transitions in order even when the form is disposed immediately after logout.
  private val writes = Channel<Pair<Long, BilibiliCookies?>>(Channel.UNLIMITED)

  init {
    // Native encrypted storage is the restoration source, not a leftover Chromium login.
    runCatching { CookieManager.getInstance().removeAllCookies(null) }
    scope.launch {
      for ((id, cookies) in writes) {
        try { withContext(io) { if (cookies == null) vault.clear() else vault.write(cookies) } }
        catch (e: Exception) {
          if (id == generation) mutableState.value = state.value.copy(hasSession = cookies == null || state.value.hasSession,
              error = if (cookies == null) "本地会话清理失败，请重试退出登录" else "会话保存失败，本次登录仅在当前进程有效")
        }
      }
    }
    restore()
  }
  fun cookieHeader(url: String): String? = session.header(url)
  fun engagementSession(): EngagementSession? {
    val account = state.value.account ?: return null
    val revision = sessionRevision
    return EngagementSession(account.uid, revision, session.copy()) {
      sessionRevision == revision && state.value.sessionRevision == revision && state.value.account?.uid == account.uid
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
              message = "本次登录需要验证绑定手机号")
        }
      }
      catch (e: LoginNeedsVerification) {
        if (id == generation) mutableState.value = state.value.copy(webPage = e.page, webAttemptId = id, captcha = null,
            message = "请在官方页面完成安全验证；将自动核对登录，未返回时可点击“验证完成”")
      } catch (e: Exception) {
        if (id == generation) mutableState.value = state.value.copy(captcha = null,
            error = (e as? LoginFailure)?.userMessage ?: "登录未完成，请重试")
      } finally {
        if (id == generation) mutableState.value = state.value.copy(busy = false)
      }
    }
  }

  fun restore() = operation { id ->
    val saved = withContext(io) { vault.read() }
    if (id != generation) return@operation
    session = saved
    ++sessionRevision
    mutableState.value = state.value.copy(account = null, sessionRevision = sessionRevision)
    val exists = saved.header("https://api.bilibili.com/")?.contains("SESSDATA=") == true
    mutableState.value = state.value.copy(hasSession = exists)
    if (!exists) return@operation
    try {
      val profile = withContext(io) { BilibiliLoginApi(saved).account() }
      if (id == generation) {
        mutableState.value = state.value.copy(account = profile)
        onSessionChanged()
      }
    } catch (e: LoginFailure) {
      if (e.expired && id == generation) {
        writes.trySend(id to null)
        session = BilibiliCookies()
        ++sessionRevision
        mutableState.value = state.value.copy(hasSession = false, account = null, sessionRevision = sessionRevision)
        onSessionChanged()
      }
      throw e
    }
  }

  fun sendSms(phone: String, captcha: LoginCaptcha? = null, answer: CaptchaAnswer? = null) {
    if (state.value.busy || SystemClock.elapsedRealtime() < smsNextSend) return
    if (captcha != null && state.value.captcha?.id != captcha.id) return
    if (captcha == null) attempt = BilibiliLoginApi(BilibiliCookies(), identity)
    val client = attempt ?: return
    mutableState.value = state.value.copy(captcha = null, purpose = LoginPurpose.SMS)
    operation { id ->
      if (!phone.matches(Regex("1[0-9]{10}"))) throw LoginFailure("请输入中国大陆 11 位手机号")
      val key = withContext(io) { client.sendSms(phone, captcha, answer) }
      if (id != generation) return@operation
      smsKey = key; smsPhone = phone; smsExpires = SystemClock.elapsedRealtime() + 300000
      smsNextSend = SystemClock.elapsedRealtime() + 60000
      mutableState.value = state.value.copy(message = "验证码已发送，5 分钟内有效")
      startSmsCountdown()
    }
  }

  fun loginSms(phone: String, code: String) {
    if (state.value.busy) return
    val client = attempt ?: BilibiliLoginApi(BilibiliCookies(), identity)
    operation { id ->
      val key = smsKey?.takeIf { phone == smsPhone && SystemClock.elapsedRealtime() < smsExpires }
          ?: throw LoginFailure("请先为当前手机号获取验证码")
      if (!code.matches(Regex("[0-9]{4,8}"))) throw LoginFailure("请输入收到的短信验证码")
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
      if (username.isBlank() || password.isEmpty()) throw LoginFailure("请输入账号和密码")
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
      mutableState.value = state.value.copy(message = "安全验证码已发送，5 分钟内有效")
      startSmsCountdown()
    }
  }

  fun verifyRiskSms(code: String) {
    if (state.value.busy) return
    val client = attempt ?: return
    val challenge = risk ?: return
    operation { id ->
      val key = riskKey?.takeIf { SystemClock.elapsedRealtime() < riskExpires }
          ?: throw LoginFailure("请先获取安全验证码")
      if (!code.matches(Regex("[0-9]{4,8}"))) throw LoginFailure("请输入收到的安全验证码")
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

  private fun finishLogin(id: Long, client: BilibiliLoginApi, account: BilibiliAccount) {
    if (id != generation) return
    session = client.cookies.copy()
    ++sessionRevision
    writes.trySend(id to session.copy())
    attempt = null; smsKey = null; smsPhone = null; risk = null; riskKey = null
    mutableState.value = AccountUiState(account = account, sessionRevision = sessionRevision, busy = true, hasSession = true, message = "登录成功")
    onSessionChanged()
  }

  fun cancelChallenge() {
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
        message = "可在官方页面登录，完成后自动核对；未返回时可点击“验证完成”")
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
        if (id == generation) mutableState.value = state.value.copy(message = "请继续完成网页验证，完成后可点击“验证完成”")
      }
    }
  }
  fun logout() {
    cancelChallenge(); session = BilibiliCookies(); smsKey = null; smsPhone = null
    ++sessionRevision
    CookieManager.getInstance().removeAllCookies(null)
    writes.trySend(generation to null)
    mutableState.value = AccountUiState(sessionRevision = sessionRevision, message = "已退出登录", smsWaitSeconds = state.value.smsWaitSeconds)
    onSessionChanged()
  }
}
