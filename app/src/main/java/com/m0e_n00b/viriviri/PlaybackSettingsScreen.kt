package com.m0e_n00b.viriviri

import androidx.compose.material.icons.filled.Check
import androidx.compose.ui.unit.Dp
import com.m0e_n00b.spatialworkbench.core.RgbColor
import androidx.compose.foundation.background
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Settings
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.m0e_n00b.spatialworkbench.compose.LocalWorkbenchTheme
import com.m0e_n00b.spatialworkbench.compose.WorkbenchIconButton
import com.m0e_n00b.spatialworkbench.compose.WorkbenchPage
import com.m0e_n00b.spatialworkbench.compose.WorkbenchPageHeader
import com.m0e_n00b.spatialworkbench.compose.WorkbenchPanelStyle

@Composable
internal fun GuestProfileScreen(app: ViriViriAppState, onOpenHistory: (() -> Unit)?) {
  val style = LocalWorkbenchTheme.current.panel
  val account = app.accountController?.state?.collectAsState()?.value ?: return
  val restoredUid = account.account?.uid.takeUnless { account.guestMode }
  LaunchedEffect(restoredUid) {
    val route = app.state.value
    if (restoredUid != null && route.guestProfileOpen && !route.accountOpen && !route.settingsOpen) {
      app.openOwnProfile()
    }
  }
  HostBackHandler(onBack = app::closeUserProfile)
  WorkbenchPage {
    WorkbenchPageHeader(stringResource(R.string.guest_profile_title), leading = {
      PanelIconButton(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.nav_back), style, onClick = app::closeUserProfile)
    }) {
      onOpenHistory?.let { PanelIconButton(Icons.Default.History, stringResource(R.string.history_title), style, onClick = it) }
      GuestModeProfileButton(app, account, style)
      PanelIconButton(Icons.Default.Settings, stringResource(R.string.nav_settings), style, onClick = app::openPlaybackSettings)
    }
    if (account.guestMode) {
      Text(stringResource(R.string.guest_profile_mode), color = style.text)
      Text(stringResource(R.string.guest_profile_description), color = style.secondaryText)
      if (account.interactionUid == null && !account.restoring) TextButton(onClick = app::openAccountWorkspace) {
        Text(stringResource(if (account.hasSession) R.string.account_saved_session else R.string.guest_profile_sign_in))
      }
    } else if (restoredUid != null) {
      Text(account.account?.name.orEmpty(), color = style.text)
    } else {
      Text(stringResource(if (account.restoring) R.string.guest_profile_restoring else R.string.guest_profile_signed_out),
          color = style.text)
      if (!account.restoring) TextButton(onClick = app::openAccountWorkspace) {
        Text(stringResource(R.string.guest_profile_sign_in))
      }
    }
  }
}

@Composable
internal fun GuestModeProfileButton(app: ViriViriAppState, account: AccountUiState, style: WorkbenchPanelStyle) {
  WorkbenchIconButton(
      icon = ImageVector.vectorResource(R.drawable.ic_guest_mode),
      label = stringResource(if (account.guestMode) R.string.guest_profile_disable else R.string.guest_profile_enable),
      onClick = { app.toggleGuestModeFromOwnProfile(account.guestMode) },
      style = style,
      selected = account.guestMode,
      enabled = !account.busy,
      focusable = false,
  )
}

enum class SettingsPage(@androidx.annotation.StringRes val titleRes: Int) {
  ROOT(R.string.nav_settings),
  APPEARANCE(R.string.settings_appearance),
  LANGUAGE(R.string.settings_language),
  PLAYBACK(R.string.settings_playback),
  ABOUT(R.string.settings_about),
}

