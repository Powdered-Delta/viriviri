package com.m0e_n00b.viriviri

/** Pure source descriptions; the Android host alone creates Media3 objects for its existing player. */
internal sealed interface PlaybackSource {
  /** Supports local asset/file/content URIs as well as network streams. No network factory is implied. */
  data class Progressive(
      val uri: String,
      val mimeType: String? = null,
      val headers: Map<String, String> = emptyMap(),
      val frameRate: Float? = null,
  ) : PlaybackSource {
    init {
      require(uri.isNotBlank()) { "Playback URI must not be blank" }
      require(mimeType == null || mimeType.isNotBlank()) { "mimeType must be null or non-blank" }
    }
  }

  /** Independent video/audio streams merged by the host, not a second player or video output. */
  data class Merged(val video: Progressive, val audio: Progressive) : PlaybackSource
}

internal fun parseVideoFrameRate(metadata: String): Float? {
  val numerator = metadata.substringBefore('/').trim().toFloatOrNull() ?: return null
  val denominator = metadata.substringAfter('/', "1").trim().toFloatOrNull() ?: return null
  if (denominator <= 0f) return null
  return (numerator / denominator).takeIf { it.isFinite() && it > 0f }
}
