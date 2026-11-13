package com.m0e_n00b.viriviri

import com.m0e_n00b.spatialworkbench.core.DanmakuEvent
import java.io.ByteArrayOutputStream

/**
 * Minimal, dependency-free protobuf wire reader for Bilibili's segmented danmaku response
 * (GET /x/v2/dm/web/seg.so, message DmSegMobileReply). Only the fields we render are decoded;
 * unknown fields are skipped generically so schema additions do not break parsing.
 *
 * Relevant schema (community/service/dm/v1):
 *   DmSegMobileReply { repeated DanmakuElem elems = 1; }
 *   DanmakuElem { int64 id=1; int32 progress(ms)=2; int32 mode=3; int32 fontsize=4;
 *                 uint32 color=5; string content=7; int32 weight=9; string idStr=12; }
 *
 * Segments are 6 minutes (360000 ms) and 1-based, i.e. segment_index = floor(progressMs / 360000)+1.
 */
internal object BilibiliDanmakuProto {
  const val SEGMENT_DURATION_MS = 6L * 60L * 1000L

  fun segmentIndexFor(progressMs: Long): Int =
      ((progressMs.coerceAtLeast(0L) / SEGMENT_DURATION_MS) + 1L).toInt()

  /** Legacy best-effort decoding is retained for callers that intentionally tolerate partial data. */
  fun parse(bytes: ByteArray): List<DanmakuEvent> = parseMessage(bytes, strict = false)

  /** A window is successful only if the whole protobuf message is valid; never publish a prefix. */
  fun parseStrict(bytes: ByteArray): List<DanmakuEvent> = parseMessage(bytes, strict = true)

  private fun parseMessage(bytes: ByteArray, strict: Boolean): List<DanmakuEvent> {
    val top = Reader(bytes, strict)
    val events = ArrayList<DanmakuEvent>()
    var ordinal = 0
    while (!top.atEnd()) {
      val tag = top.readTag()
      val field = (tag shr 3).toInt()
      val wire = (tag and 0x7L).toInt()
      if (strict && field == 1 && wire != 2) malformedDanmakuProto()
      when (wire) {
        2 -> {
          val payload = top.readLengthDelimited()
          if (field == 1) {
            val elem = parseElem(payload, ordinal++, strict)
            if (elem != null) events.add(elem)
          }
          // Unknown length-delimited fields remain opaque; do not invent a nested schema.
        }
        0 -> top.readVarint()
        1, 5 -> if (strict) top.skipFixed(wire) else return events
        else -> if (strict) malformedDanmakuProto() else return events
      }
    }
    return events
  }

  private fun parseElem(bytes: ByteArray, ordinal: Int, strict: Boolean): DanmakuEvent? {
    val r = Reader(bytes, strict)
    var id = 0L
    var idStr: String? = null
    var progress = 0
    var mode = 1
    var fontsize = DEFAULT_BILIBILI_FONT_SIZE.toInt()
    var color = 0xFFFFFFL
    var content: String? = null
    var weight = com.m0e_n00b.spatialworkbench.core.DanmakuEvent.WEIGHT_UNKNOWN
    while (!r.atEnd()) {
      val tag = r.readTag()
      val field = (tag ushr 3).toInt()
      val wire = (tag and 0x7L).toInt()
      if (strict) {
        val expectedWire = when (field) {
          1, 2, 3, 4, 5, 9 -> 0
          7, 12 -> 2
          else -> null
        }
        if (expectedWire != null && wire != expectedWire) malformedDanmakuProto()
      }
      when (wire) {
        0 -> {
          val v = r.readVarint()
          when (field) {
            1 -> id = v
            2 -> progress = v.toInt()
            3 -> mode = v.toInt()
            4 -> fontsize = v.toInt()
            5 -> color = v
            9 -> weight = v.toInt()
          }
        }
        2 -> {
          val payload = r.readLengthDelimited()
          if (field == 7) content = payload.toStringUtf8(strict)
          if (field == 12) idStr = payload.toStringUtf8(strict)
        }
        1, 5 -> if (strict) r.skipFixed(wire) else return null
        else -> if (strict) malformedDanmakuProto() else return null
      }
    }
    val text = content?.trim().orEmpty()
    if (text.isEmpty()) return null
    val eventId = idStr?.takeIf(String::isNotBlank) ?: (if (id != 0L) id.toString() else "$progress:$ordinal")
    return buildBilibiliDanmakuEvent(
        id = eventId,
        startMs = progress.toLong(),
        mode = mode,
        fontSize = fontsize.toFloat(),
        colorArgb = color,
        content = text,
        weight = weight,
    )
  }
}