@Composable
internal fun PlaybackSettingsScreen(app: ViriViriAppState, state: ViriViriUiState) {
  val page = state.settingsPage ?: return
  val tokens = LocalWorkbenchTheme.current
  val style = tokens.panel
  val languageSettings = ViriViriApplication.languageSettings
  val language by languageSettings.language.collectAsState()
  HostBackHandler(enabled = !state.inputUi.visible, onBack = app::closePlaybackSettings)
  WorkbenchPage {
    WorkbenchPageHeader(stringResource(page.titleRes), leading = {
      PanelIconButton(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.nav_back), style, onClick = app::closePlaybackSettings)
    })
    key(page) {
      Column(
          Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
          verticalArrangement = Arrangement.spacedBy(tokens.pageSpacing),
      ) {
        when (page) {
          SettingsPage.ROOT -> {
            SettingsEntry(Icons.Default.Palette, stringResource(R.string.settings_appearance), stringResource(R.string.settings_appearance_summary)) {
              app.openSettingsPage(SettingsPage.APPEARANCE)
            }
            SettingsEntry(Icons.Default.Language, stringResource(R.string.settings_language), stringResource(language.labelRes)) {
              app.openSettingsPage(SettingsPage.LANGUAGE)
            }
            SettingsEntry(Icons.Default.PlayCircle, stringResource(R.string.settings_playback), stringResource(R.string.settings_playback_summary)) {
              app.openSettingsPage(SettingsPage.PLAYBACK)
            }
            if (app.supports(PlatformFeature.LEGACY_ACCOUNT)) {
              SettingsEntry(Icons.Default.AccountCircle, stringResource(R.string.settings_account), stringResource(R.string.settings_account_summary), app::openAccountWorkspace)
            }
            SettingsEntry(Icons.Default.Info, stringResource(R.string.settings_about), stringResource(R.string.settings_about_summary)) {
              app.openSettingsPage(SettingsPage.ABOUT)
            }
            SettingsEntry(Icons.AutoMirrored.Filled.ExitToApp, stringResource(R.string.settings_exit), stringResource(R.string.settings_exit_summary),
                onClick = { ViriViriApplication.playbackLifecycle.exitFromSettings() })
          }
          SettingsPage.APPEARANCE -> AppearanceSettings(app)
          SettingsPage.LANGUAGE -> LanguageSettings(language, languageSettings::select)
          SettingsPage.PLAYBACK -> PlaybackDefaultsSettings(app, state.playbackPreferences)
          SettingsPage.ABOUT -> AboutSettings()
        }
      }
    }
  }
}

@OptIn(ExperimentalMaterialApi::class)
@Composable
private fun SettingsEntry(icon: ImageVector, title: String, detail: String, onClick: () -> Unit) {
  val tokens = LocalWorkbenchTheme.current
  val style = tokens.panel
  Surface(onClick = onClick, modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium,
      color = style.surface, contentColor = style.text) {
    Row(Modifier.padding(tokens.fieldInset), horizontalArrangement = Arrangement.spacedBy(tokens.fieldInset),
        verticalAlignment = Alignment.CenterVertically) {
      Icon(icon, contentDescription = null, tint = tokens.highlight)
      Column(Modifier.weight(1f)) {
        Text(title, style = MaterialTheme.typography.subtitle1)
        Text(detail, color = style.secondaryText, style = MaterialTheme.typography.caption)
      }
      Icon(Icons.Default.ChevronRight, contentDescription = null, tint = style.secondaryText)
    }
  }
}

@Composable
private fun LanguageSettings(current: AppLanguage, onSelect: (AppLanguage) -> Unit) {
  val tokens = LocalWorkbenchTheme.current
  val style = tokens.panel
  Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(tokens.pageSpacing)) {
    AppLanguage.entries.forEach { language ->
      val selected = current == language
      Surface(
          shape = MaterialTheme.shapes.medium,
          color = if (selected) style.surfaceStrong else style.surface,
          contentColor = style.text,
      ) {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                .selectable(selected, role = Role.RadioButton) { onSelect(language) }
                .padding(horizontal = tokens.fieldInset),
            horizontalArrangement = Arrangement.spacedBy(tokens.pageSpacing),
            verticalAlignment = Alignment.CenterVertically,
        ) {
          RadioButton(
              selected = selected, onClick = null,
              colors = RadioButtonDefaults.colors(selectedColor = tokens.highlight, unselectedColor = style.secondaryText),
          )
          Text(stringResource(language.labelRes), style = MaterialTheme.typography.subtitle1)
        }
      }
    }
  }
}

