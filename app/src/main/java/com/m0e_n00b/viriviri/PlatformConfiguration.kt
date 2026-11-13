package com.m0e_n00b.viriviri

import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction

/** A startup-only selection, never an endpoint, credential, or executable class name. */
internal data class PlatformConfiguration(val platformId: String)

internal sealed interface PlatformConfigurationResult {
  data class Valid(val configuration: PlatformConfiguration) : PlatformConfigurationResult
  data class Invalid(val message: String) : PlatformConfigurationResult
}

/**
 * One loader for the real Application and JVM tests. Missing/corrupt assets are NOT defaults;
 * the shipped asset explicitly selects bilibili. No Android or org.json parser behavior is involved.
 */
internal object PlatformConfigurationLoader {
  const val ASSET_PATH = "platforms/platform.json"
  const val MAX_BYTES = 4_096
  const val MAX_PLATFORM_ID_LENGTH = 32

  fun load(open: () -> InputStream): PlatformConfigurationResult =
      try {
        val bytes = open().use(::readBounded)
        if (bytes.size > MAX_BYTES) {
          invalid("file exceeds $MAX_BYTES bytes")
        } else {
          val decoder = Charsets.UTF_8.newDecoder()
              .onMalformedInput(CodingErrorAction.REPORT)
              .onUnmappableCharacter(CodingErrorAction.REPORT)
          parse(decoder.decode(ByteBuffer.wrap(bytes)).toString())
        }
      } catch (_: CharacterCodingException) {
        invalid("file is not valid UTF-8")
      } catch (_: IOException) {
        // Never echo arbitrary asset contents, paths, or exception payloads into the UI.
        invalid("unable to read packaged selection")
      } catch (_: SecurityException) {
        invalid("unable to read packaged selection")
      }

  private fun readBounded(input: InputStream): ByteArray {
    val buffer = ByteArray(MAX_BYTES + 1)
    var size = 0
    while (size < buffer.size) {
      val count = input.read(buffer, size, buffer.size - size)
      if (count < 0) break
      if (count == 0) {
        val next = input.read()
        if (next < 0) break
        buffer[size++] = next.toByte()
      } else {
        size += count
      }
    }
    return buffer.copyOf(size)
  }

  fun parse(json: String): PlatformConfigurationResult {
    if (json.length > MAX_BYTES || json.toByteArray(Charsets.UTF_8).size > MAX_BYTES) {
      return invalid("file exceeds $MAX_BYTES bytes")
    }
    return try {
      PlatformConfigurationResult.Valid(Reader(json).read())
    } catch (error: InvalidConfiguration) {
      invalid(error.message ?: "invalid JSON")
    }
  }

  private fun invalid(reason: String) =
      PlatformConfigurationResult.Invalid("Platform configuration unavailable: $reason")

  private class InvalidConfiguration(message: String) : Exception(message)

  /** Restricted JSON grammar: one object with exactly schemaVersion:number and platform:string. */
  private class Reader(private val input: String) {
    private var position = 0

    fun read(): PlatformConfiguration {
      expect('{')
      val fields = mutableSetOf<String>()
      var platformId: String? = null
      var hasSchemaVersion = false
      if (!consume('}')) {
        while (true) {
          val key = string()
          if (!fields.add(key)) fail("duplicate field")
          expect(':')
          when (key) {
            "schemaVersion" -> {
              val version = integer()
              if (version != "1") fail("unsupported schemaVersion (expected 1)")
              hasSchemaVersion = true
            }
            "platform" -> {
              platformId = string()
              if (!platformId.matches(Regex("[a-z][a-z0-9_-]{0,31}"))) {
                fail("platform must be a 1..$MAX_PLATFORM_ID_LENGTH character lowercase identifier")
              }
            }
            else -> fail("unknown field")
          }
          if (consume('}')) break
          expect(',')
          // A following '}' fails string(): trailing commas are not JSON.
        }
      }
      whitespace()
      if (position != input.length) fail("trailing content")
      if (!hasSchemaVersion) fail("missing schemaVersion")
      return PlatformConfiguration(platformId ?: fail("missing platform"))
    }

    private fun integer(): String {
      whitespace()
      val start = position
      if (position < input.length && input[position] == '-') position++
      if (position >= input.length || input[position] !in '0'..'9') {
        fail("schemaVersion must be an integer")
      }
      if (input[position] == '0') {
        position++
      } else {
        while (position < input.length && input[position] in '0'..'9') position++
      }
      if (position < input.length && input[position] !in charArrayOf(' ', '\t', '\r', '\n', ',', '}')) {
        fail("schemaVersion must be an integer")
      }
      return input.substring(start, position)
    }

    private fun string(): String {
      whitespace()
      if (position >= input.length || input[position++] != '"') fail("expected JSON string")
      val result = StringBuilder()
      while (position < input.length) {
        val next = input[position++]
        when {
          next == '"' -> return result.toString()
          next == '\\' -> {
            if (position >= input.length) fail("unterminated escape")
            when (val escaped = input[position++]) {
              '"', '\\', '/' -> result.append(escaped)
              'b' -> result.append('\b')
              'f' -> result.append('\u000C')
              'n' -> result.append('\n')
              'r' -> result.append('\r')
              't' -> result.append('\t')
              'u' -> {
                if (position + 4 > input.length) fail("invalid Unicode escape")
                val digits = input.substring(position, position + 4)
                if (digits.any { it !in '0'..'9' && it !in 'a'..'f' && it !in 'A'..'F' }) {
                  fail("invalid Unicode escape")
                }
                result.append(digits.toInt(16).toChar())
                position += 4
              }
              else -> fail("invalid escape")
            }
          }
          next.code < 0x20 -> fail("unescaped control character")
          else -> result.append(next)
        }
      }
      fail("unterminated string")
    }

    private fun whitespace() {
      while (position < input.length && input[position] in charArrayOf(' ', '\t', '\r', '\n')) position++
    }

    private fun consume(value: Char): Boolean {
      whitespace()
      if (position >= input.length || input[position] != value) return false
      position++
      return true
    }

    private fun expect(value: Char) {
      if (!consume(value)) fail("expected '$value'")
    }

    private fun fail(message: String): Nothing = throw InvalidConfiguration(message)
  }
}
