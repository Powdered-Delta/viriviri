package com.m0e_n00b.spatialworkbench.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.Divider
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Surface
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Host presentation for pages drawn directly over an immersive stage. */
val LocalTransparentWorkbenchPage = staticCompositionLocalOf { false }

@Composable
fun WorkbenchPage(
    modifier: Modifier = Modifier,
    style: WorkbenchPanelStyle = LocalWorkbenchTheme.current.panel,
    background: Color = style.background,
    content: @Composable ColumnScope.() -> Unit,
) {
  Column(
      modifier.fillMaxSize()
          .background(if (LocalTransparentWorkbenchPage.current) Color.Transparent else background)
          .padding(horizontal = style.horizontalPadding),
      verticalArrangement = Arrangement.spacedBy(LocalWorkbenchTheme.current.pageSpacing),
      content = content,
  )
}

@Composable
fun WorkbenchPageHeader(
    title: String,
    style: WorkbenchPanelStyle = LocalWorkbenchTheme.current.panel,
    subtitle: String? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: @Composable RowScope.() -> Unit = {},
) {
  val immersive = LocalTransparentWorkbenchPage.current
  val heading = if (immersive) {
    Modifier.clip(MaterialTheme.shapes.medium).background(style.surface)
  } else Modifier
  Column(heading) {
    Row(Modifier.fillMaxWidth().padding(horizontal = if (immersive) LocalWorkbenchTheme.current.cardInset else 0.dp),
        verticalAlignment = Alignment.CenterVertically) {
      leading?.invoke()
      Column(Modifier.weight(1f)) {
        WorkbenchTitle(title, style, maxLines = 1)
        subtitle?.let { WorkbenchSecondaryText(it, style, maxLines = 1) }
      }
      trailing()
    }
    if (!immersive) Divider(color = style.border.copy(alpha = LocalWorkbenchTheme.current.dividerOpacity))
  }
}

@Composable
fun WorkbenchMediaCard(
    thumbnailWidth: Dp,
    thumbnailHeight: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: WorkbenchPanelStyle = LocalWorkbenchTheme.current.panel,
    selected: Boolean = false,
    thumbnail: @Composable BoxScope.() -> Unit,
    trailing: @Composable RowScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
  val tokens = LocalWorkbenchTheme.current
  Row(
      modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium)
          .background(if (selected) style.surfaceStrong else style.surface)
          .clickable(onClick = onClick).padding(tokens.cardInset),
      horizontalArrangement = Arrangement.spacedBy(tokens.cardSpacing),
      verticalAlignment = Alignment.CenterVertically,
  ) {
    MediaThumbnailFrame(
        modifier = Modifier.clip(MaterialTheme.shapes.small),
        style = MediaThumbnailFrameStyle(thumbnailWidth, thumbnailHeight, style.background),
        content = thumbnail,
    )
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(tokens.cardDetailSpacing), content = content)
    trailing()
  }
}

@Composable
fun BoxScope.WorkbenchMediaBadge(label: String) {
  val tokens = LocalWorkbenchTheme.current
  Text(label, color = tokens.mediaForeground, fontSize = tokens.transportLabelSize,
      modifier = Modifier.align(Alignment.BottomEnd).padding(tokens.badgeInset)
          .background(tokens.mediaBadgeSurface, MaterialTheme.shapes.small)
          .padding(horizontal = tokens.badgeInset, vertical = 2.dp))
}

@Composable
fun WorkbenchDialogSurface(
    modifier: Modifier = Modifier,
    style: WorkbenchPanelStyle = LocalWorkbenchTheme.current.panel,
    content: @Composable ColumnScope.() -> Unit,
) {
  val tokens = LocalWorkbenchTheme.current
  Surface(modifier, shape = MaterialTheme.shapes.large, color = style.surface,
      contentColor = style.text, elevation = tokens.dialogElevation) {
    Column(Modifier.padding(tokens.dialogInset), verticalArrangement = Arrangement.spacedBy(tokens.pageSpacing),
        content = content)
  }
}
