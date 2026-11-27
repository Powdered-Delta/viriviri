package com.m0e_n00b.viriviri

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CaptionMenuStateTest {
  private val incognito = CaptionAccountScope(incognito = true, uid = 42, revision = 1)
  private val anonymousEmpty = CaptionMenuState(account = incognito, catalog = CaptionCatalog.READY)

  @Test fun onlyIncognitoWithASavedAccountCanRetryAnEmptyAnonymousBilibiliCatalog() {
    val guest = anonymousEmpty.copy(account = incognito.copy(incognito = false, uid = null))
    val incognitoWithoutAccount = anonymousEmpty.copy(account = incognito.copy(uid = null))
    for (menu in listOf(guest, incognitoWithoutAccount, anonymousEmpty)) {
      assertEquals(R.string.captions_sign_in_hint, menu.statusRes)
      assertNull(menu.beginCatalog(null))
    }
    assertFalse(guest.canFetchWithAccount)
    assertFalse(incognitoWithoutAccount.canFetchWithAccount)
    assertTrue(anonymousEmpty.canFetchWithAccount)
    val regular = anonymousEmpty.copy(account = incognito.copy(incognito = false))
    val otherPlatform = anonymousEmpty.copy(account = null)
    for (menu in listOf(regular, otherPlatform)) {
      assertEquals(R.string.captions_unavailable, menu.statusRes)
      assertFalse(menu.canFetchWithAccount)
    }
  }

  @Test fun signInRestrictionIsNotAnOrdinaryFailureAndDoesNotHidePublicTracks() {
    val restricted = anonymousEmpty.copy(catalog = CaptionCatalog.SIGN_IN_REQUIRED)
    assertEquals(R.string.captions_sign_in_hint, restricted.statusRes)
    assertTrue(restricted.canFetchWithAccount)
    val failed = anonymousEmpty.copy(catalog = CaptionCatalog.FAILED)
    assertEquals(R.string.captions_catalog_failed, failed.statusRes)
    assertFalse(failed.canFetchWithAccount)
    assertNotNull(failed.beginCatalog(null))
    val publicTrack = CaptionTrack.External("en") { error("Test checks menu metadata only") }
    val available = anonymousEmpty.copy(external = listOf(publicTrack))
    assertEquals(listOf(publicTrack), available.tracks)
    assertNull(available.statusRes)
    assertFalse(available.canFetchWithAccount)
  }

  @Test fun retryUsesTheRenderedMenuAndCannotRepeatAutomatically() {
    assertNull(anonymousEmpty.beginCatalog(anonymousEmpty.copy()))
    assertNull(anonymousEmpty.copy(account = incognito.copy(revision = 2)).beginCatalog(anonymousEmpty))
    val loading = requireNotNull(anonymousEmpty.beginCatalog(anonymousEmpty))
    assertEquals(R.string.captions_loading_catalog, loading.statusRes)
    assertFalse(loading.canFetchWithAccount)
    assertNull(loading.beginCatalog(loading))
    assertNull(loading.beginCatalog(null))

    val failed = loading.copy(catalog = CaptionCatalog.FAILED)
    assertEquals(R.string.captions_catalog_failed, failed.statusRes)
    assertNull(failed.beginCatalog(null))
    assertNotNull(failed.beginCatalog(failed))

    val empty = loading.copy(catalog = CaptionCatalog.READY)
    assertEquals(R.string.captions_unavailable, empty.statusRes)
    assertNull(empty.beginCatalog(empty))
    assertNull(empty.beginCatalog(null))
    val denied = loading.copy(catalog = CaptionCatalog.SIGN_IN_REQUIRED)
    assertEquals(R.string.captions_sign_in_hint, denied.statusRes)
    assertFalse(denied.canFetchWithAccount)
  }

  @Test fun accountActionIsNotTheOffTrack() {
    assertTrue(CaptionMenuItem("Off", null).isSelected(null))
    assertFalse(CaptionMenuItem("Status", null, enabled = false).isSelected(null))
    assertFalse(CaptionMenuItem("Fetch", null, fetchWithAccount = true).isSelected(null))
  }
}
