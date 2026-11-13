package com.m0e_n00b.viriviri

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlatformRegistryTest {
  @Test
  fun onlyTheSelectedCompiledFactoryIsCreated() {
    var bilibili = 0
    var fake = 0
    val registry = PlatformRegistry(
        mapOf("bilibili" to { bilibili++; "bilibili" }, "fake" to { fake++; "fake" }),
        platformId = { it },
        unavailableFactory = { "unavailable: $it" },
    )
    assertEquals(0, bilibili)
    assertEquals(0, fake)
    assertEquals("fake", registry.select(configuration("fake")))
    assertEquals(0, bilibili)
    assertEquals(1, fake)
  }

  @Test
  fun explicitBilibiliDefaultDoesNotCreateFake() {
    var bilibili = 0
    var fake = 0
    val registry = PlatformRegistry(
        mapOf("bilibili" to { bilibili++; "bilibili" }, "fake" to { fake++; "fake" }),
        platformId = { it },
        unavailableFactory = { "unavailable: $it" },
    )
    assertEquals("bilibili", registry.select(configuration("bilibili")))
    assertEquals(1, bilibili)
    assertEquals(0, fake)
  }

  @Test
  fun invalidUnknownAndFutureConfigurationsNeverInvokeAnyPlatformFactory() {
    var created = 0
    val registry = PlatformRegistry(
        mapOf("bilibili" to { created++; "bilibili" }, "fake" to { created++; "fake" }),
        platformId = { it },
        unavailableFactory = { "unavailable: $it" },
    )
    listOf(
        configuration("unknown"),
        PlatformConfigurationLoader.parse("broken"),
        PlatformConfigurationLoader.parse("{\"schemaVersion\":2,\"platform\":\"bilibili\"}"),
        PlatformConfigurationLoader.parse("{\"schemaVersion\":1,\"platform\":\"fake\",\"platform\":\"bilibili\"}"),
    ).forEach { assertTrue(registry.select(it).startsWith("unavailable:")) }
    assertEquals(0, created)
  }

  @Test
  fun selectedFactoryFailureDoesNotTryBilibiliOrLeakExceptionPayload() {
    var bilibili = 0
    val registry = PlatformRegistry(
        mapOf("bilibili" to { bilibili++; "bilibili" }, "fake" to { throw IllegalStateException("PRIVATE-TOKEN") }),
        platformId = { it },
        unavailableFactory = { "unavailable: $it" },
    )
    val selected = registry.select(configuration("fake"))
    assertTrue(selected.contains("could not be initialized"))
    assertFalse(selected.contains("PRIVATE-TOKEN"))
    assertEquals(0, bilibili)
  }

  @Test
  fun returnedIdentityMustMatchRegisteredKey() {
    var unselectedBilibili = 0
    val registry = PlatformRegistry(
        mapOf("bilibili" to { unselectedBilibili++; "bilibili" }, "fake" to { "bilibili" }),
        platformId = { it },
        unavailableFactory = { "unavailable: $it" },
    )
    assertTrue(registry.select(configuration("fake")).contains("different platform"))
    assertEquals(0, unselectedBilibili)
  }

  @Test
  fun registryCopiesRegistrationMapAndDoesNotExposeRuntimeSwitching() {
    val registrations = mutableMapOf("fake" to { "fake" })
    val registry = PlatformRegistry(registrations, platformId = { it }, unavailableFactory = { "unavailable: $it" })
    registrations["fake"] = { "bilibili" }
    registrations["bilibili"] = { "bilibili" }
    assertEquals("fake", registry.select(configuration("fake")))
    assertTrue(registry.select(configuration("bilibili")).contains("not registered"))
  }

  private fun configuration(id: String): PlatformConfigurationResult =
      PlatformConfigurationLoader.parse("{\"schemaVersion\":1,\"platform\":\"$id\"}")
}
