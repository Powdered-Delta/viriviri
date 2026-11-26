package com.m0e_n00b.viriviri

import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.KeyFactory
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import javax.crypto.Cipher
import org.json.JSONObject

internal const val BILIBILI_WEB_LOGIN = "https://passport.bilibili.com/login"
internal const val BILIBILI_AUTH_UA = "Mozilla/5.0 AppleWebKit/537.36 Chrome/124.0.0.0 Safari/537.36"
internal data class BilibiliAccount(
    val uid: Long, val name: String, val vip: Boolean,
    val coins: Double? = null, val experience: Long? = null, val nextLevelExperience: Long? = null,
    val avatarUrl: String? = null,
)
internal data class LoginCaptcha(val id: Long, val token: String, val gt: String, val challenge: String)
internal class CaptchaAnswer(val challenge: String, val validate: String, val seccode: String)
internal class LoginFailure(
    @androidx.annotation.StringRes val messageRes: Int,
    val expired: Boolean = false,
    val platformCode: Int? = null,
) : Exception(platformCode?.let { "Bilibili sign-in error $it" })
internal class LoginNeedsVerification(val page: String) : Exception("需要安全验证")
internal class LoginCaptchaRequired(val captcha: LoginCaptcha) : Exception("需要人机验证")
internal class LoginRisk(val page: String, val token: String, val requestId: String,
    val source: String, val phone: String)
internal class LoginRiskRequired(val risk: LoginRisk) : Exception("需要验证绑定手机号")

internal fun requireBilibiliSignIn(data: JSONObject) {
  when (data.opt("isLogin")) {
    true -> Unit
    false -> throw LoginFailure(R.string.account_expired, expired = true)
    else -> throw LoginFailure(R.string.account_invalid_status)
  }
}

/** Independent Kotlin adapter for the App login flow used by PiliPlus. IO thread only. */
internal class BilibiliLoginApi(val cookies: BilibiliCookies, private val identity: BilibiliAppIdentity? = null) {
  private val passport = "https://passport.bilibili.com"
  private fun client() = requireNotNull(identity)
  fun preCaptcha(): LoginCaptcha {
    val data = checked(request("$passport/x/safecenter/captcha/pre", emptyMap()))
    return captcha(data.optString("recaptcha_token"), data.optString("gee_gt"), data.optString("gee_challenge"))
  }

  fun sendSms(phone: String, captcha: LoginCaptcha? = null, answer: CaptchaAnswer? = null): String {
    val fields = client().common() + proof(captcha, answer) + mapOf("cid" to "86", "tel" to phone,
        "login_session_id" to BilibiliAppProtocol.md5(client().buvid + System.currentTimeMillis()))
    val root = appRequest("/x/passport-login/sms/send", fields)
    val challengePage = root.optJSONObject("data")?.optString("recaptcha_url").orEmpty()
    if (root.optInt("code") == -105 || (root.optInt("code") == 0 && challengePage.isNotBlank())) {
      throw LoginCaptchaRequired(captchaFromUrl(challengePage) ?: preCaptcha())
    }
    return checked(root).getString("captcha_key").takeIf { it.isNotEmpty() }
        ?: throw LoginFailure(R.string.account_sms_failed)
  }

  fun loginSms(phone: String, code: String, key: String) {
    val publicKey = checked(request("$passport/x/passport-login/web/key")).getString("key")
    val fields = client().common() + client().device() + mapOf(
        "cid" to "86", "tel" to phone, "code" to code, "captcha_key" to key,
        "dt" to BilibiliAppProtocol.component(encrypt(publicKey, client().nonce())),
        "from_pv" to "main.my-information.my-login.0.click",
        "from_url" to BilibiliAppProtocol.component("bilibili://user_center/mine"))
    importLogin(checked(appRequest("/x/passport-login/login/sms", fields)))
  }

