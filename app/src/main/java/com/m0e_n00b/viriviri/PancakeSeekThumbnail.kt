package com.m0e_n00b.viriviri

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.m0e_n00b.spatialworkbench.compose.LocalWorkbenchTheme
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.withContext

// Serialize native decoder calls, including when a drag ends while a network read is in flight.
private val thumbnailDispatcher = Dispatchers.IO.limitedParallelism(1)

@Composable
internal fun PancakeSeekThumbnail(
    app: ViriViriAppState, source: PlaybackSource.Progressive?, position: Long, duration: Long, modifier: Modifier,
) {
  val context = LocalContext.current.applicationContext
  val target by rememberUpdatedState(position / 1000)
  val ui by app.state.collectAsState()
  val storyboard = app.seekStoryboard.collectAsState().value?.takeIf { it.first == ui.appliedPlaybackIdentity }?.second
  val tile = storyboard?.tileAt(position / 1000)
  val page = tile?.let { storyboard?.pageFor(it) }
  val images by app.thumbnailStates.collectAsState()
  LaunchedEffect(page) { if (page != null) app.requestThumbnail(page) }
  val sprite = (images[page] as? ThumbnailState.Ready)?.bitmap
  val storyboardFrame = remember(storyboard, sprite, tile) {
    if (sprite != null && tile != null) storyboard?.crop(sprite, tile) else null
  }
  var thumbnail by remember(source) { mutableStateOf<Pair<Long, Bitmap>?>(null) }
  val useDecoder = storyboard == null || page == null || images[page] == ThumbnailState.Failed
  LaunchedEffect(source, useDecoder) {
    if (source == null || !useDecoder) return@LaunchedEffect
    withContext(thumbnailDispatcher) {
      try {
        MediaMetadataRetriever().use { reader ->
          val uri = Uri.parse(source.uri)
          when (uri.scheme) {
            "http", "https" -> reader.setDataSource(source.uri, source.headers)
            "asset" -> context.assets.openFd(uri.path.orEmpty().trimStart('/')).use {
              reader.setDataSource(it.fileDescriptor, it.startOffset, it.length)
            }
            else -> reader.setDataSource(context, uri)
          }
          snapshotFlow { target }.conflate().collect { second ->
            val frame = reader.getScaledFrameAtTime(second * 1_000_000L,
                MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 256, 144)
            thumbnail = frame?.let { second to it }
          }
        }
      } catch (cancel: kotlinx.coroutines.CancellationException) {
        throw cancel
      } catch (_: RuntimeException) {
        // The timestamp stays available for streams without extractable thumbnails.
      } catch (_: IOException) {
        // A preview failure must not interrupt scrubbing or playback.
      }
    }
  }
  BoxWithConstraints(modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
    val width = minOf(128.dp, maxWidth)
    val fraction = position.toFloat() / duration.coerceAtLeast(1)
    val x = (maxWidth * fraction - width / 2).coerceIn(0.dp, maxWidth - width)
    Column(Modifier.offset(x = x).width(width).clip(MaterialTheme.shapes.small)
        .background(LocalWorkbenchTheme.current.mediaBadgeSurface), horizontalAlignment = Alignment.CenterHorizontally) {
      (storyboardFrame ?: thumbnail?.second)?.let {
        Image(it.asImageBitmap(), null, Modifier.fillMaxWidth().height(72.dp), contentScale = ContentScale.Fit)
      }
      Text(formatTransportTimecode(position), color = LocalWorkbenchTheme.current.mediaForeground)
    }
  }
}
