package com.m0e_n00b.viriviri

import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material.Text
import androidx.compose.runtime.*
import androidx.compose.ui.unit.dp
import com.m0e_n00b.spatialworkbench.compose.LocalWorkbenchTheme
import com.m0e_n00b.spatialworkbench.core.CinemaPalette
import java.text.DateFormat
import java.util.Date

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
      (details?.views ?: selected.viewCount)?.let { stringResource(R.string.detail_metadata_views, formatMetric(it)) },
      (details?.danmaku ?: selected.danmakuCount)?.let { stringResource(R.string.detail_metadata_danmaku, formatMetric(it)) },
      (details?.likes ?: selected.likeCount)?.let { stringResource(R.string.detail_metadata_likes, formatMetric(it)) },
      details?.coins?.let { stringResource(R.string.detail_metadata_coins, formatMetric(it)) },
      (details?.favorites ?: selected.favoriteCount)?.let { stringResource(R.string.detail_metadata_favorites, formatMetric(it)) },
      selected.durationSeconds?.let { formatTransportTimecode(it * 1000L) })
  val locale = LocalConfiguration.current.locales[0]
  Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
    if (metrics.isNotEmpty()) Text(metrics.joinToString(" · "), color = style.secondaryText)
    date?.let { Text(stringResource(R.string.profile_published,
        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, locale).format(Date(it * 1000))), color = style.secondaryText) }
    Text(listOfNotNull(selected.videoId, when (details?.copyright) { 1 -> stringResource(R.string.detail_original); 2 -> stringResource(R.string.detail_reposted); else -> null }).joinToString(" · "), color = style.secondaryText)
  }
}
