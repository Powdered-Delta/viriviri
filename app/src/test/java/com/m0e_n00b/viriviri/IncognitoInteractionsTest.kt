package com.m0e_n00b.viriviri

import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test

class IncognitoInteractionsTest {
  private val account = AccountUiState(guestMode = true, savedInteractionUid = 42, hasSession = true, sessionRevision = 1)
  private val details = VideoContextDetails(aid = 2, coinLimit = 2)
  private val bv = "BV1Example"
  private val cookie = "SESSDATA=test"

  private data class Request(val path: String, val query: String, val cookie: String?, val method: String, val body: String)

  private class Transport(private val respond: (Request) -> String) {
    val requests = java.util.concurrent.CopyOnWriteArrayList<Request>()
    val api = BilibiliEngagementApi { url: URL ->
      object : HttpURLConnection(url) {
        private val body = ByteArrayOutputStream()
        private val response by lazy {
          val request = Request(url.path, url.query.orEmpty(), getRequestProperty("Cookie"), requestMethod, body.toString("UTF-8"))
          requests += request
          respond(request)
        }
        override fun getResponseCode(): Int { response; return HTTP_OK }
        override fun getOutputStream() = body
        override fun getInputStream() = response.byteInputStream()
        override fun connect() = Unit
        override fun disconnect() = Unit
        override fun usingProxy() = false
      }
    }
  }

  private fun session() = EngagementSession(42, 1, BilibiliCookies().apply {
    accept(BILIBILI_NAV_URL, listOf("SESSDATA=test; Domain=bilibili.com; Path=/", "bili_jct=csrf; Domain=bilibili.com; Path=/"))
  }) { true }

  private fun CoroutineScope.controller(transport: Transport) =
      EngagementController(this, ::session, { error("Saved account should not prompt for sign-in") }, transport.api).also {
        it.bind(bv, details, account)
      }

  private suspend fun EngagementController.await(predicate: (EngagementState) -> Boolean): EngagementState =
      withTimeout(3_000) { state.first(predicate) }

  private fun EngagementController.identity() = requireNotNull(state.value.identity)
  private fun EngagementController.entry() = requireNotNull(claimEntry(identity()) { true })
  private fun EngagementController.commentsView() = requireNotNull(claim(identity()) { true })
  private fun relation(liked: Boolean) = """{"code":0,"data":{"like":$liked,"coin":0,"favorite":false}}"""
  private fun row(rpid: Int, action: Int = 0) =
      """{"rpid":$rpid,"member":{"mid":"12"},"content":{"message":"hello"},"like":8,"action":$action}"""
  private fun comments(rows: String, next: String? = null, notice: String = "") =
      """{"code":0,"data":{"cursor":{"is_end":${next == null},"pagination_reply":{"next_offset":"${next.orEmpty()}"}},"replies":[$rows],"control":{"show_text":"$notice"}}}"""

  @Test fun videoLikeOnlyUsesTheAccountAfterAnExplicitClick() = runBlocking {
    for (alreadyLiked in listOf(false, true)) {
      val transport = Transport { request ->
        when (request.path) {
          "/x/web-interface/archive/relation" -> relation(alreadyLiked)
          "/x/web-interface/archive/like" -> """{"code":0}"""
          else -> error("Unexpected request: ${request.path}")
        }
      }
      val controller = controller(transport)
      val entry = controller.entry()
      assertNull(account.account)
      assertFalse(controller.state.value.relationLoading)
      assertTrue(transport.requests.isEmpty())
      controller.like(entry)
      controller.await { it.relation?.liked == true && !it.relationLoading && (alreadyLiked || it.completed == 1L) }
      assertEquals(if (alreadyLiked) listOf("GET") else listOf("GET", "POST"), transport.requests.map { it.method })
      assertTrue(transport.requests.all { it.cookie?.contains(cookie) == true })
      if (!alreadyLiked) assertTrue(transport.requests.last().body.contains("like=1"))
    }
  }

