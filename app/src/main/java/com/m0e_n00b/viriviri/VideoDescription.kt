package com.m0e_n00b.viriviri

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.m0e_n00b.spatialworkbench.compose.WorkbenchPanelStyle
import com.m0e_n00b.spatialworkbench.core.CinemaPalette

/** Both hosts consume the same identity-checked detail request; no per-view network call. */
@Composable
internal fun VideoDescription(app: ViriViriAppState, palette: CinemaPalette) {
  val context by app.videoContext.collectAsState()
  val ui by app.state.collectAsState()
  val identity = ui.selected?.identity
  val style = WorkbenchPanelStyle.fromPalette(palette)
  key(identity) {
    var expanded by remember { mutableStateOf(false) }
    var overflows by remember { mutableStateOf(false) }
    Column {
      Text("简介", color = style.text)
      when {
        identity == null -> Text("选择视频后查看简介", color = style.secondaryText)
        !app.supports(PlatformFeature.DETAILS) -> Text("当前平台不支持视频详情", color = style.secondaryText)
        context.identity != identity || context.loadingDetails -> Text("正在加载简介…", color = style.secondaryText)
        context.detailsError != null -> {
          Text("简介加载失败：${context.detailsError}", color = style.secondaryText)
          TextButton(onClick = app::retryVideoContext) { Text("重试简介", color = style.text) }
        }
        !context.detailsLoaded -> Text("正在加载简介…", color = style.secondaryText)
        context.details.description.isNullOrBlank() -> Text(stringResource(R.string.detail_no_description), color = style.secondaryText)
        else -> {
          val text = context.details.description.orEmpty()
          VideoRichText(text, app, palette, context.identity,
              modifier = if (expanded) Modifier.heightIn(max = 240.dp).verticalScroll(rememberScrollState()) else Modifier,
              maxLines = if (expanded) Int.MAX_VALUE else 5,
              onTextLayout = { if (!expanded) overflows = it.hasVisualOverflow })
          if (expanded || overflows) TextButton(onClick = { expanded = !expanded }) {
            Text(if (expanded) "收起简介" else "展开简介", color = style.text)
          }
        }
      }
    }
  }
}
