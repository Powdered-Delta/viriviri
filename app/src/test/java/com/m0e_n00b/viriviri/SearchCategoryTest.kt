package com.m0e_n00b.viriviri

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchCategoryTest {
  @Test fun categoryFiltersProduceIndependentRequests() {
    assertEquals(mapOf("search_type" to "live_user"), SearchCategory.LIVE.parameters(CategoryFilter(order = 1)))
    assertEquals(mapOf("search_type" to "article", "order" to "attention", "category_id" to "41"),
        SearchCategory.ARTICLE.parameters(CategoryFilter(order = 3, subtype = 8)))
    assertEquals(mapOf("search_type" to "bili_user", "order" to "level", "order_sort" to "1", "user_type" to "3"),
        SearchCategory.USER.parameters(CategoryFilter(order = 4, subtype = 3)))
  }

  @Test fun combinedSearchCarriesZeroCountsAndTypedSuggestions() {
    val response = JSONObject("""{
      "pageinfo":{"video":{"numResults":101},"media_ft":{"numResults":0}},
      "result":[{"result_type":"bili_user","data":[{"mid":56,"uname":"<em class='keyword'>作者</em>"}]}]
    }""")
    val result = parseCategorySearch(response, SearchCategory.ALL, 1)
    assertEquals(mapOf(SearchCategory.VIDEO to 101, SearchCategory.FILM to 0), result.counts)
    assertEquals(56L, result.items.single().creatorUid)
    assertEquals("作者", result.items.single().title)
    assertFalse(result.hasMore)
  }

  @Test fun categoryPaginationUsesServerPageCount() {
    val response = JSONObject("""{"numPages":2,"numResults":21,"result":[{"id":5,"title":"专栏"}]}""")
    assertTrue(parseCategorySearch(response, SearchCategory.ARTICLE, 1).hasMore)
    assertFalse(parseCategorySearch(response, SearchCategory.ARTICLE, 2).hasMore)
  }
}