  fun loginPassword(username: String, password: String, captcha: LoginCaptcha? = null, answer: CaptchaAnswer? = null) {
    val key = checked(request("$passport/x/passport-login/web/key"))
    val fields = client().common() + client().device() + proof(captcha, answer) + mapOf(
        "username" to username, "password" to encrypt(key.getString("key"), key.getString("hash") + password),
        "dt" to BilibiliAppProtocol.component(encrypt(key.getString("key"), client().nonce())),
        "permission" to "ALL", "from_pv" to "main.homepage.avatar-nologin.all.click",
        "from_url" to BilibiliAppProtocol.component("bilibili://pegasus/promo"))
    val root = appRequest("/x/passport-login/oauth2/login", fields)
    if (root.optInt("code") == -105) throw LoginCaptchaRequired(
        captchaFromUrl(root.optJSONObject("data")?.optString("url").orEmpty()) ?: preCaptcha())
    importLogin(checked(root))
  }

  fun sendRiskSms(risk: LoginRisk, captcha: LoginCaptcha, answer: CaptchaAnswer): String =
      checked(request("$passport/x/safecenter/common/sms/send", BilibiliAppProtocol.sign(
          proof(captcha, answer) + mapOf("disable_rcmd" to "0", "sms_type" to "loginTelCheck", "tmp_code" to risk.token)),
          risk.page)).getString("captcha_key")

  fun verifyRiskSms(risk: LoginRisk, code: String, key: String) {
    val oauthCode = checked(request("$passport/x/safecenter/login/tel/verify", BilibiliAppProtocol.sign(mapOf(
        "type" to "loginTelCheck", "code" to code, "tmp_code" to risk.token,
        "request_id" to risk.requestId, "source" to risk.source, "captcha_key" to key)), risk.page)).getString("code")
    importLogin(checked(appRequest("/x/passport-login/oauth2/access_token", client().common() + mapOf(
        "code" to oauthCode, "grant_type" to "authorization_code"))))
  }

  fun account(): BilibiliAccount {
    val data = checked(request("https://api.bilibili.com/x/web-interface/nav"))
    requireBilibiliSignIn(data)
    val level = data.optJSONObject("level_info")
    return BilibiliAccount(data.getLong("mid"), data.getString("uname"), data.optInt("vipStatus") == 1,
        data.optDouble("money").takeIf { it.isFinite() && it >= 0 },
        level?.optLong("current_exp", -1)?.takeIf { it >= 0 },
        level?.optLong("next_exp", -1)?.takeIf { it > 0 },
        avatarUrl = data.profileText("face"))
  }

  private fun importLogin(data: JSONObject) {
    if (data.optInt("status") == 2) {
      val page = data.optString("url")
      if (!safePassportPage(page)) throw LoginFailure(R.string.account_requires_official)
      val query = query(page)
      val token = query["tmp_token"] ?: throw LoginNeedsVerification(page)
      val info = checked(request("$passport/x/safecenter/user/info?tmp_code=${BilibiliAppProtocol.component(token)}"))
          .optJSONObject("account_info")
      if (info?.optBoolean("tel_verify") != true) throw LoginNeedsVerification(page)
      throw LoginRiskRequired(LoginRisk(page, token, query["request_id"] ?: throw LoginNeedsVerification(page),
          query["source"] ?: "risk", info.optString("hide_tel")))
    }
    val list = data.optJSONObject("cookie_info")?.optJSONArray("cookies")
        ?: throw LoginFailure(R.string.account_missing_session)
    for (i in 0 until list.length()) {
      val item = list.getJSONObject(i)
      val expires = item.optLong("expires")
      val ttl = if (expires > 0) (expires - System.currentTimeMillis() / 1000).coerceAtLeast(0) else 180L * 86400
      cookies.accept(passport, listOf("${item.getString("name")}=${item.getString("value")}; Domain=.bilibili.com; Path=/; Secure; HttpOnly; Max-Age=$ttl"))
    }
    if (cookies.header("https://api.bilibili.com/")?.contains("SESSDATA=") != true)
      throw LoginFailure(R.string.account_incomplete_session)
  }

