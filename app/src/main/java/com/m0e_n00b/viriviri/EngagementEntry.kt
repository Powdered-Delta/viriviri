package com.m0e_n00b.viriviri

import androidx.compose.ui.res.stringResource
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Comment
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.filled.Toll
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.outlined.Toll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.m0e_n00b.spatialworkbench.compose.LocalWorkbenchTheme
import com.m0e_n00b.spatialworkbench.compose.WorkbenchDialogSurface
import com.m0e_n00b.spatialworkbench.compose.WorkbenchPageHeader
import com.m0e_n00b.spatialworkbench.compose.WorkbenchPanelStyle
import com.m0e_n00b.spatialworkbench.core.CinemaPalette

/** Video-context controls shared by Viewer and the existing detail rail. No route or Surface. */
@Composable
internal fun EngagementEntry(app: ViriViriAppState, palette: CinemaPalette,
    onOpen: ((EngagementIdentity, EngagementMode) -> Unit)? = null, includeComments: Boolean = true,
    besideComments: Boolean = false) {
  if (!app.supports(PlatformFeature.LEGACY_INTERACTIONS)) return
  val controller = app.engagement ?: return
  val s by controller.state.collectAsState()
  val ui by app.state.collectAsState()
  val context by app.videoContext.collectAsState()
  val lifecycle = LocalLifecycleOwner.current.lifecycle
  val style = LocalWorkbenchTheme.current.panelFor(palette)
  val hostContext = androidx.compose.ui.platform.LocalContext.current
  val id = s.identity
  val mediaIdentity = ui.selected?.identity
  val allowed = mediaIdentity != null && (besideComments || !ui.engagementOpen) && !ui.accountOpen && !ui.profileOpen && app.currentLegacyMedia(id?.videoId) == mediaIdentity
  key(id, mediaIdentity) {
    var sheet by remember { mutableStateOf<EngagementMode?>(null) }
    var amount by remember { mutableStateOf(1) }
    var withLike by remember { mutableStateOf(false) }
    var recovery by remember { mutableStateOf(false) }
    var lease by remember { mutableStateOf<EngagementView?>(null) }
    DisposableEffect(id, mediaIdentity, lifecycle, allowed, ui.engagementOpen) {
      fun release() { lease?.let(controller::release); lease = null; sheet = null; recovery = false }
      fun sync() {
        if (allowed && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
          if (lease == null && id != null) lease = controller.claimEntry(id, besideComments) {
            // Re-read on every admission, including protocol preflight on the IO thread.
            // Do not wait for recomposition or the asynchronous identity binder to revoke old callbacks.
            val current = app.state.value
            lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) && current.selected?.identity == mediaIdentity && app.currentLegacyMedia(id.videoId) == mediaIdentity &&
                (besideComments || !current.engagementOpen) && !current.accountOpen && !current.profileOpen
          }
        } else release()
      }
      val observer = LifecycleEventObserver { _, _ -> sync() }
      lifecycle.addObserver(observer); sync()
      onDispose { lifecycle.removeObserver(observer); release() }
    }
    fun act(block: (EngagementView) -> Unit) {
      lease?.takeIf { allowed && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) && controller.valid(it) }?.let(block)
    }
    fun choose(mode: EngagementMode) = act { value ->
      if (id?.uid == null) { controller.prepareEntry(value, mode); return@act }
      sheet = if (sheet == mode) null else mode
      recovery = false; amount = 1; withLike = false
      if (sheet != null) controller.prepareEntry(value, mode)
    }
    LaunchedEffect(s.completed) {
      if ((s.completedAction == "coin" && sheet == EngagementMode.COINS) ||
          (s.completedAction == "favorite" && sheet == EngagementMode.FAVORITES)) sheet = null
    }
    val active = lease?.let(controller::valid) == true
    val idle = active && s.busy.isEmpty()
    val known = s.relation != null && !s.relationLoading && s.relationError == null
    val canReadLikeOnClick = s.guestMode && s.relation == null && !s.relationLoading && s.relationError == null
    val colors = ButtonDefaults.buttonColors(backgroundColor = style.accent, contentColor = style.accentContent,
        disabledBackgroundColor = style.surfaceStrong, disabledContentColor = style.secondaryText)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
      if (s.guestMode && id?.uid != null && !ui.engagementOpen) IncognitoInteractionNotice(style)
      Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
        EngagementIcon(if (s.relation?.liked == true) Icons.Filled.ThumbUp else Icons.Outlined.ThumbUp,
            if ("like" in s.unknown) stringResource(R.string.engagement_unconfirmed) else if (s.relation?.liked == true) stringResource(R.string.engagement_liked) else stringResource(R.string.engagement_like),
            s.relation?.liked == true, "like" in s.busy,
            idle && "like" !in s.unknown && (id?.uid == null || known || canReadLikeOnClick), style, Modifier.weight(1f)) { act(controller::like) }
        EngagementIcon(if ((s.relation?.coins ?: 0) > 0) Icons.Filled.Toll else Icons.Outlined.Toll,
            s.relation?.coins?.takeIf { it > 0 }?.let { stringResource(R.string.engagement_coins_added, it) } ?: stringResource(R.string.engagement_coin),
            (s.relation?.coins ?: 0) > 0, "coin" in s.busy, idle, style, Modifier.weight(1f)) { choose(EngagementMode.COINS) }
        EngagementIcon(if (s.relation?.favorite == true) Icons.Filled.Star else Icons.Outlined.StarBorder,
            if (s.relation?.favorite == true) stringResource(R.string.engagement_favorited) else stringResource(R.string.engagement_favorite), s.relation?.favorite == true,
            "favorite" in s.busy, idle, style, Modifier.weight(1f)) { choose(EngagementMode.FAVORITES) }
        val video = ui.selected
        EngagementIcon(Icons.Filled.Share, stringResource(R.string.common_share), false, false, !video?.videoUrl.isNullOrBlank(), style, Modifier.weight(1f)) {
          if (video != null) {
            val share = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
              type = "text/plain"
              putExtra(android.content.Intent.EXTRA_TEXT, "${video.title}\n${video.videoUrl}")
            }
            val chooser = android.content.Intent.createChooser(share, hostContext.getString(R.string.engagement_share_video))
            val activity = generateSequence(hostContext) { (it as? android.content.ContextWrapper)?.baseContext }
                .filterIsInstance<android.app.Activity>().firstOrNull()
            if (activity is PancakeActivity) activity.startActivity(chooser)
            else hostContext.startActivity(chooser.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
          }
        }
        if (includeComments) EngagementIcon(Icons.AutoMirrored.Outlined.Comment, stringResource(R.string.detail_comments), false, false, active, style, Modifier.weight(1f)) {
          act { value -> if (onOpen != null) onOpen(value.identity, EngagementMode.COMMENTS) else if (!ui.engagementOpen) app.openEngagement(value.identity, EngagementMode.COMMENTS) }
        }
      }
      if (id == null) {
        val loading = context.identity == ui.selected?.identity && context.loadingDetails
        Text(if (loading) stringResource(R.string.engagement_loading) else stringResource(R.string.engagement_unready), color = style.secondaryText)
        if (!loading && ui.selected != null) TextButton(onClick = {
          val current = app.state.value
          if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) && current.selected?.identity == ui.selected?.identity &&
              (besideComments || !current.engagementOpen) && !current.accountOpen && !current.profileOpen) app.retryVideoContext()
        }) { Text(stringResource(R.string.engagement_retry_details), color = style.text) }
      }
      if (s.relationLoading && s.busy.isEmpty()) Text(stringResource(R.string.engagement_syncing), color = style.secondaryText)
      s.message?.let { Text(it, color = style.secondaryText) }
      if (s.relationError != null || (s.unknown.any { it == "like" || it == "favorite" } && !s.relationLoading && !s.foldersLoading)) {
        Text(s.relationError ?: stringResource(R.string.engagement_unknown_notice), color = style.secondaryText)
        TextButton(enabled = idle, onClick = { act(controller::refreshEntry) }) { Text(stringResource(R.string.engagement_retry_sync), color = style.text) }
      }
      val dismissSheet = { sheet = null; recovery = false }
      val sheetContent: @Composable () -> Unit = {
        Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(LocalWorkbenchTheme.current.pageSpacing)) {
          WorkbenchPageHeader(if (sheet == EngagementMode.COINS) stringResource(R.string.engagement_coin) else stringResource(R.string.engagement_choose_folder), style) {
            PanelIconButton(Icons.Filled.Close, stringResource(R.string.common_close), style, onClick = dismissSheet)
          }
          if (sheet == EngagementMode.COINS) {
            val maximum = if (known && s.coinLimit != null) (s.coinLimit!! - s.relation!!.coins).coerceIn(0, 2) else 0
            LaunchedEffect(maximum) { if (maximum > 0) amount = amount.coerceIn(1, maximum) }
            Text(stringResource(R.string.engagement_coin_irreversible), color = style.secondaryText)
            s.message?.let { Text(it, color = style.text) }
            s.relationError?.let { error ->
              Text(error, color = style.secondaryText)
              TextButton(enabled = idle, onClick = { act(controller::refreshEntry) }) { Text(stringResource(R.string.engagement_retry_sync), color = style.text) }
            }
            if ("coin" in s.busy) Text(stringResource(R.string.engagement_coins_busy), color = style.secondaryText)
            when {
              "coin" in s.unknown -> {
                Text(stringResource(R.string.engagement_coin_unknown), color = style.text)
                if (!s.relationLoading) TextButton(enabled = idle, onClick = { act(controller::refreshEntry) }) { Text(stringResource(R.string.engagement_refresh_status), color = style.text) }
                s.relation?.let { Text(stringResource(R.string.engagement_coins_current, it.coins), color = style.secondaryText) }
                if ("coin" in s.reconciled && known) {
                  TextButton(enabled = idle, onClick = { recovery = !recovery }) { Text(stringResource(R.string.engagement_coin_recover), color = style.text) }
                  if (recovery) {
                    Text(stringResource(R.string.engagement_coin_recover_detail), color = style.secondaryText)
                    TextButton(enabled = idle, onClick = { act(controller::acknowledgeCoin); recovery = false }) { Text(stringResource(R.string.engagement_coin_acknowledge), color = style.text) }
                  }
                }
              }
              !known -> Text(stringResource(R.string.engagement_coin_loading), color = style.secondaryText)
              s.coinLimit == null -> {
                val loading = context.videoId == id?.videoId && context.loadingDetails
                Text(if (loading) stringResource(R.string.engagement_coin_info_loading) else stringResource(R.string.engagement_coin_limit_unknown), color = style.secondaryText)
                if (!loading) TextButton(enabled = idle, onClick = { act { app.retryVideoContext() } }) { Text(stringResource(R.string.engagement_retry_details), color = style.text) }
              }
              maximum == 0 -> Text(stringResource(R.string.engagement_coin_limit), color = style.secondaryText)
              else -> {
                Row { (1..maximum).forEach { n ->
                  TextButton(enabled = idle, onClick = { amount = n }) {
                    RadioButton(selected = amount == n, enabled = idle, onClick = { amount = n },
                        colors = RadioButtonDefaults.colors(selectedColor = style.accent, unselectedColor = style.secondaryText))
                    Text(stringResource(R.string.engagement_coin_count, n), color = style.text)
                  }
                } }
                if (s.relation?.liked != true) Row(verticalAlignment = Alignment.CenterVertically) {
                  Checkbox(checked = withLike, enabled = idle, onCheckedChange = { withLike = it },
                      colors = CheckboxDefaults.colors(checkedColor = style.accent, uncheckedColor = style.secondaryText))
                  Text(stringResource(R.string.engagement_also_like), color = style.text)
                }
                Button(enabled = idle && amount in 1..maximum, colors = colors,
                    onClick = { act { controller.coin(it, amount, withLike) } }) { Text(stringResource(R.string.engagement_confirm_coin, amount)) }
              }
            }
          } else {
            s.message?.let { Text(it, color = style.text) }
            if (s.foldersLoading) Text(stringResource(R.string.engagement_folders_loading), color = style.secondaryText)
            s.foldersError?.let {
              Text(it, color = style.secondaryText)
              TextButton(enabled = idle, onClick = { act { controller.prepareEntry(it, EngagementMode.FAVORITES) } }) { Text(stringResource(R.string.engagement_folders_retry), color = style.text) }
            }
            if (s.foldersLoaded && s.folders.isEmpty()) Text(stringResource(R.string.engagement_folders_empty), color = style.secondaryText)
            Column(Modifier.heightIn(max = 180.dp).verticalScroll(rememberScrollState())) {
              s.folders.forEach { folder ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                  Checkbox(checked = folder.id in s.selectedFolders, enabled = idle && !s.foldersLoading && s.foldersError == null && "favorite" !in s.unknown,
                      onCheckedChange = { act { controller.selectFolder(it, folder) } },
                      colors = CheckboxDefaults.colors(checkedColor = style.accent, uncheckedColor = style.secondaryText))
                  Text(folder.title, color = style.text)
                }
              }
            }
            val changed = s.selectedFolders != s.folders.filter { it.contains }.map { it.id }.toSet()
            Button(
                onClick = { act(controller::favorite) },
                enabled = idle && changed && s.foldersLoaded && !s.foldersLoading &&
                    s.foldersError == null && "favorite" !in s.unknown,
                colors = colors,
            ) { Text(if ("favorite" in s.busy) stringResource(R.string.engagement_folders_saving) else stringResource(R.string.engagement_folders_save)) }
          }
        }
      }
      if (sheet != null) {
        androidx.compose.ui.window.Dialog(onDismissRequest = dismissSheet,
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
          WorkbenchDialogSurface(Modifier.widthIn(max = 400.dp).fillMaxWidth(0.86f), style) {
            sheetContent()
          }
        }
      }
    }
  }
}

