package com.m0e_n00b.viriviri

import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.Icon
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.m0e_n00b.spatialworkbench.compose.*
import com.m0e_n00b.spatialworkbench.compose.LocalWorkbenchTheme
import com.m0e_n00b.spatialworkbench.core.InputAction

/** Existing console appearance; actions always address the controller's current editor. */
@Composable
internal fun AppInputConsole(
    controller: AppInputController,
    style: InputConsoleStyle = InputConsoleStyle.fromPalette(LocalWorkbenchTheme.current.palette),
    captureInputAdmission: () -> (() -> Boolean) = { { true } },
) {
  val state by controller.state.collectAsState()
  val preview by controller.readout.collectAsState()
  val layout = InputKeyboardLayout.forSession(state.session, state.kind, state.actionLabelRes)
  val keys = (layout.numberRows.flatten() + layout.mainRows.flatten() + layout.actionKeys).associateBy { it.id }
  val admission = captureInputAdmission()
  val renderedEpoch = state.epoch
  fun admitted(action: (() -> Boolean) -> Unit) {
    if (admission() && controller.state.value.epoch == renderedEpoch) action(admission)
  }
  fun dispatch(action: InputAction) = admitted { controller.dispatch(action, renderedEpoch, it) }
  @Composable
  fun item(key: InputKey): SearchKeyItem = SearchKeyItem(
      key.id, key.labelRes?.let { stringResource(it) } ?: key.label, key.hint, key.widthWeight,
      enabled = !(state.direct && key.id == "language"),
  )
  CinemaInputConsole(
      query = "",
      composition = state.session.display,
      candidates = state.session.candidates.map { SearchCandidateItem(it.id, it.text) },
      numberRows = layout.numberRows.map { row -> row.map { item(it) } },
      keyboardRows = layout.mainRows.map { row -> row.map { item(it) } },
      actionKeys = layout.actionKeys.map { item(it) },
      candidateExpanded = state.expanded,
      onQueryChanged = {},
      onSelectCandidate = { dispatch(InputAction.SelectCandidate(it.id)) },
      onToggleCandidates = { admitted { controller.toggleCandidates() } },
      onKeyPress = { key ->
        if (key.id == "hide") admitted { controller.hide() }
        else keys[key.id]?.let { dispatch(it.action) }
      },
      actions = CinemaInputConsoleActions(
          onBackspace = { dispatch(InputAction.Backspace) },
          onClear = { dispatch(InputAction.Clear) },
          onSearch = { dispatch(InputAction.Submit) },
          onVoice = {},
          onSystemIme = { admitted { controller.requestSystem(renderedEpoch, it) } },
          onDismiss = { admitted { controller.hide() } },
      ),
      showQueryField = false,
      showCandidateStrip = !state.direct,
      style = style,
      inputUnavailable = state.unavailable,
      onRetryInput = { dispatch(InputAction.Refresh) },
      readout = {
        Row(Modifier.fillMaxWidth().height(32.dp), verticalAlignment = Alignment.CenterVertically) {
          Box(Modifier.weight(1f)) {
            val readout = preview
            if (readout != null) InputTextReadout(readout, style)
            else Text(state.fieldLabel, color = style.compositionText, fontSize = 12.sp, maxLines = 1)
          }
          TextButton(
              onClick = { admitted { controller.requestSystem(renderedEpoch, it) } },
              modifier = Modifier.focusProperties { canFocus = false },
              contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
          ) {
            Icon(Icons.Default.Keyboard, contentDescription = null, tint = style.compositionText,
                modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(4.dp))
            Text(stringResource(R.string.keyboard_system), color = style.compositionText, fontSize = 12.sp)
          }
        }
      },
  )
}

/** Read-only source projection. Scrolling never focuses, edits, or submits the field. */
@Composable
private fun InputTextReadout(readout: InputReadout, style: InputConsoleStyle) {
  val value = readout.value
  val caret = value.selection.end.coerceIn(0, value.text.length)
  val scroll = rememberScrollState()
  var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
  var viewport by remember { mutableStateOf(0) }
  val text = buildAnnotatedString {
    for (index in 0..value.text.length) {
      if (index == caret) {
        pushStyle(SpanStyle(color = style.selectedLanguage)); append("│"); pop()
      }
      if (index == value.text.length) break
      val selected = index >= value.selection.min && index < value.selection.max
      val composing = value.composition?.let { index >= it.min && index < it.max } == true
      pushStyle(SpanStyle(color = if (selected) style.candidate.selectedContent else style.compositionText,
          background = if (selected) style.candidate.selectedBackground else androidx.compose.ui.graphics.Color.Transparent,
          textDecoration = if (composing) TextDecoration.Underline else TextDecoration.None))
      append(if (value.text[index] == '\n') '↵' else value.text[index])
      pop()
    }
  }
  LaunchedEffect(text, layout, viewport) {
    val measured = layout ?: return@LaunchedEffect
    if (viewport <= 0 || measured.layoutInput.text != text) return@LaunchedEffect
    val cursor = measured.getCursorRect(caret)
    val destination = when {
      cursor.left < scroll.value -> cursor.left.toInt()
      cursor.right > scroll.value + viewport - 16 -> cursor.right.toInt() - viewport + 16
      else -> scroll.value
    }
    scroll.scrollTo(destination.coerceAtLeast(0))
  }
  Row(Modifier.fillMaxWidth().height(32.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    Text(readout.label, color = style.compositionText, fontSize = 12.sp, maxLines = 1, modifier = Modifier.widthIn(max = 100.dp))
    Box(Modifier.weight(1f).onSizeChanged { viewport = it.width }) {
      Text(text, color = style.compositionText, fontSize = 14.sp, maxLines = 1, softWrap = false,
          onTextLayout = { layout = it }, modifier = Modifier.horizontalScroll(scroll))
    }
  }
}
