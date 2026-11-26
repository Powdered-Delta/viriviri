package com.m0e_n00b.viriviri

import android.graphics.ImageDecoder
import android.graphics.drawable.Animatable2
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import androidx.vectordrawable.graphics.drawable.Animatable2Compat
import com.linecorp.apng.ApngDrawable
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** One controller-owned decoder; a Drawable must never have callbacks in two hosts. Main-thread controls. */
internal class ViewerAnimation(val drawable: Drawable, val format: String) {
  val restartsOnResume: Boolean get() = drawable is AnimatedImageDrawable
  private var generation = 0L
  private var started = false
  private var ended = false
  private var disposed = false

  fun play(onEnd: () -> Unit) {
    if (disposed || started) return
    started = true
    val run = ++generation
    fun finished() {
      if (!disposed && started && run == generation) {
        started = false; ended = true; onEnd()
      }
    }
    when (val value = drawable) {
      is AnimatedImageDrawable -> {
        value.clearAnimationCallbacks()
        value.registerAnimationCallback(object : Animatable2.AnimationCallback() {
          override fun onAnimationEnd(drawable: Drawable) = finished()
        })
        value.start()
      }
      is ApngDrawable -> {
        if (ended) value.seekTo(0)
        value.clearAnimationCallbacks()
        value.registerAnimationCallback(object : Animatable2Compat.AnimationCallback() {
          override fun onAnimationEnd(drawable: Drawable) = finished()
        })
        value.start()
      }
    }
    ended = false
  }

  fun stop() {
    ++generation; started = false
    when (val value = drawable) {
      is AnimatedImageDrawable -> { value.clearAnimationCallbacks(); value.stop() }
      is ApngDrawable -> { value.clearAnimationCallbacks(); value.stop() }
    }
  }

  fun dispose() {
    if (disposed) return
    stop(); disposed = true; drawable.callback = null
    if (drawable is ApngDrawable) drawable.recycle()
  }
}

/** Native APNG stores full-size frames, regardless of requested display size: validate before decode. */
private fun apngFrameCount(data: ByteArray, width: Int, height: Int): Long? {
  if (data.size < 8 || !data.copyOfRange(0, 8).contentEquals(byteArrayOf(-119, 80, 78, 71, 13, 10, 26, 10))) return null
  val buffer = ByteBuffer.wrap(data).order(ByteOrder.BIG_ENDIAN)
  var offset = 8
  var declared: Long? = null
  var frames = 0L
  var seenImage = false
  var duration = 0L
  while (offset <= data.size - 12) {
    val length = buffer.getInt(offset).toLong() and 0xffffffffL
    if (length > data.size.toLong() - offset - 12) throw IOException("PNG 数据不完整")
    val tag = buffer.getInt(offset + 4)
    when (tag) {
      0x6163544c -> { // acTL
        if (declared != null || seenImage || length != 8L) throw IOException("APNG 动画控制块无效")
        declared = buffer.getInt(offset + 8).toLong() and 0xffffffffL
        if (declared == 0L) throw IOException("APNG 帧数无效")
      }
      0x6663544c -> { // fcTL
        if (declared == null || length != 26L) throw IOException("APNG 帧控制块无效")
        val frameWidth = buffer.getInt(offset + 12).toLong() and 0xffffffffL
        val frameHeight = buffer.getInt(offset + 16).toLong() and 0xffffffffL
        val x = buffer.getInt(offset + 20).toLong() and 0xffffffffL
        val y = buffer.getInt(offset + 24).toLong() and 0xffffffffL
        if (frameWidth == 0L || frameHeight == 0L || x + frameWidth > width || y + frameHeight > height) {
          throw IOException("APNG 帧超出画布")
        }
        val numerator = buffer.getShort(offset + 28).toInt() and 0xffff
        val denominator = (buffer.getShort(offset + 30).toInt() and 0xffff).let { if (it == 0) 100 else it }
        duration += numerator.toLong() * 1000 / denominator
        if (duration > Int.MAX_VALUE) throw IOException("APNG 时长超过解码器上限")
        frames++
      }
      0x49444154 -> seenImage = true // IDAT
      0x49454e44 -> { // IEND
        if (declared != null && declared != frames) throw IOException("APNG 帧数与内容不一致")
        return declared
      }
    }
    offset += (length + 12).toInt()
  }
  throw IOException("PNG 结束块缺失")
}