  @Test fun leavingTheActionHostDuringAnAccountReadDoesNotSendALike() = runBlocking {
    val started = CompletableDeferred<Unit>()
    val release = CountDownLatch(1)
    val transport = Transport {
      started.complete(Unit)
      check(release.await(3, TimeUnit.SECONDS))
      relation(false)
    }
    val controller = controller(transport)
    val entry = controller.entry()
    controller.like(entry)
    try {
      withTimeout(3_000) { started.await() }
      controller.release(entry)
    } finally {
      release.countDown()
    }
    controller.await { !it.relationLoading }
    assertEquals(listOf("GET"), transport.requests.map { it.method })
    assertNull(controller.state.value.relation)
  }

  @Test fun coinAndFavoriteRequestAccountDataOnlyWhenTheirActionsAreOpened() = runBlocking {
    val favorited = java.util.concurrent.atomic.AtomicBoolean()
    val transport = Transport { request ->
      when (request.path) {
        "/x/web-interface/archive/relation" -> relation(false)
        "/x/web-interface/coin/add" -> """{"code":0}"""
        "/x/v3/fav/folder/created/list-all" -> {
          val membership = if (favorited.get()) 1 else 0
          """{"code":0,"data":{"count":1,"list":[{"id":3,"mid":42,"fav_state":$membership,"title":"Saved"}]}}"""
        }
        "/x/v3/fav/resource/batch-deal" -> {
          favorited.set(true)
          """{"code":0}"""
        }
        else -> error("Unexpected request: ${request.path}")
      }
    }
    val controller = controller(transport)
    val entry = controller.entry()
    assertTrue(transport.requests.isEmpty())
    controller.prepareEntry(entry, EngagementMode.COINS)
    controller.await { it.relation != null && !it.relationLoading }
    assertEquals("/x/web-interface/archive/relation", transport.requests.single().path)
    controller.coin(entry, 1)
    controller.await { it.completed == 1L }
    assertTrue(transport.requests.last().body.contains("multiply=1"))
    assertFalse(transport.requests.any { it.path.contains("/fav/") })
    controller.prepareEntry(entry, EngagementMode.FAVORITES)
    val folders = controller.await { it.foldersLoaded && !it.foldersLoading }.folders
    controller.selectFolder(entry, folders.single())
    controller.favorite(entry)
    controller.await { it.completed == 2L && it.folders.singleOrNull()?.contains == true && !it.foldersLoading && !it.relationLoading }
    assertEquals(listOf("/x/web-interface/coin/add", "/x/v3/fav/resource/batch-deal"),
        transport.requests.filter { it.method == "POST" }.map { it.path })
    assertTrue(transport.requests.all { it.cookie?.contains(cookie) == true })
  }

  @Test fun commentLimitOffersAnExplicitCookieRetryForTheSameCursor() = runBlocking {
    val transport = Transport { request ->
      if (request.query.contains("next") && request.cookie == null) """{"code":-101}"""
      else if (request.query.contains("next")) comments(row(30), "last")
      else if (request.query.contains("last")) comments(row(40))
      else comments(row(20, action = 1), "next")
    }
    val controller = controller(transport)
    assertTrue(controller.open(controller.identity(), EngagementMode.COMMENTS))
    val first = controller.await { it.commentsLoaded }
    assertNull(first.comments.single().liked)
    val view = controller.commentsView()
    controller.pageWithAccount(view)
    assertEquals(1, transport.requests.size)
    controller.page(view)
    controller.await { it.commentSignInRequired && !it.commentsLoading }
    assertEquals(listOf(null, null), transport.requests.map { it.cookie })
    controller.pageWithAccount(view)
    controller.await { it.nextPage == 3 && it.commentAccountPages }
    assertEquals(transport.requests[1].path, transport.requests[2].path)
    assertEquals(transport.requests[1].query, transport.requests[2].query)
    assertTrue(transport.requests[2].cookie?.contains(cookie) == true)
    controller.page(view)
    assertFalse(controller.state.value.commentsLoading)
    assertEquals(3, transport.requests.size)
    controller.pageWithAccount(view)
    controller.await { !it.more && !it.commentsLoading }
    controller.refresh(view)
    controller.await { it.commentsLoaded && !it.commentAccountPages }
    assertNull(transport.requests.last().cookie)
  }

