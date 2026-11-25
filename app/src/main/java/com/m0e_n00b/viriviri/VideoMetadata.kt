package com.m0e_n00b.viriviri

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material.Text
import androidx.compose.runtime.*
import androidx.compose.ui.unit.dp
import com.m0e_n00b.spatialworkbench.compose.LocalWorkbenchTheme
import com.m0e_n00b.spatialworkbench.core.CinemaPalette
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Matching view response owns dates/statistics; list metadata is only an initial fallback. */
@Composable
internal fun VideoMetadata(app: ViriViriAppState, palette: CinemaPalette) {
  val ui by app.state.collectAsState()
  val context by app.videoContext.collectAsState()
  val selected = ui.selected ?: return
  val style = LocalWorkbenchTheme.current.panelFor(palette)
  val details = context.takeIf { it.identity == selected.identity && it.detailsLoaded }?.details
  val date = details?.publishedAt ?: selected.publishedAtEpochSeconds?.takeIf { it > 0 && it <= Long.MAX_VALUE / 1000 }
  val metrics = listOfNotNull(
      (details?.views ?: selected.viewCount)?.let { "${detailCount(it)} 播放" },
      (details?.danmaku ?: selected.danmakuCount)?.let { "${detailCount(it)} 弹幕" },
      (details?.likes ?: selected.likeCount)?.let { "${detailCount(it)} 点赞" },
      details?.coins?.let { "${detailCount(it)} 投币" },
      (details?.favorites ?: selected.favoriteCount)?.let { "${detailCount(it)} 收藏" },
      selected.durationSeconds?.let { formatTransportTimecode(it * 1000L) })
  Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
    if (metrics.isNotEmpty()) Text(metrics.joinToString(" · "), color = style.secondaryText)
    date?.let { Text("发布于 " + SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA).format(Date(it * 1000)), color = style.secondaryText) }
    Text(listOfNotNull(selected.videoId, when (details?.copyright) { 1 -> "自制"; 2 -> "转载"; else -> null }).joinToString(" · "), color = style.secondaryText)
  }
}

private fun detailCount(value: Long): String = when {
  value >= 100_000_000L -> String.format(Locale.CHINA, "%.1f亿", value / 100_000_000.0)
  value >= 10_000L -> String.format(Locale.CHINA, "%.1f万", value / 10_000.0)
  else -> "$value"
}