  private fun encrypt(pem: String, text: String): String {
    val der = pem.replace("-----BEGIN PUBLIC KEY-----", "").replace("-----END PUBLIC KEY-----", "").replace(Regex("\\s"), "")
    val rsa = KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(Base64.getDecoder().decode(der)))
    val cipher = Cipher.getInstance("RSA/ECB/PKCS1Padding").apply { init(Cipher.ENCRYPT_MODE, rsa) }
    return Base64.getEncoder().encodeToString(cipher.doFinal(text.toByteArray(Charsets.UTF_8)))
  }
  private fun proof(captcha: LoginCaptcha?, answer: CaptchaAnswer?): Map<String, String> {
    if (captcha == null || answer == null) return emptyMap()
    require(answer.challenge.length in 1..512 && answer.validate.length in 1..512 && answer.seccode.length in 1..600)
    return mapOf("recaptcha_token" to captcha.token, "gee_challenge" to answer.challenge,
        "gee_validate" to answer.validate, "gee_seccode" to answer.seccode)
  }
  private fun captcha(token: String, gt: String, challenge: String): LoginCaptcha {
    if (token.isBlank() || gt.isBlank() || challenge.isBlank()) throw LoginFailure(R.string.account_captcha_failed)
    return LoginCaptcha(0, token, gt, challenge)
  }
  private fun captchaFromUrl(url: String): LoginCaptcha? {
    if (!safePassportPage(url)) return null
    val q = query(url)
    return runCatching { captcha(q["recaptcha_token"].orEmpty(), q["gee_gt"].orEmpty(), q["gee_challenge"].orEmpty()) }.getOrNull()
  }
  private fun query(url: String): Map<String, String> = URI(url).rawQuery.orEmpty().split('&').mapNotNull {
    val pair = it.split('=', limit = 2)
    if (pair.size != 2) null else URLDecoder.decode(pair[0], "UTF-8") to URLDecoder.decode(pair[1], "UTF-8")
  }.toMap()
  private fun appRequest(path: String, fields: Map<String, String>): JSONObject =
      request(passport + path, BilibiliAppProtocol.sign(fields), app = true)
  private fun checked(root: JSONObject): JSONObject {
    val code = root.optInt("code", -1)
    if (code != 0) throw LoginFailure(when (code) {
      -101 -> R.string.account_expired
      -629, -653 -> R.string.account_invalid_credentials
      1002 -> R.string.account_invalid_phone_format
      1006 -> R.string.account_invalid_sms
      1007 -> R.string.account_sms_expired
      1003, 86203 -> R.string.account_sms_rate_limit
      -105, 2400, 2406, -662 -> R.string.account_captcha_expired
      -2100 -> R.string.account_requires_official
      else -> throw LoginFailure(R.string.account_sign_in_code, platformCode = code)
    }, expired = code == -101)
    return root.optJSONObject("data") ?: throw LoginFailure(R.string.account_invalid_response)
  }
  private fun request(url: String, form: Map<String, String>? = null,
      referer: String = BILIBILI_WEB_LOGIN, app: Boolean = false): JSONObject {
    require(isBilibiliHttps(url))
    val connection = URL(url).openConnection() as HttpURLConnection
    try {
      connection.connectTimeout = 15000; connection.readTimeout = 15000
      connection.instanceFollowRedirects = false
      connection.setRequestProperty("User-Agent", if (app) BilibiliAppProtocol.USER_AGENT else BILIBILI_AUTH_UA)
      connection.setRequestProperty("Referer", referer); connection.setRequestProperty("Origin", passport)
      if (app) {
        connection.setRequestProperty("buvid", client().buvid)
        connection.setRequestProperty("env", "prod"); connection.setRequestProperty("app-key", "android_hd")
      }
      cookies.header(url)?.let { connection.setRequestProperty("Cookie", it) }
      if (form != null) {
        connection.requestMethod = "POST"; connection.doOutput = true
        connection.setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
        val body = form.entries.joinToString("&") { URLEncoder.encode(it.key, "UTF-8") + "=" + URLEncoder.encode(it.value, "UTF-8") }
        connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
      }
      if (connection.responseCode !in 200..299) throw LoginFailure(R.string.account_service_unavailable)
      connection.headerFields.entries.filter { it.key.equals("Set-Cookie", true) }.forEach { cookies.accept(url, it.value) }
      return connection.inputStream.bufferedReader().use { JSONObject(it.readText()) }
    } catch (e: LoginFailure) { throw e }
    catch (e: Exception) { throw LoginFailure(R.string.account_connection_failed) }
    finally { connection.disconnect() }
  }
}

internal fun safePassportPage(url: String): Boolean = isBilibiliHttps(url) &&
    runCatching { URI(url).host == "passport.bilibili.com" }.getOrDefault(false)
