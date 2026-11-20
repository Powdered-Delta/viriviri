package com.m0e_n00b.viriviri

import java.io.File
import org.junit.Assert.*
import org.junit.Test

/** The real pure admission called by Android composition; no Context or real account is constructed. */
class PlatformAppServicesTest {
  @Test fun fakeNeverInvokesEvenAnAccidentallySuppliedLegacyFactory() {
    var calls = 0
    val services = PlatformAppServices(FakeVideoPlatform()) { _, _, _ ->
      calls++
      error("An unsupported platform must not initialize an Android account")
    }
    assertEquals("fake", services.platform.descriptor.id)
    assertEquals(0, calls)
    assertNull(createLegacyAddon(services.platform.descriptor) { calls++; Any() })
    assertEquals(0, calls)
  }

  @Test fun unavailableDescriptorDeniesLegacyInitializationEvenWhenAdvertised() {
    var calls = 0
    val descriptor = bilibiliDescriptor().copy(unavailableReason = "Unavailable configuration")
    assertNull(createLegacyAddon(descriptor) { calls++; Any() })
    assertEquals(0, calls)
  }

  @Test fun foreignPlatformCannotInitializeBilibiliAccountEvenWhenCapabilitiesAreCopied() {
    val descriptor = bilibiliDescriptor().copy(id = "another-platform")
    assertNull(createLegacyAddon(descriptor) { error("Cross-platform account initialization") })
  }

  @Test fun explicitBilibiliAdmissionCallsOnlyTheSuppliedFactoryOnce() {
    val expected = Any()
    var calls = 0
    assertSame(expected, createLegacyAddon(bilibiliDescriptor()) { calls++; expected })
    assertEquals(1, calls)
  }

  @Test fun missingFactoryAndMissingAccountCapabilityDoNotInventServices() {
    assertNull(createLegacyAddon<Any>(bilibiliDescriptor(), null))
    val onlyInteractions = bilibiliDescriptor().copy(capabilities = PlatformCapabilities(legacyInteractions = true))
    var calls = 0
    assertNull(createLegacyAddon(onlyInteractions) { calls++; Any() })
    assertEquals(0, calls)
  }

  @Test fun failingAdmittedFactoryIsNotRetriedOrReplacedWithAnotherService() {
    var calls = 0
    val expected = IllegalStateException("Synthetic initializer failure")
    try {
      createLegacyAddon(bilibiliDescriptor()) { calls++; throw expected }
      fail("Expected the selected initializer failure")
    } catch (actual: IllegalStateException) {
      assertSame(expected, actual)
    }
    assertEquals(1, calls)
  }

  @Test fun androidCompositionAndAppStateUseTheTestedBoundaryRatherThanDirectConstructors() {
    // This structural guard supplements the behavioral tests above. It is not Android startup proof.
    val composition = source("PlatformAppServices.kt")
    assertTrue(composition.contains("): BilibiliLegacyServices? = createLegacyAddon("))
    val state = source("ViriViriAppState.kt")
    assertTrue(state.contains("services.createLegacyServices("))
    assertTrue(state.contains("PlatformContentSession(services.platform)"))
    assertFalse(state.contains("BilibiliAccountController("))
    assertFalse(state.contains("BilibiliPlaybackProvider("))
    assertFalse(state.contains("BilibiliEngagementApi("))
  }

  private fun source(name: String): String = listOf(
      File("src/main/java/com/m0e_n00b/viriviri/$name"),
      File("app/src/main/java/com/m0e_n00b/viriviri/$name"),
  ).first { it.isFile }.readText()

  private fun bilibiliDescriptor() = PlatformDescriptor(
      id = "bilibili", displayName = "Bilibili",
      capabilities = PlatformCapabilities(legacyAccount = true, legacyInteractions = true),
  )
}