  @Test fun commentSignInNoticeDoesNotTurnOrdinaryRiskDenialsIntoAccountRetries() = runBlocking {
    for ((response, required) in listOf(
        comments(row(20), notice = "登录后查看更多评论") to true,
        """{"code":-412}""" to false,
        comments(row(20)) to false,
    )) {
      val transport = Transport { response }
      val controller = controller(transport)
      controller.open(controller.identity(), EngagementMode.COMMENTS)
      val result = controller.await { !it.commentsLoading && (it.commentsLoaded || it.commentsError != null) }
      assertEquals(required, result.commentSignInRequired)
      assertNull(transport.requests.single().cookie)
    }
  }

  @Test fun commentWriteUsesTheAccountAndItsListReloadIsAnonymous() = runBlocking {
    val transport = Transport { request ->
      if (request.method == "POST") """{"code":0}""" else comments(row(20))
    }
    val controller = controller(transport)
    controller.open(controller.identity(), EngagementMode.COMMENTS)
    controller.await { it.commentsLoaded }
    val view = controller.commentsView()
    controller.draft(view, "Hello")
    controller.post(view)
    controller.await { it.completed == 1L && it.commentsLoaded && !it.commentsLoading }
    assertEquals(listOf("GET", "POST", "GET"), transport.requests.map { it.method })
    assertNull(transport.requests[0].cookie)
    assertTrue(transport.requests[1].cookie?.contains(cookie) == true)
    assertNull(transport.requests[2].cookie)
  }

  @Test fun anonymousCommentRowsDoNotToggleAnExistingAccountLike() = runBlocking {
    for (alreadyLiked in listOf(false, true)) {
      val transport = Transport { request ->
        when (request.path) {
          "/x/v2/reply/main" -> comments(row(20, action = 0))
          "/x/v2/reply/reply" -> {
            val root = row(20, action = if (alreadyLiked) 1 else 0)
            """{"code":0,"data":{"root":$root,"page":{"count":0,"size":20,"num":1},"replies":[]}}"""
          }
          "/x/v2/reply/action" -> """{"code":0}"""
          else -> error("Unexpected request: ${request.path}")
        }
      }
      val controller = controller(transport)
      controller.open(controller.identity(), EngagementMode.COMMENTS)
      val comment = controller.await { it.commentsLoaded }.comments.single()
      assertNull(comment.liked)
      controller.likeComment(controller.commentsView(), comment)
      controller.await { it.commentVotes[comment.id]?.liked == true && it.readingCommentVote == null && it.busy.isEmpty() }
      assertEquals(if (alreadyLiked) listOf("GET", "GET") else listOf("GET", "GET", "POST"),
          transport.requests.map { it.method })
      assertNull(transport.requests.first().cookie)
      assertTrue(transport.requests.drop(1).all { it.cookie?.contains(cookie) == true })
      if (!alreadyLiked) assertTrue(transport.requests.last().body.contains("action=1"))
    }
  }

  @Test fun followWaitsForTheClickAndDoesNotUnfollowAnExistingRelation() = runBlocking {
    val key = FollowKey(target = 9, actor = 42, revision = 1)
    for (alreadyFollowing in listOf(false, true)) {
      val transport = Transport { request ->
        when {
          request.method == "POST" -> """{"code":0}"""
          alreadyFollowing -> """{"code":0,"data":{"attribute":6}}"""
          else -> """{"code":0,"data":{"attribute":0}}"""
        }
      }
      val controller = FollowController(this, ::session, transport.api)
      val release = controller.acquire(key, guestMode = true)
      try {
        assertFalse(controller.states.value.getValue(key).loading)
        assertTrue(transport.requests.isEmpty())
        // Revoke admission as the first POST returns, so no ambient refresh uses the saved session.
        controller.change(key, true) { transport.requests.none { it.method == "POST" } }
        val state = withTimeout(3_000) { controller.states.first { it[key]?.following == true && it[key]?.busy == false } }
        assertTrue(state.getValue(key).following)
        assertEquals(if (alreadyFollowing) listOf("GET") else listOf("GET", "POST"), transport.requests.map { it.method })
        assertTrue(transport.requests.all { it.cookie?.contains(cookie) == true })
      } finally {
        release()
      }
    }
  }
}