@Composable
internal fun IncognitoInteractionNotice(style: WorkbenchPanelStyle) {
  Text(stringResource(R.string.guest_mode_interaction_hint), color = style.secondaryText,
      style = MaterialTheme.typography.caption)
}

@Composable
private fun EngagementIcon(icon: ImageVector, label: String, selected: Boolean, busy: Boolean,
    enabled: Boolean, style: WorkbenchPanelStyle, modifier: Modifier, onClick: () -> Unit) {
  val selectionDescription = stringResource(when {
    busy -> R.string.engagement_submitting
    selected -> R.string.engagement_selected
    else -> R.string.engagement_not_selected
  })
  val filled = selected && enabled
  val tint = if (filled) style.accentContent else style.text
  TextButton(enabled = enabled, onClick = onClick,
      colors = ButtonDefaults.textButtonColors(backgroundColor = if (filled) style.accent else Color.Transparent),
      modifier = modifier.heightIn(min = 56.dp)
      .semantics { stateDescription = selectionDescription }) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
      if (busy) CircularProgressIndicator(Modifier.size(24.dp), color = tint, strokeWidth = 2.dp)
      else Icon(icon, contentDescription = null, tint = if (enabled) tint else style.secondaryText, modifier = Modifier.size(24.dp))
      Text(label, color = if (enabled) tint else style.secondaryText, style = MaterialTheme.typography.caption)
    }
  }
}
