package com.m0e_n00b.viriviri

import android.content.res.Resources
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.widget.ImageView
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

internal data class ImageViewerFeedback(
    @androidx.annotation.StringRes val messageRes: Int,
    val httpCode: Int? = null,
) {
  fun text(resources: Resources): String =
      httpCode?.let { resources.getString(messageRes, it) } ?: resources.getString(messageRes)
}

internal class ImageViewerFailure(@androidx.annotation.StringRes messageRes: Int, httpCode: Int? = null) : IOException() {
  val feedback = ImageViewerFeedback(messageRes, httpCode)
}

internal data class ImageSource(val key: String, val url: String)
internal data class ViewerImage(val bytes: ByteArray, val bitmap: Bitmap, val mime: String, val extension: String,
    val width: Int, val height: Int, val animation: ViewerAnimation? = null, @androidx.annotation.StringRes val animationNoticeRes: Int? = null)
internal data class ImageViewerState(val token: Long = 0, val source: ImageSource? = null,
    val image: ViewerImage? = null, val loading: Boolean = false, val error: ImageViewerFeedback? = null,
    val exporting: Boolean = false, val message: ImageViewerFeedback? = null, val playing: Boolean = true,
    val activeHost: Long? = null)
internal data class ImageViewerLease(val token: Long, val host: Long)

