package com.m0e_n00b.viriviri

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class BilibiliSessionTest {
  private val navUrl = "https://api.bilibili.com/x/web-interface/nav"

  @Test fun importedSessionCookiesRemainUsableAfterOneDay() {
    val now = System.currentTimeMillis()
    val cookies = BilibiliCookies()
    cookies.accept(navUrl, listOf(
        "SESSDATA=example; Domain=bilibili.com; Path=/",
        "bili_jct=example; Domain=bilibili.com; Path=/",
        "device=example; Domain=bilibili.com; Path=/",
        "DedeUserID=42; Domain=bilibili.com; Path=/; Max-Age=60",
    ))

    val entries = JSONArray(cookies.encode().decodeToString())
    val expiry = (0 until entries.length()).map(entries::getJSONObject)
        .associate { it.getString("n") to it.getLong("e") - now }
    val day = 86_400_000L
    assertTrue(expiry.getValue("SESSDATA") > day)
    assertTrue(expiry.getValue("bili_jct") > day)
    assertTrue(expiry.getValue("device") in day..(day + 5_000L))
    assertTrue(expiry.getValue("DedeUserID") in 60_000L..65_000L)
  }

  @Test fun onlyExplicitSignedOutStatusConfirmsExpiry() {
    requireBilibiliSignIn(JSONObject().put("isLogin", true))
    assertTrue(assertThrows(LoginFailure::class.java) {
      requireBilibiliSignIn(JSONObject().put("isLogin", false))
    }.expired)
    for (data in listOf(JSONObject(), JSONObject().put("isLogin", "false"))) {
      assertFalse(assertThrows(LoginFailure::class.java) { requireBilibiliSignIn(data) }.expired)
    }
  }

  @Test fun storedSessionRetainsVerifiedUidEvenWithoutAUidCookie() {
    val cookies = BilibiliCookies()
    cookies.accept(navUrl, listOf("SESSDATA=test; Domain=bilibili.com; Path=/"))
    val saved = StoredBilibiliSession.decode(2, StoredBilibiliSession(cookies, 42).encode())
    assertEquals(42L, saved.uid)
    assertEquals("SESSDATA=test", saved.cookies.header(navUrl))
    assertNull(StoredBilibiliSession.decode(1, cookies.encode()).uid)
    cookies.accept(navUrl, listOf("DedeUserID=42; Domain=bilibili.com; Path=/"))
    assertEquals(42L, StoredBilibiliSession.decode(1, cookies.encode()).uid)
  }
}
