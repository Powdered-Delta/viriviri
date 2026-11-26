package com.m0e_n00b.viriviri

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import java.io.File
import java.io.FileNotFoundException
import java.net.HttpCookie
import java.net.URI
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import org.json.JSONArray
import org.json.JSONObject

internal fun isBilibiliHttps(url: String): Boolean = runCatching {
  val uri = URI(url)
  uri.scheme == "https" && uri.userInfo == null && (uri.port == -1 || uri.port == 443) &&
      (uri.host == "bilibili.com" || uri.host?.endsWith(".bilibili.com") == true)
}.getOrDefault(false)

/** Private session material, never part of a UI data class or a diagnostic string. */
internal class BilibiliCookies {
  private class Entry(val name: String, val value: String, val domain: String,
      val path: String, val hostOnly: Boolean, val expires: Long)
  private val entries = mutableListOf<Entry>()

  @Synchronized fun accept(url: String, values: List<String>) {
    if (!isBilibiliHttps(url)) return
    val uri = URI(url)
    for (header in values) {
      val parsed = runCatching { HttpCookie.parse(header) }.getOrDefault(emptyList())
      for (cookie in parsed) {
        val domain = cookie.domain?.trimStart('.')?.lowercase() ?: uri.host
        if (domain != uri.host && !uri.host.endsWith(".$domain")) continue
        if (domain != "bilibili.com" && !domain.endsWith(".bilibili.com")) continue
        if (!cookie.name.matches(Regex("[A-Za-z0-9_]+")) || cookie.value.any { it <= ' ' || it == ';' }) continue
        val path = cookie.path?.takeIf { it.startsWith('/') } ?: "/"
        entries.removeAll { it.name == cookie.name && it.domain == domain && it.path == path }
        if (cookie.maxAge == 0L) continue
        val retention = if (cookie.name in CREDENTIALS) MAX_AGE_SECONDS else 86_400L
        val ttl = if (cookie.maxAge < 0) retention else cookie.maxAge.coerceAtMost(MAX_AGE_SECONDS)
        entries += Entry(cookie.name, cookie.value, domain, path, cookie.domain == null,
            System.currentTimeMillis() + ttl * 1000)
      }
    }
  }

  @Synchronized fun header(url: String): String? {
    if (!isBilibiliHttps(url)) return null
    val uri = URI(url)
    val path = uri.path.orEmpty().ifEmpty { "/" }
    return entries.filter { it.expires > System.currentTimeMillis() &&
        (uri.host == it.domain || (!it.hostOnly && uri.host.endsWith(".${it.domain}"))) &&
        (path == it.path || path.startsWith(it.path.trimEnd('/') + "/"))
    }.sortedByDescending { it.path.length }.joinToString("; ") { "${it.name}=${it.value}" }.ifEmpty { null }
  }

  @Synchronized fun hasStoredSession(): Boolean = entries.any { it.name == "SESSDATA" }

  /** Exact scoped lookup for protocol CSRF; never parse presentation headers. */
  @Synchronized fun value(name: String, url: String): String? {
    if (!isBilibiliHttps(url)) return null
    val uri = URI(url)
    val path = uri.path.orEmpty().ifEmpty { "/" }
    return entries.filter { it.name == name && it.expires > System.currentTimeMillis() &&
        (uri.host == it.domain || (!it.hostOnly && uri.host.endsWith(".${it.domain}"))) &&
        (path == it.path || path.startsWith(it.path.trimEnd('/') + "/"))
    }.maxByOrNull { it.path.length }?.value
  }

  @Synchronized fun encode(): ByteArray = JSONArray().apply {
    entries.filter { it.expires > System.currentTimeMillis() }.forEach {
      put(JSONObject().put("n", it.name).put("v", it.value).put("d", it.domain)
          .put("p", it.path).put("h", it.hostOnly).put("e", it.expires))
    }
  }.toString().toByteArray(Charsets.UTF_8)

  @Synchronized fun copy(): BilibiliCookies = decode(encode())

  companion object {
    private const val MAX_AGE_SECONDS = 180L * 86_400
    private val CREDENTIALS = setOf("SESSDATA", "bili_jct", "DedeUserID", "DedeUserID__ckMd5")

    fun decode(bytes: ByteArray): BilibiliCookies = BilibiliCookies().apply {
      val array = JSONArray(String(bytes, Charsets.UTF_8))
      for (i in 0 until array.length()) {
        val j = array.getJSONObject(i)
        val domain = j.getString("d")
        require(domain == "bilibili.com" || domain.endsWith(".bilibili.com"))
        entries += Entry(j.getString("n"), j.getString("v"), domain,
            j.getString("p"), j.getBoolean("h"), j.getLong("e"))
      }
    }
  }
}

internal class StoredBilibiliSession(val cookies: BilibiliCookies, val uid: Long? = null) {
  fun encode(): ByteArray = JSONObject().put("uid", requireNotNull(uid))
      .put("cookies", JSONArray(cookies.encode().toString(Charsets.UTF_8)))
      .toString().toByteArray(Charsets.UTF_8)

  companion object {
    fun decode(version: Int, bytes: ByteArray): StoredBilibiliSession = when (version) {
      1 -> BilibiliCookies.decode(bytes).let { cookies ->
        StoredBilibiliSession(cookies, cookies.value("DedeUserID", BILIBILI_NAV_URL)?.toLongOrNull()?.takeIf { it > 0 })
      }
      2 -> JSONObject(bytes.toString(Charsets.UTF_8)).let { data ->
        val uid = data.getLong("uid").also { require(it > 0) }
        StoredBilibiliSession(BilibiliCookies.decode(data.getJSONArray("cookies").toString().toByteArray(Charsets.UTF_8)), uid)
      }
      else -> error("Unsupported session format")
    }
  }
}

internal const val BILIBILI_NAV_URL = "https://api.bilibili.com/x/web-interface/nav"

/** Only encrypted bytes are persisted; excluded from Android backups by location. IO thread only. */
internal class BilibiliSessionVault(context: Context) {
  private val file = AtomicFile(File(context.noBackupFilesDir, "bilibili-session.bin"))
  private val alias = "viriviri.bilibili.session.v1"
  private fun key(): SecretKey {
    val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    (store.getKey(alias, null) as? SecretKey)?.let { return it }
    return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
      init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
          .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
    }.generateKey()
  }
  fun read(): StoredBilibiliSession {
    val bytes = try {
      file.readFully()
    } catch (error: FileNotFoundException) {
      if (file.baseFile.exists()) throw error
      return StoredBilibiliSession(BilibiliCookies())
    }
    require(bytes.size > 29 && bytes[0].toInt() in 1..2)
    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes.copyOfRange(1, 13)))
    return StoredBilibiliSession.decode(bytes[0].toInt(), cipher.doFinal(bytes.copyOfRange(13, bytes.size)))
  }
  fun write(session: StoredBilibiliSession) {
    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(Cipher.ENCRYPT_MODE, key())
    val bytes = byteArrayOf(2) + cipher.iv + cipher.doFinal(session.encode())
    val stream = file.startWrite()
    try { stream.write(bytes); file.finishWrite(stream) }
    catch (error: Exception) { file.failWrite(stream); throw error }
  }
  fun clear() {
    file.delete()
    check(!file.baseFile.exists()) { "Session removal failed" }
  }
}
