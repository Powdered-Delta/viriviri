package com.m0e_n00b.viriviri

import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import java.io.File
import java.io.IOException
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
      ?: throw IOException("无法创建本地图片，请检查可用存储空间")
  try {
    (resolver.openOutputStream(uri) ?: throw IOException("无法写入图片")).use { writeOriginal(it, image.bytes) }
    if (Thread.currentThread().isInterrupted) throw InterruptedException()
    if (resolver.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null) != 1)
      throw IOException("图片保存未完成")
  } catch (failure: Exception) {
    runCatching { resolver.delete(uri, null, null) }
    throw failure
  }
}

/** Share only a narrow cache path, preserving bytes/MIME and temporary receiver read access. */
internal fun viewerShareIntent(context: Context, image: ViewerImage): Intent {
  if (Intent(Intent.ACTION_SEND).apply { type = image.mime }.resolveActivity(context.packageManager) == null)
    throw IOException("没有可接收图片的分享应用，可先保存到本地")
  val directory = File(context.cacheDir, "shared-images").apply { if (!exists() && !mkdirs()) throw IOException("无法创建图片分享缓存") }
  val files = directory.listFiles()?.filter { it.isFile }.orEmpty()
  val cutoff = System.currentTimeMillis() - 24 * 60 * 60 * 1000L
  files.filter { it.lastModified() < cutoff }.forEach { it.delete() }
  val retained = directory.listFiles()?.filter { it.isFile }.orEmpty()
  if (retained.size >= 8 || retained.sumOf { it.length() } + image.bytes.size > 64L * 1024 * 1024)
    throw IOException("图片分享缓存已满，旧文件保留 24 小时供接收应用读取，请稍后重试")
  val file = File(directory, "viriviri-${UUID.randomUUID()}.${image.extension}")
  try {
    file.outputStream().use { writeOriginal(it, image.bytes) }
    if (Thread.currentThread().isInterrupted) throw InterruptedException()
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.image-files", file)
    val send = Intent(Intent.ACTION_SEND).apply {
      type = image.mime
      putExtra(Intent.EXTRA_STREAM, uri)
      clipData = ClipData.newUri(context.contentResolver, "图片", uri)
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    return Intent.createChooser(send, "分享图片").apply { addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) }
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
