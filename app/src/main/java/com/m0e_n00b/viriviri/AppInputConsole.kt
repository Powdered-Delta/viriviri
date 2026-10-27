package com.m0e_n00b.viriviri

import androidx.compose.runtime.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.material.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.m0e_n00b.spatialworkbench.compose.*
import com.m0e_n00b.spatialworkbench.core.InputAction

/** Existing console appearance; actions always address the controller's current editor. */
@Composable
internal fun AppInputConsole(
    controller: AppInputController,
    style: InputConsoleStyle = DefaultInputConsoleStyle,
    transparentRoot: Boolean = false,
) {
  val state by controller.state.collectAsState()
  val preview by controller.readout.collectAsState()
  val layout = InputKeyboardLayout.forSession(state.session)
  val keys = (layout.numberRows.flatten() + layout.mainRows.flatten() + layout.actionKeys).associateBy { it.id }
  fun item(key: InputKey): SearchKeyItem = SearchKeyItem(
      key.id, key.label, key.hint, key.widthWeight,
      enabled = key.id != "voice" && !(state.direct && key.id == "language") &&
          (state.kind != InputFieldKind.NUMBER || key.id.startsWith("digit:") || key.id in listOf("backspace", "enter", "hide")),
  )
  CinemaInputConsole(
      query = "",
      composition = state.session.display,
      candidates = state.session.candidates.map { SearchCandidateItem(it.id, it.text) },
      numberRows = layout.numberRows.map { row -> row.map(::item) },
      keyboardRows = layout.mainRows.map { row -> row.map(::item) },
      actionKeys = layout.actionKeys.map(::item),
      candidateExpanded = state.expanded,
      onQueryChanged = {},
      onSelectCandidate = { controller.dispatch(InputAction.SelectCandidate(it.id), state.epoch) },
      onToggleCandidates = controller::toggleCandidates,
      onKeyPress = { key ->
        if (key.id == "hide") controller.hide()
        else keys[key.id]?.let { controller.dispatch(it.action, state.epoch) }
      },
      actions = CinemaInputConsoleActions(
          onBackspace = { controller.dispatch(InputAction.Backspace) },
          onClear = { controller.dispatch(InputAction.Clear) },
          onSearch = { controller.dispatch(InputAction.Submit) },
          onVoice = {},
          onSystemIme = controller::requestSystem,
          onDismiss = controller::hide,
      ),
      showQueryField = false,
      transparentRoot = transparentRoot,
      style = style,
      inputUnavailable = state.unavailable,
      onRetryInput = controller::retry,
      readout = { preview?.let { InputTextReadout(it, style) } },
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
      pushStyle(SpanStyle(background = if (selected) style.candidate.selectedBackground else androidx.compose.ui.graphics.Color.Transparent,
          textDecoration = if (composing) TextDecoration.Underline else TextDecoration.None))
      append(if (value.text[index] == '\n') '↵' else value.text[index])
      pop()
    }
  }
  LaunchedEffect(text, layout, viewport) {
    val measured = layout ?: return@LaunchedEffect
    if (viewport <= 0) return@LaunchedEffect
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
