package com.m0e_n00b.viriviri

import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlatformConfigurationTest {
  @Test
  fun shippedAssetExplicitlySelectsBilibiliThroughTheProductionLoader() {
    val asset = listOf(File("src/main/assets/platforms/platform.json"), File("app/src/main/assets/platforms/platform.json"))
        .first { it.isFile }
    val result = PlatformConfigurationLoader.load { asset.inputStream() }
    assertEquals(PlatformConfigurationResult.Valid(PlatformConfiguration("bilibili")), result)
  }

  @Test
  fun strictObjectAcceptsWhitespaceOrderAndDecodedNamesWithoutNormalizingPlatform() {
    assertEquals(
        PlatformConfigurationResult.Valid(PlatformConfiguration("fake")),
        PlatformConfigurationLoader.parse(" \r\n{ \"platfo\\u0072m\": \"fake\", \"schemaVersion\": 1 }\t"),
    )
    assertEquals(
        PlatformConfigurationResult.Valid(PlatformConfiguration("a" + "x".repeat(31))),
        PlatformConfigurationLoader.parse("{\"schemaVersion\":1,\"platform\":\"a${"x".repeat(31)}\"}"),
    )
  }

  @Test
  fun missingWrongTypeAndUnsupportedSchemaFailClosed() {
    listOf(
        "{}", "{\"platform\":\"fake\"}", "{\"schemaVersion\":1}",
        "{\"schemaVersion\":null,\"platform\":\"fake\"}",
        "{\"schemaVersion\":\"1\",\"platform\":\"fake\"}",
        "{\"schemaVersion\":true,\"platform\":\"fake\"}",
        "{\"schemaVersion\":{},\"platform\":\"fake\"}",
        "{\"schemaVersion\":[],\"platform\":\"fake\"}",
        "{\"schemaVersion\":1.0,\"platform\":\"fake\"}",
        "{\"schemaVersion\":1e0,\"platform\":\"fake\"}",
        "{\"schemaVersion\":01,\"platform\":\"fake\"}",
        "{\"schemaVersion\":-1,\"platform\":\"fake\"}",
        "{\"schemaVersion\":2,\"platform\":\"fake\"}",
    ).forEach { assertInvalid(it) }
    listOf("null", "false", "1", "{}", "[]").forEach { value ->
      assertInvalid("{\"schemaVersion\":1,\"platform\":$value}")
    }
  }

  @Test
  fun unknownFieldsAndDecodedDuplicateKeysAreRejectedRatherThanOverwritten() {
    listOf(
        "{\"schemaVersion\":1,\"platform\":\"fake\",\"platform\":\"bilibili\"}",
        "{\"schemaVersion\":1,\"platform\":\"fake\",\"platfo\\u0072m\":\"bilibili\"}",
        "{\"schemaVersion\":1,\"schemaVersion\":1,\"platform\":\"fake\"}",
        "{\"schemaVersion\":1,\"\\u0073chemaVersion\":1,\"platform\":\"fake\"}",
    ).forEach { assertTrue(assertInvalid(it).contains("duplicate")) }
    listOf("endpoint", "Cookie", "className", "platformId", "unknown").forEach { field ->
      val error = assertInvalid("{\"schemaVersion\":1,\"platform\":\"fake\",\"$field\":\"PRIVATE-PAYLOAD\"}")
      assertTrue(error.contains("unknown field"))
      assertFalse(error.contains("PRIVATE-PAYLOAD"))
    }
  }

  @Test
  fun strictJsonSyntaxAndIdentifierLimitsRejectAmbiguousInput() {
    listOf(
        "", "null", "[]", "{", "{}{}", "{\"schemaVersion\":1,\"platform\":\"fake\",}",
        "{'schemaVersion':1,'platform':'fake'}",
        "{schemaVersion:1,platform:fake}",
        "/* comment */{\"schemaVersion\":1,\"platform\":\"fake\"}",
        "{\"schemaVersion\":1,\"platform\":\"fake\"} trailing",
        "{\"schemaVersion\":1,\"platform\":\"fa\\xke\"}",
        "{\"schemaVersion\":1,\"platform\":\"\\u00xy\"}",
        "{\"schemaVersion\":1,\"platform\":\"fa\nke\"}",
        "\uFEFF{\"schemaVersion\":1,\"platform\":\"fake\"}",
    ).forEach { assertInvalid(it) }
    listOf("", "FAKE", " fake", "fake ", "1fake", "fa/ke", "fa:ke", "假", "a".repeat(33), "fa\\u0000ke")
        .forEach { id -> assertInvalid("{\"schemaVersion\":1,\"platform\":\"$id\"}") }
  }

  @Test
  fun byteLimitIsEnforcedBeforeParsingAndStreamsAlwaysClose() {
    val json = "{\"schemaVersion\":1,\"platform\":\"fake\"}"
    val padded = json.padEnd(PlatformConfigurationLoader.MAX_BYTES, ' ')
    assertTrue(PlatformConfigurationLoader.parse(padded) is PlatformConfigurationResult.Valid)
    assertTrue(assertInvalid(padded + " ").contains("exceeds"))
    var bytesRead = 0
    var closed = false
    val infinite = object : InputStream() {
      override fun read(): Int { bytesRead++; return ' '.code }
      override fun close() { closed = true }
    }
    val result = PlatformConfigurationLoader.load { infinite }
    assertTrue(result is PlatformConfigurationResult.Invalid)
    assertEquals(PlatformConfigurationLoader.MAX_BYTES + 1, bytesRead)
    assertTrue(closed)
  }

  @Test
  fun malformedUtf8UnreadableOrMissingAssetCannotFallBack() {
    val result = PlatformConfigurationLoader.load { ByteArrayInputStream(byteArrayOf(0xc3.toByte(), 0x28)) }
    assertTrue(result is PlatformConfigurationResult.Invalid)
    assertTrue((result as PlatformConfigurationResult.Invalid).message.contains("UTF-8"))
    val missing = PlatformConfigurationLoader.load { throw IOException("PRIVATE-PATH") }
    assertTrue(missing is PlatformConfigurationResult.Invalid)
    assertFalse((missing as PlatformConfigurationResult.Invalid).message.contains("PRIVATE-PATH"))
  }

  private fun assertInvalid(json: String): String {
    val result = PlatformConfigurationLoader.parse(json)
    assertTrue("Expected invalid configuration: $json", result is PlatformConfigurationResult.Invalid)
    return (result as PlatformConfigurationResult.Invalid).message.also {
      assertTrue(it.isNotBlank())
      assertTrue("Keep diagnostics bounded and readable", it.length < 180)
    }
  }
}
