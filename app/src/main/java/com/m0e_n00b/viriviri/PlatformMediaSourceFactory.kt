package com.m0e_n00b.viriviri

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource

/** Builds sources for the existing PlayerSession only; this factory never creates a player. */
internal class PlatformMediaSourceFactory(context: Context) {
  private val context = context.applicationContext

  fun create(source: PlaybackSource): MediaSource = when (source) {
    is PlaybackSource.Progressive -> progressive(source)
    is PlaybackSource.Merged -> MergingMediaSource(progressive(source.video), progressive(source.audio))
  }

  private fun progressive(source: PlaybackSource.Progressive): MediaSource {
    val item = MediaItem.Builder().setUri(source.uri).setMimeType(source.mimeType).build()
    return ProgressiveMediaSource.Factory(progressiveDataSourceFactory(context, source)).createMediaSource(item)
  }
}

internal fun progressiveDataSourceFactory(
    context: Context,
    source: PlaybackSource.Progressive,
): DefaultDataSource.Factory {
  val http = DefaultHttpDataSource.Factory().setDefaultRequestProperties(source.headers.toMap())
  // Media3 1.4.1 routes asset:/// to AssetDataSource and preserves each DASH track's HTTP headers.
  return DefaultDataSource.Factory(context, http)
}