@Composable
private fun AppearanceSettings(app: ViriViriAppState) {
  val tokens = LocalWorkbenchTheme.current
  val style = tokens.panel
  val appearance = ViriViriApplication.appearance
  val library by appearance.library.collectAsState()
  val clockVisible by appearance.clockVisible.collectAsState()
  val active = library.selected(library.dark)
  var draft by remember { mutableStateOf<AppearanceScheme?>(null) }

  val editing = draft
  if (editing != null) {
    AppearanceSchemeEditor(app, editing, library, onClose = { draft = null })
    return
  }

  PlaybackSettingChoices(stringResource(R.string.settings_theme_mode), listOf(false, true), library.dark, { if (it) stringResource(R.string.settings_dark) else stringResource(R.string.settings_light) }) {
    if (it != library.dark) appearance.setDark(it)
  }
  Row(horizontalArrangement = Arrangement.spacedBy(tokens.pageSpacing)) {
    Button(onClick = { draft = active.copy(id = "", name = "", nameRes = null) }) { Text(stringResource(R.string.settings_new_theme)) }
    if (active.id.startsWith("custom-")) {
      TextButton(onClick = { draft = active }) { Text(stringResource(R.string.settings_edit_current_theme), color = tokens.highlight) }
    }
  }
  PlaybackSettingToggle(stringResource(R.string.settings_immersive_clock), stringResource(R.string.settings_local_time), clockVisible, appearance::setClockVisible)
  Text(stringResource(R.string.settings_color_presets), color = style.text)
  appearancePresets.filter { it.dark == library.dark }.forEach { scheme ->
    AppearanceSchemeRow(scheme, selected = active.id == scheme.id) { appearance.select(scheme) }
  }
  val custom = library.custom.filter { it.dark == library.dark }
  if (custom.isNotEmpty()) {
    Text(stringResource(R.string.settings_custom_themes), color = style.text)
    custom.forEach { scheme ->
      AppearanceSchemeRow(scheme, selected = active.id == scheme.id) { appearance.select(scheme) }
    }
  }
}

@OptIn(ExperimentalMaterialApi::class)
@Composable
private fun AppearanceSchemeRow(scheme: AppearanceScheme, selected: Boolean, onClick: () -> Unit) {
  val tokens = LocalWorkbenchTheme.current
  val style = tokens.panel
  Surface(onClick = onClick, modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium,
      color = if (selected) style.surfaceStrong else style.surface, contentColor = style.text) {
    Row(Modifier.padding(horizontal = tokens.fieldInset, vertical = tokens.cardInset),
        horizontalArrangement = Arrangement.spacedBy(tokens.pageSpacing), verticalAlignment = Alignment.CenterVertically) {
      AppearanceSwatch(scheme.colors.background.toComposeColor(), style.border, 26.dp)
      AppearanceSwatch(scheme.colors.main.toComposeColor(), style.border, 26.dp)
      Text(scheme.displayName(), Modifier.weight(1f), color = style.text)
      if (selected) Icon(Icons.Default.Check, contentDescription = stringResource(R.string.settings_current_scheme), tint = tokens.highlight)
    }
  }
}

@Composable
private fun AppearanceScheme.displayName(): String =
    if (nameRes == null) name else stringResource(nameRes)

@Composable
private fun AppearanceSchemeEditor(
    app: ViriViriAppState,
    draft: AppearanceScheme,
    library: AppearanceThemeLibrary,
    onClose: () -> Unit,
) {
  val tokens = LocalWorkbenchTheme.current
  val style = tokens.panel
  var name by remember(draft) { mutableStateOf(TextFieldValue(draft.name)) }
  var dark by remember(draft) { mutableStateOf(draft.dark) }
  var background by remember(draft) { mutableStateOf(TextFieldValue(draft.colors.background.toHex())) }
  var main by remember(draft) { mutableStateOf(TextFieldValue(draft.colors.main.toHex())) }
  val nextBackground = parseAppearanceColor(background.text)
  val nextMain = parseAppearanceColor(main.text)
  val colors = if (nextBackground != null && nextMain != null) AppearanceColors(nextBackground, nextMain) else null
  val normalizedName = name.text.trim()
  val duplicate = library.schemes(dark).any { it.id != draft.id && it.displayName().equals(normalizedName, ignoreCase = true) }
  val canSave = normalizedName.isNotEmpty() && !duplicate && colors != null
  fun close() {
    app.inputController.hide()
    onClose()
  }
  fun save() {
    if (!canSave) return
    ViriViriApplication.appearance.save(draft.id.ifEmpty { null }, normalizedName, dark, colors)
    close()
  }
  Text(if (draft.id.isEmpty()) stringResource(R.string.settings_new_theme) else stringResource(R.string.settings_edit_theme), style = MaterialTheme.typography.subtitle1, color = style.text)
  Text(stringResource(R.string.settings_theme_name), color = style.text)
  AppInputField("appearance-name", name, { if (it.text.length <= 36) name = it }, app.inputController,
      modifier = Modifier.fillMaxWidth().border(1.dp, style.border, MaterialTheme.shapes.small).padding(tokens.fieldInset),
      textStyle = TextStyle(color = style.text), cursorColor = style.text)
  if (duplicate) Text(stringResource(R.string.settings_duplicate_theme), color = tokens.danger)
  PlaybackSettingChoices(stringResource(R.string.settings_theme_applies_to), listOf(false, true), dark, { if (it) stringResource(R.string.settings_dark) else stringResource(R.string.settings_light) }) { dark = it }
  Text(stringResource(R.string.settings_hex_hint), color = style.secondaryText)
  AppearanceColorField(app, "appearance-background", stringResource(R.string.settings_background),
      (nextBackground ?: draft.colors.background).toComposeColor(), background, { background = it }, ::save)
  AppearanceColorField(app, "appearance-main", stringResource(R.string.settings_accent),
      (nextMain ?: draft.colors.main).toComposeColor(), main, { main = it }, ::save)
  Row(horizontalArrangement = Arrangement.spacedBy(tokens.pageSpacing)) {
    Button(onClick = ::save, enabled = canSave) { Text(stringResource(R.string.settings_save_apply)) }
    TextButton(onClick = ::close) { Text(stringResource(R.string.common_cancel), color = tokens.highlight) }
  }
}

