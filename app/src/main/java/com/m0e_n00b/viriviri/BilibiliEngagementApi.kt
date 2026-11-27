package com.m0e_n00b.viriviri

import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import org.json.JSONObject
import org.json.JSONArray
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Credentials remain protocol-only, including diagnostic rendering. */
internal class EngagementSession(val uid: Long, val revision: Long, private val cookies: BilibiliCookies, private val current: () -> Boolean) {
  fun requireCurrent() { if (!current()) throw EngagementFailure("账号已变化，请重新打开互动页面") }
  fun forAction(admitted: () -> Boolean) = EngagementSession(uid, revision, cookies) { current() && admitted() }
  fun header(url: String) = cookies.header(url)
  fun authenticatedHeader(url: String): String? =
      if (cookies.value("SESSDATA", url).isNullOrBlank()) null else header(url)
  fun csrf(url: String): String = cookies.value("bili_jct", url)?.takeIf { it.isNotBlank() }
      ?: throw EngagementFailure("登录会话缺少操作凭证，请重新登录")
  override fun toString() = "EngagementSession(redacted)"
}
internal class EngagementFailure(
    val readable: String,
    val commentsClosed: Boolean = false,
    val retryableRead: Boolean = false,
    val commentSignInRequired: Boolean = false,
) : Exception(readable)
internal class EngagementUnknown : Exception("操作结果未确认")
internal data class EngagementRelation(val liked: Boolean, val coins: Int, val favorite: Boolean)
internal data class FavoriteFolder(val id: Long, val title: String, val contains: Boolean)
internal data class VideoComment(val id: Long, val root: Long, val uid: Long, val name: String,
    val avatar: String?, val text: String, val created: Long?, val replies: Int?,
    val emotes: List<CommentEmote> = emptyList(), val pictures: List<CommentPicture> = emptyList(),
    val likeCount: Long? = null, val liked: Boolean? = null, val parent: Long? = null,
    val previews: List<VideoComment> = emptyList(), val sourcePage: Int = 1)
internal data class CommentPage(val comments: List<VideoComment>, val more: Boolean, val offset: String = "",
    val inputDisabled: Boolean = false, val inputHint: String? = null, val root: VideoComment? = null,
    val signInRequired: Boolean = false)

