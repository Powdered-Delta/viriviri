package com.m0e_n00b.viriviri

import android.graphics.Bitmap
import org.json.JSONObject

internal data class SeekStoryboard(
    val images: List<String>,
    val seconds: List<Long>,
    val columns: Int,
    val rows: Int,
    val tileWidth: Int,
    val tileHeight: Int,
) {
  private val tilesPerImage get() = columns * rows

  fun tileAt(second: Long): Int {
    val index = seconds.binarySearch(second)
    return (if (index >= 0) index else -index - 2).coerceAtLeast(0)
  }

  fun pageFor(tile: Int): String? = images.getOrNull(tile / tilesPerImage)

  fun crop(image: Bitmap, tile: Int): Bitmap? {
    val slot = tile % tilesPerImage
    val scale = image.width / (columns * tileWidth).toFloat()
    val width = (tileWidth * scale).toInt()
    val height = (tileHeight * scale).toInt()
    val x = ((slot % columns) * tileWidth * scale).toInt()
    val y = ((slot / columns) * tileHeight * scale).toInt()
    if (width <= 0 || height <= 0 || x + width > image.width || y + height > image.height) return null
    return Bitmap.createBitmap(image, x, y, width, height)
  }
}

internal fun parseSeekStoryboard(data: JSONObject): SeekStoryboard? {
  val urls = data.optJSONArray("image") ?: return null
  val timestamps = data.optJSONArray("index") ?: return null
  val columns = data.optInt("img_x_len")
  val rows = data.optInt("img_y_len")
  val tileWidth = data.optInt("img_x_size")
  val tileHeight = data.optInt("img_y_size")
  if (columns !in 1..100 || rows !in 1..100 || tileWidth !in 1..1024 || tileHeight !in 1..1024) return null
  val images = (0 until urls.length()).map { normalizedThumbnailUrl(urls.optString(it)) ?: return null }
  val seconds = (0 until timestamps.length()).map { timestamps.optLong(it, -1L) }
  if (images.isEmpty() || seconds.isEmpty() || seconds.first() < 0 || seconds.zipWithNext().any { (a, b) -> a > b }) return null
  return SeekStoryboard(images, seconds, columns, rows, tileWidth, tileHeight)
}