/** Bound system-decoder frame metadata too; compressed byte limits alone do not bound frame count. */
private fun systemFrameCount(data: ByteArray, mime: String): Int {
  if (mime == "image/webp") {
    val buffer = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
    var offset = 12
    var frames = 0
    while (offset <= data.size - 8) {
      val length = buffer.getInt(offset + 4).toLong() and 0xffffffffL
      if (length > data.size.toLong() - offset - 8) throw IOException("WebP 数据不完整")
      if (buffer.getInt(offset) == 0x464d4e41 && ++frames > 1000) return frames // ANMF
      offset += (length + 8 + (length and 1)).toInt()
    }
    return frames
  }
  if (data.size < 13) throw IOException("GIF 数据不完整")
  fun octet(at: Int): Int = data.getOrNull(at)?.toInt()?.and(255) ?: throw IOException("GIF 数据不完整")
  var offset = 13
  val globalTable = octet(10)
  if (globalTable and 128 != 0) offset += 3 * (1 shl ((globalTable and 7) + 1))
  fun skipBlocks() {
    while (true) {
      val size = octet(offset++)
      if (size == 0) return
      if (size > data.size - offset) throw IOException("GIF 数据不完整")
      offset += size
    }
  }
  var frames = 0
  while (offset < data.size) {
    when (octet(offset++)) {
      0x3b -> return frames
      0x21 -> { octet(offset++); skipBlocks() }
      0x2c -> {
        val table = octet(offset + 8)
        offset += 9
        if (table and 128 != 0) offset += 3 * (1 shl ((table and 7) + 1))
        octet(offset++); skipBlocks()
        if (++frames > 1000) return frames
      }
      else -> throw IOException("GIF 数据块无效")
    }
  }
  throw IOException("GIF 结束块缺失")
}

internal fun decodeViewerAnimation(data: ByteArray, mime: String, width: Int, height: Int,
    previewWidth: Int, previewHeight: Int): Pair<ViewerAnimation?, Int?> {
  if (mime !in setOf("image/png", "image/gif", "image/webp")) return null to null
  var drawable: Drawable? = null
  try {
    val frames = if (mime == "image/png") apngFrameCount(data, width, height) else null
    if (mime == "image/png" && frames == null) return null to null
    val systemFrames = if (frames == null) systemFrameCount(data, mime) else 0
    if (frames == null && systemFrames <= 1) return null to null
    val pixels = width.toLong() * height
    val apngTooLarge = frames != null && (frames > 200 || pixels > (64L * 1024 * 1024) / 4 / (frames + 4))
    if (width > 2048 || height > 2048 || pixels > 4_000_000 || apngTooLarge || systemFrames > 1000) {
      return null to R.string.image_anim_preview_limit
    }
    drawable = if (frames != null) {
      data.inputStream().use { ApngDrawable.decode(it) }
    } else {
      ImageDecoder.decodeDrawable(ImageDecoder.createSource(ByteBuffer.wrap(data))) { decoder, _, _ ->
        decoder.setTargetSize(previewWidth, previewHeight)
      }
    }
    val animation = when (val value = drawable) {
      is ApngDrawable -> {
        if (value.allocationByteCount > 64L * 1024 * 1024) throw IOException("APNG 解码内存超过上限")
        ViewerAnimation(value, "APNG")
      }
      is AnimatedImageDrawable -> ViewerAnimation(value, if (mime == "image/gif") "GIF" else "WebP")
      else -> null
    }
    return animation to null
  } catch (failure: Exception) {
    (drawable as? ApngDrawable)?.recycle()
    return null to R.string.image_anim_decode_failed
  } catch (failure: LinkageError) {
    // Missing/unsupported native ABI is an inline fallback, not an app crash.
    return null to R.string.image_anim_decoder_unavailable
  }
}