private fun RgbColor.toComposeColor() = Color(red, green, blue)

@Composable
private fun AppearanceSwatch(color: Color, border: Color, size: Dp) {
  val shape = MaterialTheme.shapes.small
  Box(Modifier.size(size).background(color, shape).border(1.dp, border, shape))
}

@Composable
private fun AppearanceColorField(
    app: ViriViriAppState,
    id: String,
    label: String,
    swatch: Color,
    value: TextFieldValue,
    onChange: (TextFieldValue) -> Unit,
    onApply: () -> Unit,
) {
  val tokens = LocalWorkbenchTheme.current
  val style = tokens.panel
  Text(label, color = style.text)
  Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(tokens.pageSpacing),
      verticalAlignment = Alignment.CenterVertically) {
    AppearanceSwatch(swatch, style.border, 36.dp)
    AppInputField(id, value, onChange, app.inputController,
        modifier = Modifier.weight(1f).border(1.dp, style.border, MaterialTheme.shapes.small).padding(tokens.fieldInset),
        textStyle = TextStyle(color = style.text), cursorColor = style.text, onEditorAction = onApply)
  }
}

@Composable
private fun PlaybackDefaultsSettings(app: ViriViriAppState, settings: PlaybackPreferences) {
  val update = app::updatePlaybackPreferences
  PlaybackSettingToggle(stringResource(R.string.settings_hardware_decoding), stringResource(R.string.settings_hardware_summary), settings.preferHardware) {
    update { old -> old.copy(preferHardware = it) }
  }
  if (app.platformDescriptor.id == "bilibili") {
    PlaybackSettingToggle(stringResource(R.string.settings_guest_1080p), stringResource(R.string.settings_guest_1080p_summary), settings.tryGuest1080p) {
      update { old -> old.copy(tryGuest1080p = it) }
    }
  }
  PlaybackSettingChoices(stringResource(R.string.settings_quality), PlaybackQuality.entries, settings.quality, { it.label }) {
    update { old -> old.copy(quality = it) }
  }
  PlaybackSettingChoices(stringResource(R.string.settings_speed), settings.speeds, settings.speed, { PlaybackSpeedControl.label(it) }) {
    update { old -> old.copy(speed = it) }
  }
  PlaybackSpeedEditor(app, settings)
  PlaybackSettingChoices(stringResource(R.string.settings_ratio), PlaybackDisplayRatio.entries, settings.ratio, { it.label ?: stringResource(R.string.playback_ratio_auto) }) {
    update { old -> old.copy(ratio = it) }
  }
  PlaybackSettingChoices(stringResource(R.string.settings_seek_step), PlaybackPreferences.SEEK_STEPS, settings.seekSeconds, { stringResource(R.string.common_seconds, it) }) {
    update { old -> old.copy(seekSeconds = it) }
  }
  PlaybackSettingToggle(stringResource(R.string.settings_autoplay), stringResource(R.string.settings_autoplay_summary), settings.autoplay) {
    update { old -> old.copy(autoplay = it) }
  }
  PlaybackSettingToggle(stringResource(R.string.settings_resume), stringResource(R.string.settings_resume_summary), settings.resume) {
    update { old -> old.copy(resume = it) }
  }
}

