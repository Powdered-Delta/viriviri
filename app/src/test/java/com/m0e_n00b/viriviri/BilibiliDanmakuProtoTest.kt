package com.m0e_n00b.viriviri

import com.m0e_n00b.spatialworkbench.core.DanmakuEvent
import com.m0e_n00b.spatialworkbench.core.DanmakuLaneFamily
import java.io.ByteArrayOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BilibiliDanmakuProtoTest {
  @Test
  fun segmentIndexIsSixMinutesAndOneBased() {
    assertEquals(1, BilibiliDanmakuProto.segmentIndexFor(0))
    assertEquals(1, BilibiliDanmakuProto.segmentIndexFor(359_999))
    assertEquals(2, BilibiliDanmakuProto.segmentIndexFor(360_000))
    assertEquals(3, BilibiliDanmakuProto.segmentIndexFor(720_000 + 1))
  }

  @Test
  fun decodesScrollingCommentWithColorAndWeight() {
    val elem =
        concat(
            protoVarint(1, 42L), // id
            protoVarint(2, 12_300L), // progress ms
            protoVarint(3, 1L), // mode = scroll right-to-left
            protoVarint(4, 25L), // fontsize
            protoVarint(5, 0xFF0000L), // color red
            protoString(7, "哈哈哈哈"), // content
            protoVarint(9, 8L), // weight
        )
    val reply = protoBytes(1, elem) // repeated elems

    val events = BilibiliDanmakuProto.parse(reply)
    assertEquals(1, events.size)
    val e = events.first()
    assertEquals("42", e.id)
    assertEquals(12_300L, e.startMs)
    assertEquals(DanmakuLaneFamily.SCROLLING, e.laneFamily)
    assertEquals("哈哈哈哈", e.text)
    assertEquals(8, e.weight)
  }

  @Test
  fun skipsUnsupportedModesAndEmptyContent() {
    val mode7 =
        concat(
            protoVarint(1, 1L),
            protoVarint(2, 100L),
            protoVarint(3, 7L), // code/special danmaku -> not rendered
            protoString(7, "special"),
        )
    val blank =
        concat(
            protoVarint(1, 2L),
            protoVarint(2, 200L),
            protoVarint(3, 1L),
            protoString(7, "   "),
        )
    val normal =
        concat(
            protoVarint(1, 3L),
            protoVarint(2, 300L),
            protoVarint(3, 4L), // bottom fixed
            protoString(7, "bottom"),
        )
    val reply = concat(protoBytes(1, mode7), protoBytes(1, blank), protoBytes(1, normal))

    val events = BilibiliDanmakuProto.parse(reply)
    assertEquals(1, events.size)
    assertEquals("bottom", events.first().text)
    assertEquals(DanmakuLaneFamily.BOTTOM_FIXED, events.first().laneFamily)
  }

  @Test
  fun prefersIdStrWhenPresentAndDefaultsWeightToUnknown() {
    val elem =
        concat(
            protoVarint(1, 99L),
            protoString(12, "abc123"),
            protoVarint(2, 500L),
            protoVarint(3, 1L),
            protoString(7, "x"),
        )
    val events = BilibiliDanmakuProto.parse(protoBytes(1, elem))
    val e = events.single()
    assertEquals("abc123", e.id)
    assertEquals(DanmakuEvent.WEIGHT_UNKNOWN, e.weight)
  }

  @Test
  fun ignoresUnknownTopFields() {
    val elem =
        concat(protoVarint(1, 7L), protoVarint(2, 1L), protoVarint(3, 1L), protoString(7, "hi"))
    // Unknown top-level field 99 with a varint and bytes payload must be skipped gracefully.
    val reply =
        concat(
            protoBytes(1, elem),
            protoVarint(99, 123L),
            protoBytes(98, byteArrayOf(1, 2, 3, 4)),
        )
    val events = BilibiliDanmakuProto.parse(reply)
    assertEquals(1, events.size)
    assertEquals("hi", events.first().text)
  }

  @Test
  fun strictParserRejectsJsonHtmlAndTruncatedMessagesWithoutPublishingAPrefix() {
    val valid = protoBytes(1, protoVarint(1, 7) + protoVarint(2, 1) + protoString(7, "hi"))
    val invalid = listOf(
        "{\"code\":-352}".toByteArray(), "<html>blocked</html>".toByteArray(),
        byteArrayOf(0x0a, 0x01), byteArrayOf(0x0a, 0x80.toByte()),
        valid + byteArrayOf(0x0a, 0x01),
    )
    for (payload in invalid) {
      val error = org.junit.Assert.assertThrows(PlaybackProviderException::class.java) {
        BilibiliDanmakuProto.parseStrict(payload)
      }
      assertEquals("Bilibili returned malformed danmaku data", error.message)
    }
    assertTrue(BilibiliDanmakuProto.parse("{\"code\":-352}".toByteArray()).isEmpty())
    assertEquals(1, BilibiliDanmakuProto.parse(valid + byteArrayOf(0x0a, 0x01)).size)
  }

  @Test
  fun strictParserAcceptsEmptyMessagesAndEverySkippableUnknownWireType() {
    assertTrue(BilibiliDanmakuProto.parseStrict(byteArrayOf()).isEmpty())
    assertTrue(BilibiliDanmakuProto.parseStrict(protoBytes(1, byteArrayOf())).isEmpty())
    val elem = protoVarint(1, 7) + protoVarint(2, 1) + protoString(7, "hi") +
        byteArrayOf(0x51) + ByteArray(8) + byteArrayOf(0x55) + ByteArray(4)
    val reply = protoBytes(1, elem) + protoVarint(10, 123) + protoBytes(11, byteArrayOf(1, 2)) +
        byteArrayOf(0x61) + ByteArray(8) + byteArrayOf(0x65) + ByteArray(4)
    assertEquals("hi", BilibiliDanmakuProto.parseStrict(reply).single().text)
  }

  @Test
  fun strictParserRejectsInvalidTagsVarintOverflowAndFixedFieldTruncation() {
    val invalid = listOf(
        byteArrayOf(0), byteArrayOf(0x08, 0), // Wrong wire type for known top-level elems.
        byteArrayOf(0x50, 0x80.toByte()),
        byteArrayOf(0x50) + ByteArray(9) { 0xff.toByte() } + byteArrayOf(0x02),
        byteArrayOf(0x0a) + ByteArray(9) { 0xff.toByte() } + byteArrayOf(0x01),
        byteArrayOf(0x61, 0, 0),
        protoBytes(1, byteArrayOf(0x55, 0, 0)),
        protoBytes(1, byteArrayOf(0x08, 0x80.toByte())),
        protoBytes(1, protoString(1, "wrong wire")),
        protoBytes(1, byteArrayOf(0x3a, 0x01, 0x80.toByte())),
    )
    for (payload in invalid) org.junit.Assert.assertThrows(PlaybackProviderException::class.java) {
      BilibiliDanmakuProto.parseStrict(payload)
    }
  }

  @Test
  fun strictParserRetainsSupportedEventsAndSkipsSemanticallyUnsupportedContent() {
    val unsupported = protoBytes(1, protoVarint(3, 7) + protoString(7, "special"))
    val blank = protoBytes(1, protoString(7, "   "))
    val normal = protoBytes(1, protoVarint(1, 42) + protoVarint(2, 12_300) +
        protoVarint(3, 4) + protoVarint(4, 25) + protoString(7, "bottom"))
    assertEquals(BilibiliDanmakuProto.parse(normal), BilibiliDanmakuProto.parseStrict(unsupported + blank + normal))
  }

  @Test
  fun fixturesEncodeMultiByteTagsWithoutTruncation() {
    org.junit.Assert.assertArrayEquals(byteArrayOf(0x98.toByte(), 0x06, 0x7b), protoVarint(99, 123))
    org.junit.Assert.assertArrayEquals(byteArrayOf(0x92.toByte(), 0x06, 0x02, 1, 2),
        protoBytes(98, byteArrayOf(1, 2)))
    org.junit.Assert.assertArrayEquals(byteArrayOf(0xf8.toByte(), 0xff.toByte(), 0xff.toByte(),
        0xff.toByte(), 0x0f, 0), protoVarint(0x1fffffff, 0))
  }

  @Test
  fun strictParserAcceptsRealHighFieldsAndTheMaximumFieldNumber() {
    // Handwritten tags are independent of the fixture encoders.
    val field99 = byteArrayOf(0x98.toByte(), 0x06, 0x7b)
    val maxVarint = byteArrayOf(0xf8.toByte(), 0xff.toByte(), 0xff.toByte(), 0xff.toByte(), 0x0f, 0)
    val maxBytes = byteArrayOf(0xfa.toByte(), 0xff.toByte(), 0xff.toByte(), 0xff.toByte(), 0x0f, 0)
    val elem = protoVarint(1, 7) + protoVarint(2, 1) + protoString(7, "hi")
    val reply = field99 + maxVarint + protoBytes(1, elem + field99 + maxBytes) + maxBytes
    assertEquals("hi", BilibiliDanmakuProto.parseStrict(reply).single().text)
    assertTrue(BilibiliDanmakuProto.parseStrict(field99 + maxVarint + maxBytes).isEmpty())
  }

  @Test
  fun strictParserRejectsZeroAndOutOfRangeFieldNumbersAtBothMessageLevels() {
    val invalidFields = listOf(
        byteArrayOf(0, 0), byteArrayOf(2, 0),
        byteArrayOf(1) + ByteArray(8), byteArrayOf(5) + ByteArray(4),
        // (0x20000000 << 3) is the first tag beyond protobuf's field-number limit.
        byteArrayOf(0x80.toByte(), 0x80.toByte(), 0x80.toByte(), 0x80.toByte(), 0x10, 0),
        byteArrayOf(0x82.toByte(), 0x80.toByte(), 0x80.toByte(), 0x80.toByte(), 0x10, 0),
    )
    val valid = protoBytes(1, protoString(7, "prefix"))
    for (field in invalidFields) {
      org.junit.Assert.assertThrows(PlaybackProviderException::class.java) {
        BilibiliDanmakuProto.parseStrict(valid + field)
      }
      org.junit.Assert.assertThrows(PlaybackProviderException::class.java) {
        BilibiliDanmakuProto.parseStrict(protoBytes(1, protoString(7, "prefix") + field))
      }
    }
  }

  @Test
  fun strictParserAcceptsTenByteSignedInt32AndRejectsMalformedIdStrUtf8() {
    val negativeOne = ByteArray(9) { 0xff.toByte() } + byteArrayOf(0x01)
    org.junit.Assert.assertArrayEquals(byteArrayOf(0x48) + negativeOne, protoVarint(9, -1))
    val elem = protoVarint(1, 42) + protoVarint(2, 500) + protoString(7, "normal") +
        byteArrayOf(0x48) + negativeOne
    assertEquals(DanmakuEvent.WEIGHT_UNKNOWN,
        BilibiliDanmakuProto.parseStrict(protoBytes(1, elem)).single().weight)
    val validId = protoBytes(1, elem + protoString(12, "标识-42"))
    assertEquals("标识-42", BilibiliDanmakuProto.parseStrict(validId).single().id)
    for (invalidUtf8 in listOf(byteArrayOf(0x80.toByte()),
        byteArrayOf(0xc0.toByte(), 0xaf.toByte()), byteArrayOf(0xe4.toByte(), 0xb8.toByte()))) {
      org.junit.Assert.assertThrows(PlaybackProviderException::class.java) {
        BilibiliDanmakuProto.parseStrict(validId + protoBytes(1, elem + protoBytes(12, invalidUtf8)))
      }
    }
  }

  private fun concat(vararg parts: ByteArray): ByteArray {
    val out = ByteArrayOutputStream()
    parts.forEach { out.write(it) }
    return out.toByteArray()
  }
}
