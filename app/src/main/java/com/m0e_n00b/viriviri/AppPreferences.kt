package com.m0e_n00b.viriviri

import android.content.Context
import android.content.SharedPreferences
import java.nio.charset.StandardCharsets
import java.util.Base64

/** Non-sensitive application preferences. Authentication credentials belong in a separate secure store. */
interface AppPreferences {
  fun loadPlaybackPreferences(): PlaybackPreferences = PlaybackPreferences()

  fun savePlaybackPreferences(preferences: PlaybackPreferences) = Unit

  fun loadImmersiveEnvironmentId(): String?

  fun saveImmersiveEnvironmentId(id: String)

  fun loadSearchHistory(): List<String>

  fun saveSearchHistory(history: List<String>)

  fun loadPlaybackStageScale(): Float

  fun savePlaybackStageScale(scale: Float)

  /**
   * The MediaStage curvature. ONE value for every stage layer — see
   * [ViriViriUiState.playbackCurvature] for why the per-layer split was removed.
   */
  fun loadPlaybackCurvature(): PlaybackStageCurvature

  fun savePlaybackCurvature(curvature: PlaybackStageCurvature)

  /** Persisted user-adjusted world Y (metres) of the immersive video stage. Null = never adjusted. */
  fun loadWorkbenchStageY(): Float?

  fun saveWorkbenchStageY(y: Float)

  /** Clears the persisted stage Y so the next launch falls back to the authored default. */
  fun clearWorkbenchStageY()
}

internal class SharedPreferencesAppPreferences(context: Context) : AppPreferences {
  private val preferences: SharedPreferences =
      context.applicationContext.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

  override fun loadPlaybackPreferences() =
      PlaybackPreferences.decode(preferences.getString("playback_preferences", null))

  override fun savePlaybackPreferences(preferences: PlaybackPreferences) {
    this.preferences.edit().putString("playback_preferences", preferences.encode()).apply()
  }

  override fun loadImmersiveEnvironmentId(): String? =
      preferences.all[KEY_IMMERSIVE_ENVIRONMENT] as? String

  override fun saveImmersiveEnvironmentId(id: String) {
    preferences.edit().putString(KEY_IMMERSIVE_ENVIRONMENT, id).apply()
  }

  override fun loadSearchHistory(): List<String> =
      AppPreferenceCodec.decodeHistory(preferences.getString(KEY_SEARCH_HISTORY, null))

  override fun saveSearchHistory(history: List<String>) {
    preferences.edit().putString(KEY_SEARCH_HISTORY, AppPreferenceCodec.encodeHistory(history)).apply()
  }

  override fun loadPlaybackStageScale(): Float =
      AppPreferenceCodec.decodeStageScale(preferences.getString(KEY_PLAYBACK_STAGE_SCALE, null))

  override fun savePlaybackStageScale(scale: Float) {
    preferences.edit().putString(KEY_PLAYBACK_STAGE_SCALE, PlaybackCanvasSize.clampStageScale(scale).toString()).apply()
  }

  /**
   * Reads the shared curvature, falling back to the three pre-0.1 keys.
   *
   * Installs that ran the per-layer build persisted the same value under all three legacy keys, so
   * the fallback recovers the user's curvature instead of silently resetting the stage to flat. The
   * canonical key wins as soon as anything is saved on it, and the legacy keys are never written
   * again, so they die out on their own.
   */
  override fun loadPlaybackCurvature(): PlaybackStageCurvature {
    val stored =
        preferences.getString(KEY_PLAYBACK_CURVATURE, null)
            ?: LEGACY_PLAYBACK_CURVATURE_KEYS.firstNotNullOfOrNull {
              preferences.getString(it, null)
            }
    return AppPreferenceCodec.decodeCurvature(stored)
  }

  override fun savePlaybackCurvature(curvature: PlaybackStageCurvature) {
    preferences
        .edit()
        .putString(KEY_PLAYBACK_CURVATURE, AppPreferenceCodec.encodeCurvature(curvature))
        .apply()
  }

  override fun loadWorkbenchStageY(): Float? =
      AppPreferenceCodec.decodeStageY(preferences.getString(KEY_WORKBENCH_STAGE_Y, null))

  override fun saveWorkbenchStageY(y: Float) {
    preferences
        .edit()
        .putString(KEY_WORKBENCH_STAGE_Y, AppPreferenceCodec.clampStageY(y).toString())
        .apply()
  }

  override fun clearWorkbenchStageY() {
    preferences.edit().remove(KEY_WORKBENCH_STAGE_Y).apply()
  }

  private companion object {
    const val PREFERENCES_NAME = "viriviri_app_preferences"
    const val KEY_SEARCH_HISTORY = "search_history"
    const val KEY_IMMERSIVE_ENVIRONMENT = "immersive_environment"
    const val KEY_PLAYBACK_STAGE_SCALE = "playback_stage_scale"
    const val KEY_PLAYBACK_CURVATURE = "playback_stage_curvature"

    /**
     * Keys written by the per-layer curvature build. Read-only from here on: they exist so a user's
     * curvature survives the upgrade, not as a second source of truth.
     */
    val LEGACY_PLAYBACK_CURVATURE_KEYS =
        listOf("playback_video_curvature", "playback_danmaku_curvature", "playback_backdrop_curvature")
    const val KEY_WORKBENCH_STAGE_Y = "workbench_stage_y"
  }
}

internal object AppPreferenceCodec {
  private val encoder = Base64.getUrlEncoder().withoutPadding()
  private val decoder = Base64.getUrlDecoder()

  fun encodeHistory(history: List<String>): String =
      history
          .asSequence()
          .map(String::trim)
          .filter(String::isNotBlank)
          .distinct()
          .joinToString(",") { entry ->
            encoder.encodeToString(entry.toByteArray(StandardCharsets.UTF_8))
          }

  fun decodeHistory(encodedHistory: String?): List<String> =
      encodedHistory
          ?.takeIf(String::isNotBlank)
          ?.split(',')
          ?.mapNotNull { entry ->
            runCatching { String(decoder.decode(entry), StandardCharsets.UTF_8).trim() }.getOrNull()
          }
          ?.filter(String::isNotBlank)
          ?.distinct()
          .orEmpty()

  fun decodeStageScale(encodedScale: String?): Float =
      encodedScale?.toFloatOrNull()?.let(PlaybackCanvasSize::clampStageScale) ?: PlaybackCanvasSize.STANDARD.scale

  fun encodeCurvature(curvature: PlaybackStageCurvature): String =
      (curvature.radiusOrNull() ?: PlaybackStageCurvature.FLAT_SENTINEL).toString()

  fun decodeCurvature(encodedRadius: String?): PlaybackStageCurvature =
      PlaybackStageCurvature.fromRadius(encodedRadius?.toFloatOrNull())

  /**
   * Decodes a persisted stage world-Y (metres). Null/malformed returns null (caller falls back
   * to the authored default). Values outside the comfortable clamp are clamped on read too, so a
   * stale/bad preference can never sink the stage below the floor.
   */
  fun decodeStageY(encodedY: String?): Float? =
      encodedY?.toFloatOrNull()?.let(::clampStageY)

  /** Stage world-Y clamp: floor-level is unsafe for seated/standing comfort; 3m keeps it reachable. */
  fun clampStageY(y: Float): Float =
      if (y.isFinite()) y.coerceIn(MIN_STAGE_Y_METERS, MAX_STAGE_Y_METERS) else STAGE_DEFAULT_WORLD_Y

  private const val MIN_STAGE_Y_METERS = 0.6f
  private const val MAX_STAGE_Y_METERS = 3.0f
}