@Composable
private fun AboutSettings() {
  val tokens = LocalWorkbenchTheme.current
  val style = tokens.panel
  val context = LocalContext.current
  Text("${stringResource(R.string.nav_brand)} ${BuildConfig.VERSION_NAME} · ${BuildConfig.GIT_SHA}", color = style.text)
  Text(stringResource(R.string.settings_credits), color = style.secondaryText)
  TextButton(onClick = {
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/Powdered-Delta/viriviri"))
    try { context.startActivity(intent) } catch (_: ActivityNotFoundException) { }
  }) { Text(stringResource(R.string.settings_github), color = tokens.highlight) }
}

@Composable
private fun PlaybackSettingToggle(title: String, detail: String, checked: Boolean, onChange: (Boolean) -> Unit) {
  val style = LocalWorkbenchTheme.current.panel
  Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.weight(1f)) {
      Text(title, color = style.text)
      Text(detail, color = style.secondaryText, style = MaterialTheme.typography.caption)
    }
    Switch(checked = checked, onCheckedChange = onChange,
        modifier = Modifier.padding(start = 8.dp), colors = SwitchDefaults.colors(checkedThumbColor = style.accent))
  }
}

@Composable
private fun <T> PlaybackSettingChoices(title: String, values: List<T>, current: T, label: @Composable (T) -> String, onSelect: (T) -> Unit) {
  val tokens = LocalWorkbenchTheme.current
  Text(title, color = tokens.panel.text)
  Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
      horizontalArrangement = Arrangement.spacedBy(tokens.cardDetailSpacing)) {
    values.forEach { value -> FilterButton(label(value), value == current, true, tokens.panel) { onSelect(value) } }
  }
}

@Composable
private fun PlaybackSpeedEditor(app: ViriViriAppState, settings: PlaybackPreferences) {
  val tokens = LocalWorkbenchTheme.current
  val style = tokens.panel
  var selected by remember { mutableStateOf<Float?>(null) }
  var editing by remember { mutableStateOf(false) }
  var value by remember { mutableStateOf(TextFieldValue()) }
  val input = remember { InputFieldHandle() }
  val update = app::updatePlaybackPreferences
  val speed = value.text.toFloatOrNull()?.let(PlaybackSpeedControl::parse)
  val canSave = speed != null && (speed == selected || speed !in settings.speeds)
  fun save() {
    val next = speed ?: return
    if (!canSave) return
    val old = selected
    update { it.copy(speeds = it.speeds.filterNot { rate -> rate == old } + next,
        speed = if (it.speed == old) next else it.speed) }
    input.dismiss()
    editing = false
  }
  Text(stringResource(R.string.settings_speed_list), color = style.text)
  Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
    settings.speeds.forEach { rate ->
      if (rate == 1f) Text(stringResource(R.string.settings_speed_fixed), color = style.secondaryText, modifier = Modifier.padding(horizontal = 8.dp))
      else TextButton(onClick = {
        selected = rate
        value = TextFieldValue(PlaybackSpeedControl.label(rate).removeSuffix("x"))
        editing = true
      }) { Text(PlaybackSpeedControl.label(rate)) }
    }
  }
  Row {
    TextButton(onClick = { selected = null; value = TextFieldValue(); editing = true }) { Text(stringResource(R.string.settings_add_speed)) }
    TextButton(onClick = {
      update { it.copy(speeds = PlaybackSpeedControl.supportedSpeeds) }
      input.dismiss()
      editing = false
    }) { Text(stringResource(R.string.settings_reset_presets)) }
  }
  if (editing) {
    Text(stringResource(R.string.settings_speed_hint), color = style.secondaryText)
    AppInputField("playback-speed", value, { next ->
      if (next.text.matches(Regex("[0-9]?(?:[.][0-9]{0,2})?"))) value = next
    }, app.inputController, modifier = Modifier.fillMaxWidth().border(1.dp, style.border, MaterialTheme.shapes.small)
        .padding(tokens.fieldInset),
        handle = input, textStyle = TextStyle(color = style.text), cursorColor = style.text, onEditorAction = ::save)
    Row {
      TextButton(onClick = ::save, enabled = canSave) { Text(stringResource(R.string.common_save)) }
      if (selected != null) TextButton(onClick = {
        val removed = selected
        update { it.copy(speeds = it.speeds.filterNot { rate -> rate == removed }) }
        input.dismiss()
        editing = false
      }) { Text(stringResource(R.string.common_delete)) }
      TextButton(onClick = { input.dismiss(); editing = false }) { Text(stringResource(R.string.common_cancel)) }
    }
  }
}
