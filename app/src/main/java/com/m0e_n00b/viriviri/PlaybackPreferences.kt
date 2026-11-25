package com.m0e_n00b.viriviri

import org.json.JSONArray
import org.json.JSONObject

data class PlaybackPreferences(
    val preferHardware: Boolean = true,
    val tryGuest1080p: Boolean = true,
    val quality: PlaybackQuality = PlaybackQuality.AUTO,
    val speeds: List<Float> = PlaybackSpeedControl.supportedSpeeds,
    val speed: Float = 1f,
    val ratio: PlaybackDisplayRatio = PlaybackDisplayRatio.AUTO,
    val seekSeconds: Int = 10,
    val autoplay: Boolean = true,
    val resume: Boolean = true,
) {
  fun normalized(): PlaybackPreferences {
    val options = (speeds.mapNotNull(PlaybackSpeedControl::parse) + 1f).distinct().sorted()
    val defaultSpeed = PlaybackSpeedControl.parse(speed)?.takeIf { it in options } ?: 1f
    return copy(speeds = options, speed = defaultSpeed, seekSeconds = seekSeconds.takeIf { it in SEEK_STEPS } ?: 10)
  }

  fun encode(): String = JSONObject()
      .put("hardware", preferHardware).put("guest1080p", tryGuest1080p)
      .put("quality", quality.name).put("speeds", JSONArray(speeds)).put("speed", speed)
      .put("ratio", ratio.name).put("seekSeconds", seekSeconds)
      .put("autoplay", autoplay).put("resume", resume).toString()

  companion object {
    val SEEK_STEPS = listOf(5, 10, 15, 30)

    fun decode(raw: String?): PlaybackPreferences {
      val json = raw?.let { runCatching { JSONObject(it) }.getOrNull() } ?: return PlaybackPreferences()
      val options = json.optJSONArray("speeds")
      return PlaybackPreferences(
          preferHardware = json.optBoolean("hardware", true),
          tryGuest1080p = json.optBoolean("guest1080p", true),
          quality = PlaybackQuality.entries.firstOrNull { it.name == json.optString("quality") } ?: PlaybackQuality.AUTO,
          speeds = options?.let { values -> List(values.length()) { values.optDouble(it).toFloat() } }
              ?: PlaybackSpeedControl.supportedSpeeds,
          speed = json.optDouble("speed", 1.0).toFloat(),
          ratio = PlaybackDisplayRatio.entries.firstOrNull { it.name == json.optString("ratio") } ?: PlaybackDisplayRatio.AUTO,
          seekSeconds = json.optInt("seekSeconds", 10),
          autoplay = json.optBoolean("autoplay", true),
          resume = json.optBoolean("resume", true),
      ).normalized()
    }
  }
}