/** One current original, no history. No account credentials, comment state, Surface or player. */
internal class ImageViewerController(
    private val context: Context,
    private val scope: CoroutineScope,
    private val requestHeaders: () -> Map<String, String> = { emptyMap() },
) {
  private val mutable = MutableStateFlow(ImageViewerState())
  val state = mutable.asStateFlow()
  private var sequence = 0L
  private var hostSequence = 0L
  private var lease: ImageViewerLease? = null
  private var admission: () -> Boolean = { false }
  private var hostOwner: Any? = null
  private var imageView: ImageView? = null
  private var load: Job? = null
  private var export: Job? = null
  private val downloads = Semaphore(1)
  private val exports = Semaphore(1)

  fun open(source: ImageSource) {
    close()
    mutable.value = ImageViewerState(token = ++sequence, source = source, loading = true)
    fetch(mutable.value.token)
  }
  fun close() {
    load?.cancel(); load = null
    export?.cancel(); export = null
    revokeHost()
    state.value.image?.animation?.dispose()
    mutable.value = ImageViewerState(token = ++sequence)
  }
  fun claim(token: Long, owner: Any, admitted: () -> Boolean): ImageViewerLease? =
      if (state.value.token == token && state.value.source != null && admitted()) {
        revokeHost()
        ImageViewerLease(token, ++hostSequence).also {
          lease = it; hostOwner = owner; admission = admitted
          mutable.value = state.value.copy(activeHost = it.host)
        }
      } else null
  private fun revokeHost() {
    state.value.image?.animation?.stop()
    imageView?.setImageDrawable(null); imageView = null
    lease = null; hostOwner = null; admission = { false }
    mutable.value = state.value.copy(activeHost = null)
  }
  fun pauseHost(owner: Any) { if (hostOwner === owner) revokeHost() }
  fun release(value: ImageViewerLease) { if (lease == value) revokeHost() }
  fun bind(value: ImageViewerLease, view: ImageView) {
    if (!valid(value)) return
    val animation = state.value.image?.animation ?: return
    if (imageView !== view) {
      imageView?.setImageDrawable(null)
      animation.stop()
      imageView = view
    }
    if (view.drawable !== animation.drawable) view.setImageDrawable(animation.drawable)
    if (state.value.playing) animation.play {
      if (valid(value) && state.value.image?.animation === animation) {
        mutable.value = state.value.copy(playing = false)
      }
    } else animation.stop()
  }
  fun unbind(value: ImageViewerLease, view: ImageView) {
    if (lease == value && imageView === view) {
      state.value.image?.animation?.stop()
      view.setImageDrawable(null); imageView = null
    }
  }
  fun togglePlayback(value: ImageViewerLease) {
    if (!valid(value) || state.value.image?.animation == null) return
    mutable.value = state.value.copy(playing = !state.value.playing)
    imageView?.let { bind(value, it) }
  }
  fun valid(value: ImageViewerLease) = lease == value && state.value.token == value.token && admission()
  fun close(value: ImageViewerLease) { if (valid(value)) close() }
  fun retry(value: ImageViewerLease) {
    if (valid(value) && !state.value.loading && state.value.image == null) fetch(value.token)
  }
  private fun fetch(token: Long) {
    val source = state.value.source ?: return
    load?.cancel()
    mutable.value = state.value.copy(loading = true, error = null)
    load = scope.launch {
      downloads.withPermit {
        var decoded: ViewerImage? = null
        try {
          // Keep ownership outside runInterruptible: cancellation can discard its return value.
          runInterruptible(Dispatchers.IO) { decoded = loadOriginalImage(source.url, requestHeaders()) }
          ensureActive()
          if (state.value.token == token) {
            mutable.value = state.value.copy(image = decoded, loading = false)
            decoded = null // Ownership transfers only after generation validation.
          }
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (failure: Exception) {
          if (state.value.token == token) mutable.value = state.value.copy(loading = false,
              error = (failure as? ImageViewerFailure)?.feedback ?: ImageViewerFeedback(R.string.image_load_failed))
        } finally { decoded?.animation?.dispose() }
      }
    }
  }
  fun save(value: ImageViewerLease) = export(value, share = null)
  fun share(value: ImageViewerLease, launch: (Intent) -> Boolean) = export(value, share = launch)
  private fun export(value: ImageViewerLease, share: ((Intent) -> Boolean)?) {
    if (!valid(value) || state.value.exporting) return
    val image = state.value.image ?: return
    mutable.value = state.value.copy(exporting = true, message = null)
    export = scope.launch {
      try {
        if (share == null) {
          exports.withPermit { runInterruptible(Dispatchers.IO) { saveViewerImage(context, image) } }
          ensureActive()
          if (state.value.token == value.token) mutable.value = state.value.copy(message = ImageViewerFeedback(R.string.image_saved))
        } else {
          val intent = exports.withPermit { runInterruptible(Dispatchers.IO) { viewerShareIntent(context, image) } }
          ensureActive()
          // Launch only from the original, still RESUMED host; never resolve a new Activity here.
          if (valid(value)) {
            val launched = share(intent)
            mutable.value = state.value.copy(message = if (launched) ImageViewerFeedback(R.string.image_share_opened) else ImageViewerFeedback(R.string.image_share_open_failed))
          }
        }
      } catch (cancelled: CancellationException) { throw cancelled }
      catch (failure: Exception) {
        if (state.value.token == value.token) mutable.value = state.value.copy(message = (failure as? ImageViewerFailure)?.feedback ?: ImageViewerFeedback(R.string.image_export_failed))
      } finally {
        if (state.value.token == value.token) mutable.value = state.value.copy(exporting = false)
      }
    }
  }
}

/** Original-source bytes are bounded independently from thumbnail decoding. */
private fun loadOriginalImage(raw: String, headers: Map<String, String>): ViewerImage {
  var url = URL(normalizedThumbnailUrl(raw) ?: throw ImageViewerFailure(R.string.image_invalid_url))
  var bytes: ByteArray? = null
  repeat(6) {
    if (bytes != null) return@repeat
    if (url.protocol != "https") throw ImageViewerFailure(R.string.image_https_required)
    if (Thread.currentThread().isInterrupted) throw InterruptedException()
    val connection = url.openConnection() as HttpURLConnection
    try {
      connection.connectTimeout = 8000; connection.readTimeout = 12000
      connection.instanceFollowRedirects = false
      connection.setRequestProperty("User-Agent", "ViriViri/0.1")
      headers.forEach { (name, value) -> connection.setRequestProperty(name, value) }
      val code = connection.responseCode
      if (code in listOf(301, 302, 303, 307, 308)) {
        url = URL(url, connection.getHeaderField("Location") ?: throw ImageViewerFailure(R.string.image_redirect_missing))
      } else {
        if (code !in 200..299) throw ImageViewerFailure(R.string.image_http_failed, code)
        val maximum = 24 * 1024 * 1024
        if (connection.contentLengthLong > maximum) throw ImageViewerFailure(R.string.image_too_large)
        bytes = connection.inputStream.use { input ->
          val output = ByteArrayOutputStream()
          val buffer = ByteArray(16384)
          while (true) {
            if (Thread.currentThread().isInterrupted) throw InterruptedException()
            val count = input.read(buffer)
            if (count < 0) break
            if (output.size() + count > maximum) throw ImageViewerFailure(R.string.image_too_large)
            output.write(buffer, 0, count)
          }
          output.toByteArray()
        }
      }
    } finally { connection.disconnect() }
  }
  val data = bytes ?: throw ImageViewerFailure(R.string.image_redirect_limit)
  val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
  BitmapFactory.decodeByteArray(data, 0, data.size, bounds)
  if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw ImageViewerFailure(R.string.image_bad_format)
  val mime = bounds.outMimeType ?: throw ImageViewerFailure(R.string.image_missing_type)
  val extension = when (mime) {
    "image/jpeg" -> "jpg"; "image/png" -> "png"; "image/webp" -> "webp"
    "image/gif" -> "gif"; "image/bmp", "image/x-ms-bmp" -> "bmp"
    "image/heif", "image/heic" -> "heic"; "image/avif" -> "avif"
    else -> throw ImageViewerFailure(R.string.image_unsupported_format)
  }
  var sample = 1
  while (bounds.outWidth / sample > 2048 || bounds.outHeight / sample > 2048 ||
      (bounds.outWidth.toLong() / sample) * (bounds.outHeight / sample) > 4_000_000L) sample *= 2
  if (Thread.currentThread().isInterrupted) throw InterruptedException()
  val bitmap = BitmapFactory.decodeByteArray(data, 0, data.size,
      BitmapFactory.Options().apply { inSampleSize = sample }) ?: throw ImageViewerFailure(R.string.image_decode_failed)
  val decoded = decodeViewerAnimation(data, mime, bounds.outWidth, bounds.outHeight, bitmap.width, bitmap.height)
  return ViewerImage(data, bitmap, mime, extension, bounds.outWidth, bounds.outHeight, decoded.first, decoded.second)
}