/** Cookie-only web protocol. No app access_key, device fingerprint, redirects or POST retry. */
internal class BilibiliEngagementApi(
    private val openConnection: (URL) -> HttpURLConnection = { it.openConnection() as HttpURLConnection },
) {
  private val base = "https://api.bilibili.com"
  private val commentSignInNotice = Regex("登录(?:后)?(?:才?(?:能|可以?)|即可)?查看(?:更多|全部|完整)?评论")
  // JSON coercion must never turn missing/fractional state into success, zero or false.
  private fun JSONObject.integer(name: String, allowString: Boolean = false): Long? {
    val value = opt(name)
    return when {
      value is Number -> runCatching { java.math.BigDecimal(value.toString()).longValueExact() }.getOrNull()
      allowString && value is String -> value.toLongOrNull()
      else -> null
    }
  }
  private fun JSONObject.text(name: String): String? = (opt(name) as? String)?.takeIf { it.isNotBlank() }
  private fun encoded(fields: Map<String, String>) = fields.entries.joinToString("&") {
    URLEncoder.encode(it.key, "UTF-8") + "=" + URLEncoder.encode(it.value, "UTF-8")
  }
  suspend fun deleteWatchHistory(key: String, session: EngagementSession) {
    require(key.matches(Regex("archive_[1-9][0-9]*")))
    request("/x/v2/history/delete", mapOf("kid" to key, "jsonp" to "jsonp"), session, write = true)
  }

  suspend fun clearWatchHistory(session: EngagementSession) {
    request("/x/v2/history/clear", mapOf("jsonp" to "jsonp"), session, write = true)
  }

  private suspend fun request(path: String, fields: Map<String, String>, session: EngagementSession?,
      write: Boolean = false, referer: String = "https://www.bilibili.com/",
      origin: String = "https://www.bilibili.com"): JSONObject = withContext(Dispatchers.IO) {
    val url = base + path + if (write || fields.isEmpty()) "" else "?" + encoded(fields)
    ensureActive()
    val form = if (write) encoded(fields + ("csrf" to (session ?: throw EngagementFailure("请先登录")).csrf(url))) else ""
    val connection = openConnection(URL(url))
    // Cancellation disconnects reads; writes continue to a terminal result and never auto-retry.
    suspendCancellableCoroutine { continuation ->
      continuation.invokeOnCancellation { connection.disconnect() }
      try {
        connection.connectTimeout = 15000; connection.readTimeout = 15000
        connection.instanceFollowRedirects = false
        connection.setRequestProperty("User-Agent", "Mozilla/5.0 AppleWebKit/537.36 Chrome/124.0.0.0 Safari/537.36")
        connection.setRequestProperty("Referer", referer)
        connection.setRequestProperty("Origin", origin)
        session?.header(url)?.let { connection.setRequestProperty("Cookie", it) }
        if (write) {
          connection.requestMethod = "POST"; connection.doOutput = true
          connection.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
          val bytes = form.toByteArray(Charsets.UTF_8)
          connection.setFixedLengthStreamingMode(bytes.size)
          requireNotNull(session).requireCurrent()
          connection.outputStream.use { output -> requireNotNull(session).requireCurrent(); output.write(bytes) }
        } else session?.requireCurrent()
        val status = connection.responseCode
        if (status != 200) {
          if (write) throw EngagementUnknown()
          throw EngagementFailure("请求失败（HTTP $status），请重试", retryableRead = status in 500..599)
        }
        val bytes = connection.inputStream.use { input ->
          val output = java.io.ByteArrayOutputStream()
          val buffer = ByteArray(8192)
          while (output.size() <= 2 * 1024 * 1024) {
            val count = input.read(buffer)
            if (count < 0) break
            output.write(buffer, 0, count)
          }
          output.toByteArray()
        }
        if (bytes.size > 2 * 1024 * 1024) throw if (write) EngagementUnknown() else EngagementFailure("响应过大，请稍后重试")
        val json = try { JSONObject(String(bytes, Charsets.UTF_8)) } catch (_: Exception) {
          throw if (write) EngagementUnknown() else EngagementFailure("响应无法读取，请重试")
        }
        val code = json.integer("code")?.takeIf { it in Int.MIN_VALUE..Int.MAX_VALUE }
            ?: throw if (write) EngagementUnknown() else EngagementFailure("响应缺少有效状态")
        if (code != 0L) throw EngagementFailure(when (code) {
          -101L, -111L -> "登录状态或操作凭证失效，请重新登录"
          -412L, -352L -> "请求受到访问限制，请稍后在官方客户端核对"
          12002L, 12061L -> "评论接口暂不允许此操作，请在官方客户端核对（$code）"
          else -> "操作未成功（$code），请检查账号权限或稍后重试"
        }, commentsClosed = code == 12002L || code == 12061L,
            commentSignInRequired = code == -101L && session == null &&
                (path == "/x/v2/reply/main" || path == "/x/v2/reply/reply"))
        if (continuation.isActive) continuation.resume(json)
      } catch (e: Exception) {
        if (continuation.isActive) continuation.resumeWithException(
            if (e is EngagementFailure || e is EngagementUnknown) e else if (write) EngagementUnknown()
            else EngagementFailure("网络请求未完成，请重试", retryableRead = e is java.io.IOException))
      } finally { connection.disconnect() }
    }
  }
  suspend fun relation(aid: Long, bv: String, session: EngagementSession): EngagementRelation {
    val d = request("/x/web-interface/archive/relation", mapOf("aid" to "$aid", "bvid" to bv), session).getJSONObject("data")
    val liked = d.opt("like") as? Boolean
    val favorite = d.opt("favorite") as? Boolean
    val coins = d.integer("coin")?.takeIf { it in 0..Int.MAX_VALUE }
    if (liked == null || favorite == null || coins == null) throw EngagementFailure("互动状态不完整，请刷新")
    return EngagementRelation(liked, coins.toInt(), favorite)
  }
  suspend fun folders(aid: Long, session: EngagementSession): List<FavoriteFolder> {
    val data = request("/x/v3/fav/folder/created/list-all", mapOf("up_mid" to "${session.uid}", "rid" to "$aid", "type" to "2"), session).getJSONObject("data")
    val count = data.integer("count")?.takeIf { it >= 0 }
        ?: throw EngagementFailure("收藏夹列表不完整，请刷新")
    val list = data.optJSONArray("list") ?: if (data.has("list") && data.isNull("list") && count == 0L) JSONArray()
      else throw EngagementFailure("收藏夹列表不完整，请刷新")
    if ((data.has("has_more") && data.opt("has_more") !is Boolean) || data.opt("has_more") == true || count != list.length().toLong())
      throw EngagementFailure("收藏夹列表未完整返回，请使用官方客户端核对")
    if (list.length() > 500) throw EngagementFailure("收藏夹数量超过本版上限，请使用官方客户端")
    val ids = mutableSetOf<Long>()
    return buildList { for (i in 0 until list.length()) {
      val f = list.getJSONObject(i)
      val id = f.integer("id", true)?.takeIf { it > 0 } ?: throw EngagementFailure("收藏夹标识不完整，请刷新")
      val membership = f.integer("fav_state")?.takeIf { it in 0..1 } ?: throw EngagementFailure("收藏夹状态不完整，请刷新")
      if (!ids.add(id)) throw EngagementFailure("收藏夹标识重复，请刷新")
      if (f.has("mid") && f.integer("mid", true) != session.uid) throw EngagementFailure("收藏夹账号不匹配")
      val title = f.text("title") ?: throw EngagementFailure("收藏夹名称不完整，请刷新")
      add(FavoriteFolder(id, title, membership == 1L))
    } }
  }
  suspend fun userRelation(uid: Long, session: EngagementSession): Int {
    val data = request("/x/relation", mapOf("fid" to "$uid"), session).getJSONObject("data")
    return data.integer("attribute")?.takeIf { it in listOf(0L, 1L, 2L, 6L, 128L) }?.toInt()
        ?: throw EngagementFailure("关注状态不完整，请重试")
  }
  suspend fun follow(uid: Long, on: Boolean, session: EngagementSession) {
    request("/x/relation/modify", mapOf("fid" to "$uid", "act" to if (on) "1" else "2", "re_src" to "11"), session, true,
        referer = "https://space.bilibili.com/$uid/", origin = "https://space.bilibili.com")
  }
  suspend fun like(aid: Long, on: Boolean, session: EngagementSession) {
    request("/x/web-interface/archive/like", mapOf("aid" to "$aid", "like" to if (on) "1" else "2"), session, true)
  }
  /** Code 0 accepts the donation; an explicit data.like=false must not invent a successful like. */
  suspend fun coin(aid: Long, amount: Int, withLike: Boolean, session: EngagementSession): Boolean {
    val response = request("/x/web-interface/coin/add", mapOf("aid" to "$aid", "multiply" to "$amount",
        "select_like" to if (withLike) "1" else "0"), session, true)
    return when (val liked = response.optJSONObject("data")?.opt("like")) {
      is Boolean -> liked
      null, JSONObject.NULL -> withLike
      else -> false // Malformed optional feedback must not fabricate a successful like.
    }
  }
  suspend fun saveFolders(aid: Long, add: Set<Long>, remove: Set<Long>, session: EngagementSession) {
    request("/x/v3/fav/resource/batch-deal", mapOf("resources" to "$aid:2", "add_media_ids" to add.joinToString(","),
        "del_media_ids" to remove.joinToString(",")), session, true)
  }
  suspend fun comments(aid: Long, page: Int, offset: String, root: Long?, session: EngagementSession?,
      cursorPaging: Boolean = session == null): CommentPage {
    val thread = root != null
    val usesCursor = cursorPaging && !thread
    val fields = mutableMapOf("oid" to "$aid", "type" to "1", "ps" to "20")
    if (thread) fields.putAll(mapOf("root" to "$root", "pn" to "$page", "sort" to "1"))
    else if (usesCursor) fields.putAll(mapOf("mode" to "3", "pagination_str" to JSONObject().put("offset", offset).toString()))
    else fields.putAll(mapOf("pn" to "$page", "sort" to "1"))
    val d = request(if (thread) "/x/v2/reply/reply" else if (usesCursor) "/x/v2/reply/main" else "/x/v2/reply", fields, session).getJSONObject("data")
    val control = d.optJSONObject("control")
    if (control?.has("input_disable") == true && control.opt("input_disable") !is Boolean)
      throw EngagementFailure("评论输入状态不完整，请刷新")
    val disabled = control?.opt("input_disable") == true
    val cursor = d.optJSONObject("cursor")
    val paging = d.optJSONObject("page")
    val signInRequired = session == null && listOfNotNull(d.text("show_text"), control?.text("show_text"))
        .any(commentSignInNotice::containsMatchIn)
    if (signInRequired && (if (usesCursor) cursor == null else paging == null))
      throw EngagementFailure("登录后才能读取评论", commentSignInRequired = true)
    if (disabled && (if (usesCursor) cursor == null else paging == null))
      throw EngagementFailure("评论区暂不允许输入，请在官方客户端核对", commentsClosed = true)
    val more: Boolean
    val total: Long?
    val nextOffset: String
    if (usesCursor) {
      val cursorData = cursor ?: throw EngagementFailure("评论分页信息缺失，请刷新")
      val ended = cursorData.opt("is_end") as? Boolean ?: throw EngagementFailure("评论分页信息缺失，请刷新")
      nextOffset = cursorData.optJSONObject("pagination_reply")?.text("next_offset")?.takeUnless { it == offset }.orEmpty()
      if (!ended && nextOffset.isBlank() && !signInRequired) throw EngagementFailure("评论后续游标无效，请重试本页")
      more = !ended && nextOffset.isNotBlank()
      total = null
    } else {
      val pageData = paging ?: throw EngagementFailure("评论分页信息缺失，请刷新")
      val count = pageData.integer("count")?.takeIf { it >= 0 } ?: throw EngagementFailure("评论分页信息缺失，请刷新")
      val size = pageData.integer("size")?.takeIf { it in 1..Int.MAX_VALUE } ?: throw EngagementFailure("评论分页大小无效，请刷新")
      val number = pageData.integer("num")?.takeIf { it == page.toLong() } ?: throw EngagementFailure("评论返回页不匹配，请重试本页")
      more = number * size < count
      total = count
      nextOffset = ""
    }
    if (thread) {
      val returnedRoot = d.optJSONObject("root") ?: throw EngagementFailure("评论主楼信息缺失，请刷新")
      if (returnedRoot.integer("rpid", true) != root ||
          (returnedRoot.has("oid") && returnedRoot.integer("oid", true) != aid) ||
          (returnedRoot.has("type") && returnedRoot.integer("type") != 1L))
        throw EngagementFailure("评论主楼标识不匹配，请刷新")
    }
    val regular = d.optJSONArray("replies")
    // A real empty/closed response may use replies:null. Missing or malformed data is not an empty page.
    if (regular == null && !(d.has("replies") && d.isNull("replies") && (total == 0L || (!more && usesCursor) || disabled || signInRequired)))
      throw EngagementFailure("评论列表不完整，请重试本页")
    val replies = JSONArray()
    fun appendRows(array: JSONArray?) { if (array != null) for (i in 0 until array.length()) replies.put(array.get(i)) }
    if (page == 1 && !thread) {
      appendRows(d.optJSONArray("top_replies"))
      d.optJSONObject("top")?.let { top -> for (name in listOf("upper", "admin", "vote")) top.optJSONObject(name)?.let { replies.put(it) } }
    }
    appendRows(regular)
    val comments = buildList { for (i in 0 until replies.length()) {
      val row = replies.optJSONObject(i) ?: throw EngagementFailure("评论记录不完整，请重试本页")
      add(parseComment(row, aid, root, page, previews = !thread))
    } }
    fun publicRow(row: VideoComment): VideoComment =
        if (session == null) row.copy(liked = null, previews = row.previews.map(::publicRow)) else row
    return CommentPage(comments.distinctBy { it.id }.map(::publicRow), more, nextOffset, disabled,
        control?.text(if (thread) "child_input_text" else "root_input_text"),
        if (thread) publicRow(parseComment(d.getJSONObject("root"), aid, null, 1, previews = false)) else null,
        signInRequired)
  }
  private fun parseComment(r: JSONObject, aid: Long, root: Long?, page: Int, previews: Boolean,
      nestedPreview: Boolean = false): VideoComment {
    val m = r.optJSONObject("member") ?: throw EngagementFailure("评论作者不完整，请重试本页")
    val id = r.integer("rpid", true)?.takeIf { it > 0 } ?: throw EngagementFailure("评论标识不完整，请重试本页")
    val uid = m.integer("mid", true)?.takeIf { it > 0 } ?: throw EngagementFailure("评论作者标识不完整，请重试本页")
    // A nested preview already belongs to the enclosing validated root. Compact preview
    // payloads may omit root; full thread rows and explicit conflicting roots remain strict.
    val omittedPreviewRoot = nestedPreview && (!r.has("root") || r.isNull("root"))
    if ((r.has("mid") && r.integer("mid", true) != uid) ||
        (r.has("oid") && r.integer("oid", true) != aid) || (r.has("type") && r.integer("type") != 1L) ||
        (root != null && ((!omittedPreviewRoot && r.integer("root", true) != root) || id == root)) ||
        (root == null && r.has("root") && r.integer("root", true) != 0L))
      throw EngagementFailure("评论归属不匹配，请重试本页")
    val content = r.optJSONObject("content") ?: throw EngagementFailure("评论正文不完整，请重试本页")
    val message = content.opt("message") as? String ?: throw EngagementFailure("评论正文不完整，请重试本页")
    val children = if (previews) buildList<VideoComment> {
      val rows = r.optJSONArray("replies")
      // Cap displayed valid rows, not raw slots: a malformed or duplicate first entry
      // must not consume the preview allowance. Bound scanning as well as retention.
      for (i in 0 until minOf(rows?.length() ?: 0, 10)) {
        val child = rows?.optJSONObject(i) ?: continue
        val parsed = runCatching { parseComment(child, aid, id, 1, previews = false, nestedPreview = true) }.getOrNull() ?: continue
        if (none { it.id == parsed.id }) add(parsed)
        if (size == 2) break
      }
    } else emptyList()
    return VideoComment(id, root ?: id, uid, m.text("uname").orEmpty(), m.text("avatar"), message,
        r.integer("ctime")?.takeIf { it in 1..(Long.MAX_VALUE / 1000) },
        r.integer("rcount")?.takeIf { it in 0..Int.MAX_VALUE }?.toInt(),
        parseCommentEmotes(content), parseCommentPictures(content),
        r.integer("like")?.takeIf { it >= 0 },
        when (r.integer("action")) { 1L -> true; 0L, 2L -> false; else -> null },
        r.integer("parent", true)?.takeIf { it > 0 }, children, page)
  }
  suspend fun likeComment(aid: Long, rpid: Long, on: Boolean, session: EngagementSession) {
    request("/x/v2/reply/action", mapOf("oid" to "$aid", "type" to "1", "rpid" to "$rpid",
        "action" to if (on) "1" else "0"), session, true)
  }
  suspend fun post(aid: Long, text: String, target: VideoComment?, session: EngagementSession) {
    val fields = mutableMapOf("oid" to "$aid", "type" to "1", "message" to text, "plat" to "1")
    target?.let { fields["root"] = "${it.root}"; fields["parent"] = "${it.id}" }
    request("/x/v2/reply/add", fields, session, true)
  }
  suspend fun delete(aid: Long, reply: VideoComment, session: EngagementSession) {
    require(reply.uid == session.uid)
    request("/x/v2/reply/del", mapOf("oid" to "$aid", "type" to "1", "rpid" to "${reply.id}"), session, true)
  }
}