/** Tiny protobuf wire reader; strict mode validates the entire message before publication. */
private class Reader(private val bytes: ByteArray, private val strict: Boolean) {
  private var pos = 0

  fun atEnd(): Boolean = pos >= bytes.size

  fun readTag(): Long = readVarint().also { tag ->
    if (strict && (tag <= 0L || (tag ushr 3) !in 1L..0x1fffffffL)) malformedDanmakuProto()
  }

  fun readVarint(): Long {
    var result = 0L
    var shift = 0
    while (true) {
      if (pos >= bytes.size) {
        if (strict) malformedDanmakuProto()
        return result
      }
      val b = bytes[pos++].toInt() and 0xFF
      // A protobuf uint64 varint has at most 10 bytes, with only bit 0 in byte 10.
      if (strict && shift == 63 && b > 1) malformedDanmakuProto()
      result = result or ((b and 0x7F).toLong() shl shift)
      if (b and 0x80 == 0) return result
      shift += 7
      if (shift > 63) {
        if (strict) malformedDanmakuProto()
        return result
      }
    }
  }

  fun readLengthDelimited(): ByteArray {
    val length = readVarint()
    if (strict && (length < 0L || length > (bytes.size - pos).toLong())) malformedDanmakuProto()
    val start = pos
    // Preserve legacy truncated-field behavior; strict mode has checked this addition's bounds.
    val end = (start + length.toInt()).coerceAtMost(bytes.size)
    val out = bytes.copyOfRange(start, end)
    pos = end
    return out
  }

  fun skipFixed(wire: Int) {
    val length = if (wire == 1) 8 else 4
    if (bytes.size - pos < length) malformedDanmakuProto()
    pos += length
  }
}

private fun malformedDanmakuProto(): Nothing =
    throw PlaybackProviderException("Bilibili returned malformed danmaku data")

private fun ByteArray.toStringUtf8(strict: Boolean): String = if (!strict) toString(Charsets.UTF_8) else {
  try {
    Charsets.UTF_8.newDecoder()
        .onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
        .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT)
        .decode(java.nio.ByteBuffer.wrap(this)).toString()
  } catch (_: java.nio.charset.CharacterCodingException) {
    malformedDanmakuProto()
  }
}

/** Builds a varint-tagged field for tests / fixtures, including multi-byte field tags. */
internal fun protoVarint(field: Int, value: Long): ByteArray {
  val out = ByteArrayOutputStream()
  out.writeProtoVarint(field.toLong() shl 3)
  out.writeProtoVarint(value)
  return out.toByteArray()
}

/** Builds a length-delimited (string/bytes/message) field for tests / fixtures. */
internal fun protoBytes(field: Int, payload: ByteArray): ByteArray {
  val out = ByteArrayOutputStream()
  out.writeProtoVarint((field.toLong() shl 3) or 2L)
  out.writeProtoVarint(payload.size.toLong())
  out.write(payload)
  return out.toByteArray()
}

internal fun protoString(field: Int, value: String): ByteArray = protoBytes(field, value.toByteArray(Charsets.UTF_8))

/** Negative signed values retain protobuf's ten-byte sign extension. */
private fun ByteArrayOutputStream.writeProtoVarint(value: Long) {
  var v = value
  while (true) {
    val b = (v and 0x7F).toInt()
    v = v ushr 7
    if (v == 0L) {
      write(b)
      return
    }
    write(b or 0x80)
  }
}
