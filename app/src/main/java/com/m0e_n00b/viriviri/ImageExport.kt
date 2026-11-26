package com.m0e_n00b.viriviri

import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import java.io.File
import java.io.OutputStream
import java.util.UUID

class ImageFileProvider : FileProvider()

/** Publish only complete originals. Failure/cancellation removes the pending MediaStore row. */
internal fun saveViewerImage(context: Context, image: ViewerImage) {
  val resolver = context.contentResolver
  val values = ContentValues().apply {
    put(MediaStore.Images.Media.DISPLAY_NAME, "viriviri-${UUID.randomUUID()}.${image.extension}")
    put(MediaStore.Images.Media.MIME_TYPE, image.mime)
    put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/ViriViri")
    put(MediaStore.Images.Media.IS_PENDING, 1)
  }
  val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
      ?: throw ImageViewerFailure(R.string.image_save_create_failed)
  try {
    (resolver.openOutputStream(uri) ?: throw ImageViewerFailure(R.string.image_save_write_failed)).use { writeOriginal(it, image.bytes) }
    if (Thread.currentThread().isInterrupted) throw InterruptedException()
    if (resolver.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null) != 1)
      throw ImageViewerFailure(R.string.image_save_incomplete)
  } catch (failure: Exception) {
    runCatching { resolver.delete(uri, null, null) }
    throw failure
  }
}

/** Share only a narrow cache path, preserving bytes/MIME and temporary receiver read access. */
internal fun viewerShareIntent(context: Context, image: ViewerImage): Intent {
  if (Intent(Intent.ACTION_SEND).apply { type = image.mime }.resolveActivity(context.packageManager) == null)
    throw ImageViewerFailure(R.string.image_share_no_target)
  val directory = File(context.cacheDir, "shared-images").apply { if (!exists() && !mkdirs()) throw ImageViewerFailure(R.string.image_share_cache_create_failed) }
  val files = directory.listFiles()?.filter { it.isFile }.orEmpty()
  val cutoff = System.currentTimeMillis() - 24 * 60 * 60 * 1000L
  files.filter { it.lastModified() < cutoff }.forEach { it.delete() }
  val retained = directory.listFiles()?.filter { it.isFile }.orEmpty()
  if (retained.size >= 8 || retained.sumOf { it.length() } + image.bytes.size > 64L * 1024 * 1024)
    throw ImageViewerFailure(R.string.image_share_cache_full)
  val file = File(directory, "viriviri-${UUID.randomUUID()}.${image.extension}")
  try {
    file.outputStream().use { writeOriginal(it, image.bytes) }
    if (Thread.currentThread().isInterrupted) throw InterruptedException()
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.image-files", file)
    val send = Intent(Intent.ACTION_SEND).apply {
      type = image.mime
      putExtra(Intent.EXTRA_STREAM, uri)
      clipData = ClipData.newUri(context.contentResolver, context.getString(R.string.image_viewer_title), uri)
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    return Intent.createChooser(send, context.getString(R.string.image_share_chooser)).apply { addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) }
  } catch (failure: Exception) { file.delete(); throw failure }
}

private fun writeOriginal(output: OutputStream, bytes: ByteArray) {
  var offset = 0
  while (offset < bytes.size) {
    if (Thread.currentThread().isInterrupted) throw InterruptedException()
    val count = minOf(16384, bytes.size - offset)
    output.write(bytes, offset, count)
    offset += count
  }
}
