package com.m0e_n00b.viriviri

import android.content.Context
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Calendar

/** App protocol observed in PiliPlus; random identifiers, never hardware identifiers. */
internal class BilibiliAppIdentity(context: Context) {
  private val random = SecureRandom()
  val buvid: String
  val deviceId: String
  init {
    val preferences = context.getSharedPreferences("bilibili-login-client", Context.MODE_PRIVATE)
    buvid = preferences.getString("buvid", null) ?: run {
      val digest = ByteArray(16).also(random::nextBytes).hex()
      ("XY" + digest[2] + digest[12] + digest[22] + digest).also {
        preferences.edit().putString("buvid", it).apply()
      }
    }
    val bytes = ByteArray(31).also(random::nextBytes)
    val c = Calendar.getInstance()
    val time = listOf(c.get(Calendar.YEAR) / 100, c.get(Calendar.YEAR) % 100,
        c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH), c.get(Calendar.HOUR_OF_DAY),
        c.get(Calendar.MINUTE), c.get(Calendar.SECOND))
    time.forEachIndexed { i, v -> bytes[16 + i] = ((v / 10 shl 4) or (v % 10)).toByte() }
    deviceId = bytes.hex() + byteArrayOf(bytes.sumOf { it.toInt() and 255 }.toByte()).hex()
  }
  fun common(): Map<String, String> = mapOf(
      "build" to "2001100", "buvid" to buvid, "local_id" to buvid,
      "c_locale" to "zh_CN", "s_locale" to "zh_CN", "channel" to "master",
      "disable_rcmd" to "0", "mobi_app" to "android_hd", "platform" to "android",
      "statistics" to "{\"appId\":5,\"platform\":3,\"version\":\"2.0.1\",\"abtest\":\"\"}")
  fun device(): Map<String, String> = mapOf("bili_local_id" to deviceId, "device_id" to deviceId,
      "device" to "phone", "device_name" to "android_hd", "device_platform" to "Android")
  fun nonce(): String = ByteArray(8).also(random::nextBytes).hex()
}

internal object BilibiliAppProtocol {
  // Public android_hd client protocol identifiers, not account credentials.
  private const val APP_KEY = "dfca71928277209b"
  private const val APP_SALT = "b5475a8825547a4fc26c7d518eaaa02e"
  const val USER_AGENT = "Mozilla/5.0 BiliDroid/2.0.1 (bbcallen@gmail.com) os/android model/android_hd mobi_app/android_hd build/2001100 channel/master innerVer/2001100 osVer/15 network/2"
  fun component(text: String): String = URLEncoder.encode(text, "UTF-8").replace("+", "%20")
      .replace("%7E", "~").replace("%21", "!").replace("%27", "'").replace("%28", "(").replace("%29", ")")
  fun md5(text: String): String = MessageDigest.getInstance("MD5").digest(text.toByteArray(Charsets.UTF_8)).hex()
  fun sign(fields: Map<String, String>): Map<String, String> {
    val parameters = fields.filterKeys { it != "sign" } + mapOf(
        "appkey" to APP_KEY, "ts" to (System.currentTimeMillis() / 1000).toString())
    val query = parameters.toSortedMap().entries.joinToString("&") {
      component(it.key) + if (it.value.isEmpty()) "" else "=" + component(it.value)
    }
    return parameters + ("sign" to md5(query + APP_SALT))
  }
}

private fun ByteArray.hex(): String = joinToString("") { "%02x".format(it.toInt() and 255) }
