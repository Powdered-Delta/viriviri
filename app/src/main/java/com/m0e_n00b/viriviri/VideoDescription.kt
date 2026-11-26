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
import com.m0e_n00b.spatialworkbench.compose.LocalWorkbenchTheme
import com.m0e_n00b.spatialworkbench.core.CinemaPalette

/** Both hosts consume the same identity-checked detail request; no per-view network call. */
@Composable
internal fun VideoDescription(app: ViriViriAppState, palette: CinemaPalette) {
  val context by app.videoContext.collectAsState()
  val ui by app.state.collectAsState()
  val identity = ui.selected?.identity
  val detailsError = context.detailsError
  val style = LocalWorkbenchTheme.current.panelFor(palette)
  key(identity) {
    Column {
      Text(stringResource(R.string.playback_description), color = style.text)
      when {
        identity == null -> Text(stringResource(R.string.detail_select_description), color = style.secondaryText)
        !app.supports(PlatformFeature.DETAILS) -> Text(stringResource(R.string.detail_description_unsupported), color = style.secondaryText)
        context.identity != identity || context.loadingDetails -> Text(stringResource(R.string.detail_description_loading), color = style.secondaryText)
        detailsError != null -> {
          Text(stringResource(R.string.detail_description_error, detailsError), color = style.secondaryText)
          TextButton(onClick = app::retryVideoContext) { Text(stringResource(R.string.detail_description_retry), color = style.text) }
        }
        !context.detailsLoaded -> Text(stringResource(R.string.detail_description_loading), color = style.secondaryText)
        context.details.description.isNullOrBlank() -> Text(stringResource(R.string.detail_no_description), color = style.secondaryText)
        else -> {
          val text = context.details.description.orEmpty()
          VideoRichText(text, app, palette, context.identity)
        }
      }
    }
  }
}
