package com.m0e_n00b.viriviri

import org.json.JSONArray
import org.json.JSONObject

enum class SearchCategory(val label: String, internal val apiType: String) {
  ALL("综合", "all"),
  VIDEO("视频", "video"),
  ANIME("番剧", "media_bangumi"),
  FILM("影视", "media_ft"),
  LIVE("直播", "live_room"),
  ARTICLE("专栏", "article"),
  USER("用户", "bili_user");

  internal val hasVideoFilters get() = this == ALL || this == VIDEO
}

internal data class CategoryFilter(val order: Int = 0, val subtype: Int = 0)

internal val SearchCategory.orders: List<String> get() = when (this) {
  SearchCategory.LIVE -> listOf("全部", "主播", "直播间")
  SearchCategory.ARTICLE -> listOf("综合排序", "最新发布", "最多点击", "最多喜欢", "最多评论")
  SearchCategory.USER -> listOf("默认排序", "粉丝数由高到低", "粉丝数由低到高", "等级由高到低", "等级由低到高")
  else -> emptyList()
}

internal val SearchCategory.subtypes: List<String> get() = when (this) {
  SearchCategory.ARTICLE -> listOf("全部分区", "动画", "游戏", "影视", "生活", "兴趣", "轻小说", "科技", "笔记")
  SearchCategory.USER -> listOf("全部用户", "UP主用户", "普通用户", "认证用户")
  else -> emptyList()
}

internal fun SearchCategory.parameters(filter: CategoryFilter): Map<String, String> = buildMap {
  put("search_type", if (this@parameters == SearchCategory.LIVE) {
    listOf("live", "live_user", "live_room")[filter.order]
  } else apiType)
  when (this@parameters) {
    SearchCategory.ARTICLE -> {
      put("order", listOf("totalrank", "pubdate", "click", "attention", "scores")[filter.order])
      put("category_id", listOf(0, 2, 1, 28, 3, 29, 16, 17, 41)[filter.subtype].toString())
    }
    SearchCategory.USER -> {
      if (filter.order > 0) {
        put("order", if (filter.order <= 2) "fans" else "level")
        put("order_sort", ((filter.order - 1) % 2).toString())
      }
      put("user_type", filter.subtype.toString())
    }
    else -> Unit
  }
}

internal data class CategorySearchItem(
    val category: SearchCategory,
    val id: Long,
    val title: String,
    val detail: String?,
    val cover: String?,
    val link: String?,
    val creatorUid: Long? = null,
) {
  val stableKey get() = category.name + ":" + (if (creatorUid != null) "user:" else "") + id
}

internal data class CategorySearchPage(
    val items: List<CategorySearchItem>,
    val counts: Map<SearchCategory, Int>,
    val hasMore: Boolean = false,
)

internal data class CategorySearchView(
    val items: List<CategorySearchItem> = emptyList(),
    val counts: Map<SearchCategory, Int> = emptyMap(),
    val nextPage: Int? = null,
    val loading: Boolean = false,
    val error: Boolean = false,
)

internal fun parseCategorySearch(data: JSONObject, category: SearchCategory, page: Int): CategorySearchPage {
  fun JSONArray.objects() = (0 until length()).mapNotNull(::optJSONObject)
  val groups = data.optJSONObject("result")
  val results = data.optJSONArray("result")?.objects() ?:
      listOf("live_user", "live_room").flatMap { type ->
        groups?.optJSONArray(type)?.objects().orEmpty().map { it.put("type", type) }
      }
  val categories = SearchCategory.entries.filter { it != SearchCategory.ALL }
  val counts = buildMap {
    val info = data.optJSONObject("pageinfo")
    categories.forEach { type ->
      info?.optJSONObject(type.apiType)?.optInt("numResults", -1)?.takeIf { it >= 0 }?.let { put(type, it) }
    }
    if (category != SearchCategory.ALL) data.optInt("numResults", -1).takeIf { it >= 0 }?.let { put(category, it) }
  }
  val items = if (category == SearchCategory.ALL) {
    results.flatMap { group ->
      val resultType = group.optString("result_type")
      val type = if (resultType == "live_user" || resultType == "live") SearchCategory.LIVE
      else categories.firstOrNull { it.apiType == resultType }
      if (type == null || type == SearchCategory.VIDEO) emptyList()
      else group.optJSONArray("data")?.objects().orEmpty().mapNotNull { item ->
        if (resultType == "live_user") item.put("type", resultType)
        parseCategoryItem(type, item)
      }.take(1)
    }
  } else results.mapNotNull { parseCategoryItem(category, it) }
  val lastPage = data.optInt("numPages", -1)
  val hasMore = category != SearchCategory.ALL && results.isNotEmpty() &&
      (if (lastPage >= 0) page < lastPage else results.size >= 20)
  return CategorySearchPage(items.distinctBy { it.stableKey }, counts, hasMore)
}

private fun parseCategoryItem(category: SearchCategory, item: JSONObject): CategorySearchItem? {
  val idField = when (category) {
    SearchCategory.ANIME, SearchCategory.FILM -> "season_id"
    SearchCategory.LIVE -> if (item.optString("type") == "live_user") "uid" else "roomid"
    SearchCategory.ARTICLE -> "id"
    SearchCategory.USER -> "mid"
    else -> return null
  }
  val id = item.optLong(idField).takeIf { it > 0 } ?: return null
  val isAnchor = category == SearchCategory.LIVE && idField == "uid"
  val title = item.profileText(if (category == SearchCategory.USER || isAnchor) "uname" else "title")
      ?.replace(Regex("</?em\\b[^>]*>", RegexOption.IGNORE_CASE), "") ?: return null
  val cover = when (category) {
    SearchCategory.USER -> item.profileText("upic")
    SearchCategory.ARTICLE -> item.optJSONArray("image_urls")?.optString(0)
    SearchCategory.LIVE -> item.profileText("cover") ?: item.profileText("uface") ?: item.profileText("user_cover")
    else -> item.profileText("cover")
  }
  val detail = when (category) {
    SearchCategory.ANIME, SearchCategory.FILM -> item.profileText("index_show")
    SearchCategory.LIVE -> item.profileText("uname")
    SearchCategory.ARTICLE -> item.profileText("category_name")
    SearchCategory.USER -> item.profileText("usign")
    else -> null
  }
  val link = when (category) {
    SearchCategory.ANIME, SearchCategory.FILM -> "https://www.bilibili.com/bangumi/play/ss" + id
    SearchCategory.LIVE -> if (isAnchor) null else "https://live.bilibili.com/" + id
    SearchCategory.ARTICLE -> "https://www.bilibili.com/read/cv" + id
    else -> null
  }
  return CategorySearchItem(category, id, title, detail, cover, link, id.takeIf { category == SearchCategory.USER || isAnchor })
}
