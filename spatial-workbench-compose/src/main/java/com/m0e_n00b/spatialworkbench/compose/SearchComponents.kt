package com.m0e_n00b.spatialworkbench.compose

import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Button
import androidx.compose.material.ButtonDefaults
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.material.OutlinedTextField
import androidx.compose.material.Surface
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.material.TextFieldDefaults
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Mic
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp

val DefaultInputConsoleStyle: InputConsoleStyle =
    InputConsoleStyle.fromPalette(com.m0e_n00b.spatialworkbench.core.CinemaPalette.DARK)

data class SearchCandidateItem(val id: String, val label: String)

data class SearchKeyItem(
    val id: String,
    val label: String,
    val hint: String = "",
    val widthWeight: Float = 1f,
    val enabled: Boolean = true,
)

@Composable
fun SearchQueryField(
    value: String,
    onValueChange: (String) -> Unit,
    onRequestSystemKeyboard: () -> Unit = {},
    label: String? = null,
    modifier: Modifier = Modifier,
    style: InputConsoleStyle = DefaultInputConsoleStyle,
    onRequestVoice: () -> Unit = {},
    focusRequester: FocusRequester? = null,
) {
  val resolvedFocusRequester = focusRequester ?: remember { FocusRequester() }
  val focusManager = LocalFocusManager.current
  OutlinedTextField(
      value = value,
      onValueChange = onValueChange,
      modifier = modifier.focusRequester(resolvedFocusRequester),
      label = { Text(label ?: stringResource(R.string.search_label)) },
      colors =
          TextFieldDefaults.outlinedTextFieldColors(
              textColor = style.compositionText,
              cursorColor = style.selectedLanguage,
              focusedBorderColor = style.selectedLanguage,
              unfocusedBorderColor = style.popupBorder,
              focusedLabelColor = style.selectedLanguage,
              unfocusedLabelColor = style.secondaryText,
              trailingIconColor = style.secondaryText,
          ),
      singleLine = true,
      keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = ImeAction.Done),
      keyboardActions =
          androidx.compose.foundation.text.KeyboardActions(onDone = { focusManager.clearFocus() }),
      trailingIcon = {
        Row {
          WorkbenchIconButton(Icons.Default.Mic, stringResource(R.string.search_voice), onRequestVoice, tint = style.secondaryText)
          SystemImeActionButton(
              onClick = {
                resolvedFocusRequester.requestFocus()
                onRequestSystemKeyboard()
              },
              tint = style.secondaryText,
          )
        }
      },
  )
}

@Composable
fun SearchCandidateStrip(
    candidates: List<SearchCandidateItem>,
    onSelect: (SearchCandidateItem) -> Unit,
    modifier: Modifier = Modifier,
    style: InputConsoleStyle = DefaultInputConsoleStyle,
    candidateExpanded: Boolean = false,
    onToggleExpanded: () -> Unit = {},
    onVisibleCountChanged: (Int) -> Unit = {},
) {
  // Gboard-style collapsed band: candidates are laid out at their NATURAL width and as
  // many as fit are shown; the rest are hidden (no horizontal scroll / no fixed count).
  // A chevron appears only when some candidates overflow; the expanded panel renders the
  // hidden remainder. Shares the letter-column surface.
  var measuredCount by remember { mutableStateOf(-1) }
  LaunchedEffect(measuredCount) {
    if (measuredCount >= 0) onVisibleCountChanged(measuredCount)
  }

  Surface(
      color = style.compositionBackground,
      shape = RoundedCornerShape(style.candidateRadius),
      modifier = modifier.fillMaxWidth().height(style.skin.candidateStripHeight),
  ) {
    val gap = 4.dp
    Layout(
        modifier = Modifier.fillMaxSize().padding(4.dp),
        content = {
          candidates.forEachIndexed { index, candidate ->
            CandidateChip(
                label = candidate.label,
                style = style,
                onClick = { onSelect(candidate) },
                selected = index == 0,
                modifier = Modifier.fillMaxHeight(),
            )
          }
          // Expand toggle is always composed (last child) but only placed when items
          // overflow. It is a key-sized, filled button with an arrow icon so it is easy
          // to read and tap (the old tiny glyph was hard to hit in VR).
          Surface(
              color = style.candidate.background,
              contentColor = style.candidate.content,
              shape = RoundedCornerShape(style.candidateRadius),
              modifier =
                  Modifier.width(EXPAND_BUTTON_WIDTH)
                      .fillMaxHeight()
                      .focusProperties { canFocus = false }.clickable { onToggleExpanded() },
          ) {
            Box(contentAlignment = Alignment.Center) {
              Icon(
                  imageVector =
                      if (candidateExpanded) Icons.Default.KeyboardArrowUp
                      else Icons.Default.KeyboardArrowDown,
                  contentDescription = stringResource(if (candidateExpanded) R.string.search_candidates_collapse else R.string.search_candidates_expand),
                  tint = style.candidate.content,
                  modifier = Modifier.size(26.dp),
              )
            }
          }
        },
    ) { measurables, constraints ->
      val gapPx = gap.roundToPx()
      val chevronMeasurable = measurables.last()
      val chipMeasurables = measurables.dropLast(1)
      val height = if (constraints.maxHeight != Constraints.Infinity) constraints.maxHeight else 40.dp.roundToPx()
      val loose = Constraints(minWidth = 0, maxWidth = Constraints.Infinity, minHeight = 0, maxHeight = height)
      val chevron = chevronMeasurable.measure(loose)
      val chips = chipMeasurables.map { it.measure(loose) }

      val totalWidth = constraints.maxWidth
      fun fit(reservedEnd: Int): Int {
        var used = 0
        var count = 0
        for (chip in chips) {
          val needed = chip.width + if (count > 0) gapPx else 0
          if (used + needed + reservedEnd > totalWidth) break
          used += needed
          count++
        }
        return count
      }
      // First see whether everything fits without a chevron; otherwise reserve its space.
      var visible = fit(reservedEnd = 0)
      val hasHidden = visible < chips.size
      if (hasHidden) visible = fit(reservedEnd = EXPAND_BUTTON_WIDTH.roundToPx() + gapPx)
      measuredCount = visible

      layout(totalWidth, height) {
        var x = 0
        chips.take(visible).forEachIndexed { index, chip ->
          chip.place(if (index == 0) 0 else x, 0)
          x += chip.width + gapPx
        }
        if (hasHidden) {
          chevron.place(totalWidth - chevron.width, (height - chevron.height) / 2)
        }
      }
    }
  }
}

/** Width of the strip's expand/collapse toggle button (a key-sized, easy-to-tap target). */
private val EXPAND_BUTTON_WIDTH = 44.dp

@Composable
private fun CandidateChip(
    label: String,
    style: InputConsoleStyle,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
) {
  val contentColor = if (selected) style.candidate.selectedContent else style.candidate.content
  Surface(
      color = if (selected) style.candidate.selectedBackground else style.candidate.background,
      contentColor = contentColor,
      shape = RoundedCornerShape(style.candidateRadius),
      modifier = modifier.focusProperties { canFocus = false }.clickable(onClick = onClick),
  ) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.padding(horizontal = 12.dp).fillMaxHeight(),
    ) {
      Text(label, color = contentColor, maxLines = 1, softWrap = false)
    }
  }
}

@Composable
fun SearchInputMethodBoard(
    rows: List<List<SearchKeyItem>>,
    onKeyPress: (SearchKeyItem) -> Unit,
    numberRows: List<List<SearchKeyItem>> = emptyList(),
    actionKeys: List<SearchKeyItem> = emptyList(),
    modifier: Modifier = Modifier,
    style: InputConsoleStyle = DefaultInputConsoleStyle,
    // Optional overlay (expanded candidates) rendered on top of the LETTER column only.
    mainOverlay: @Composable () -> Unit = {},
) {
  if (numberRows.isEmpty() && actionKeys.isEmpty()) {
    KeyboardRows(rows = rows, onKeyPress = onKeyPress, style = style, modifier = modifier)
    return
  }

  Row(
      modifier = modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(style.skin.sectionSpacing),
  ) {
    // Number and action columns keep their natural key height (4 rows / 4 keys) so they
    // line up exactly with the letter rows and are never stretched taller than the keys.
    if (numberRows.isNotEmpty()) InputConsoleZone(
        background = style.numberKey.background,
        border = style.popupBorder,
        radius = style.zoneRadius,
        modifier = Modifier.weight(style.skin.numberColumnWeight),
    ) {
      KeyboardRows(
          rows = numberRows,
          onKeyPress = onKeyPress,
          style = style,
          keyStyle = style.numberKey,
      )
    }
    InputConsoleZone(
        background = style.compositionBackground,
        border = style.popupBorder,
        radius = style.zoneRadius,
        modifier = Modifier.weight(style.skin.mainColumnWeight + if (numberRows.isEmpty()) style.skin.numberColumnWeight else 0f),
    ) {
      Box {
        KeyboardRows(
            rows = rows,
            onKeyPress = onKeyPress,
            style = style,
            keyStyle = style.alphabetKey,
        )
        Box(Modifier.matchParentSize()) { mainOverlay() }
      }
    }
    InputConsoleZone(
        background = style.actionKey.background,
        border = style.popupBorder,
        radius = style.zoneRadius,
        modifier = Modifier.weight(style.skin.actionColumnWeight),
    ) {
      Column(verticalArrangement = Arrangement.spacedBy(style.skin.keyRowSpacing)) {
        actionKeys.forEach { key ->
          InputConsoleKeyButton(
              key = key,
              onClick = { onKeyPress(key) },
              style = if (key.id == "enter") style.actionKey.copy(background = style.candidate.selectedBackground, content = style.candidate.selectedContent) else style.actionKey,
              modifier = Modifier.fillMaxWidth(),
          )
        }
      }
    }
  }
}

@Composable
private fun InputConsoleZone(
    background: Color,
    border: Color,
    radius: Dp,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
  Surface(
      color = background,
      shape = RoundedCornerShape(radius),
      modifier = modifier.border(1.dp, border, RoundedCornerShape(radius)),
  ) {
    Box(modifier = Modifier.padding(4.dp)) { content() }
  }
}

@Composable
private fun KeyboardRows(
    rows: List<List<SearchKeyItem>>,
    onKeyPress: (SearchKeyItem) -> Unit,
    style: InputConsoleStyle,
    keyStyle: InputConsoleKeyStyle = style.alphabetKey,
    modifier: Modifier = Modifier,
) {
  Column(
      modifier = modifier,
      verticalArrangement = Arrangement.spacedBy(style.skin.keyRowSpacing),
  ) {
    rows.forEach { row ->
      Row(
          modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
          horizontalArrangement = Arrangement.spacedBy(style.skin.keyRowSpacing),
      ) {
        row.forEach { key ->
          InputConsoleKeyButton(
              key = key,
              onClick = { onKeyPress(key) },
              style = keyStyle,
              modifier = Modifier.weight(key.widthWeight),
          )
        }
      }
    }
  }
}

@Composable
private fun InputConsoleKeyButton(
    key: SearchKeyItem,
    onClick: () -> Unit,
    style: InputConsoleKeyStyle,
    modifier: Modifier = Modifier,
) {
  val interaction = remember { MutableInteractionSource() }
  val hovered by interaction.collectIsHoveredAsState()
  val pressed by interaction.collectIsPressedAsState()
  Button(
      onClick = onClick,
      enabled = key.enabled,
      interactionSource = interaction,
      shape = RoundedCornerShape(style.cornerRadius),
      border = if (hovered && key.enabled) BorderStroke(1.dp, style.content) else null,
      modifier = modifier.focusProperties { canFocus = false }.height(style.height),
      contentPadding = PaddingValues(horizontal = 3.dp, vertical = 2.dp),
      colors =
          ButtonDefaults.buttonColors(
              backgroundColor = if (pressed) style.background.copy(alpha = style.pressedOpacity) else style.background,
              contentColor = style.content,
              disabledBackgroundColor = style.disabledBackground,
              disabledContentColor = style.disabledContent,
          ),
  ) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
      Text(key.label, maxLines = 1, softWrap = false)
      if (key.hint.isNotEmpty()) Text(key.hint, maxLines = 1)
    }
  }
}

@Composable
fun SystemImeActionButton(
    onClick: () -> Unit,
    tint: Color,
    contentDescription: String? = null,
) {
  val resolvedContentDescription = contentDescription ?: stringResource(R.string.search_system_ime)

  WorkbenchIconButton(Icons.Default.Keyboard, resolvedContentDescription, onClick, tint = tint)
}
@Composable
fun SearchActions(
    onBackspace: () -> Unit,
    onClear: () -> Unit,
    onSearch: () -> Unit,
    modifier: Modifier = Modifier,
    style: InputConsoleStyle = DefaultInputConsoleStyle,
    onVoice: () -> Unit = {},
    onSystemIme: () -> Unit = {},
    onDismiss: () -> Unit = {},
    focusRequester: FocusRequester? = null,
) {
  Row(
      modifier = modifier,
      horizontalArrangement = Arrangement.spacedBy(6.dp),
      verticalAlignment = Alignment.CenterVertically,
  ) {
    WorkbenchIconButton(Icons.AutoMirrored.Filled.Backspace, stringResource(R.string.search_delete), onBackspace, tint = style.secondaryText, focusable = false)
    WorkbenchIconButton(Icons.Default.Mic, stringResource(R.string.search_voice), onVoice, tint = style.secondaryText, focusable = false)
    SystemImeActionButton(
        onClick = {
          focusRequester?.requestFocus()
          onSystemIme()
        },
        tint = style.secondaryText,
    )
    IconButton(onClick = onDismiss) { Text(stringResource(R.string.search_collapse), color = style.secondaryText) }
    Button(
        onClick = onClear,
        modifier = Modifier.weight(1f),
        colors =
            ButtonDefaults.buttonColors(
                backgroundColor = style.actionKey.background,
                contentColor = style.actionKey.content,
            ),
    ) {
      Text(stringResource(R.string.search_clear_input))
    }
    Button(
        onClick = onSearch,
        modifier = Modifier.weight(1f),
        colors =
            ButtonDefaults.buttonColors(
                backgroundColor = style.alphabetKey.background,
                contentColor = style.alphabetKey.content,
            ),
    ) {
      Text(stringResource(R.string.search_submit))
    }
  }
}

@Composable
fun CinemaInputConsole(
    query: String,
    composition: String,
    candidates: List<SearchCandidateItem>,
    keyboardRows: List<List<SearchKeyItem>>,
    candidateExpanded: Boolean,
    onQueryChanged: (String) -> Unit,
    onSelectCandidate: (SearchCandidateItem) -> Unit,
    onToggleCandidates: () -> Unit,
    onKeyPress: (SearchKeyItem) -> Unit,
    actions: CinemaInputConsoleActions,
    showQueryField: Boolean = true,
    transparentRoot: Boolean = false,
    numberRows: List<List<SearchKeyItem>> = emptyList(),
    actionKeys: List<SearchKeyItem> = emptyList(),
    modifier: Modifier = Modifier,
    style: InputConsoleStyle = DefaultInputConsoleStyle,
    inputUnavailable: Boolean = false,
    onRetryInput: () -> Unit = {},
    readout: (@Composable () -> Unit)? = null,
    showCandidateStrip: Boolean = true,
) {
  val focusRequester = remember { FocusRequester() }
  // Number of candidates that fit in the collapsed strip; the remainder show expanded.
  var visibleCandidateCount by remember { mutableStateOf(candidates.size) }
  val hiddenCandidates = candidates.drop(visibleCandidateCount.coerceAtLeast(0))
  val softwareKeyboardController = LocalSoftwareKeyboardController.current
  val requestSystemIme = {
    if (showQueryField) {
      focusRequester.requestFocus()
      softwareKeyboardController?.show()
    }
    actions.onSystemIme()
  }
  val shellModifier = modifier.clip(RoundedCornerShape(style.shellRadius))
  SpatialPanelShell(
      modifier = if (showQueryField) shellModifier else shellModifier.focusProperties { canFocus = false },
      style =
          style.shell.copy(
              background = if (transparentRoot) Color.Transparent else style.shell.background,
              sectionSpacing = style.skin.sectionSpacing,
          ),
      header = {
        if (showQueryField) {
          SearchQueryField(
              value = query,
              onValueChange = onQueryChanged,
              onRequestSystemKeyboard = requestSystemIme,
              onRequestVoice = actions.onVoice,
              focusRequester = focusRequester,
              style = style,
              modifier = Modifier.fillMaxWidth(),
          )
        } else readout?.invoke()
      },
      mainArea = {
        // Composition and candidate bands are width-aligned to the middle LETTER column
        // (weighted spacers stand in for the number and action columns); the number and
        // action columns only render inside the board row below, at natural key height.
        Column(verticalArrangement = Arrangement.spacedBy(style.skin.sectionSpacing)) {
          if (showQueryField || readout == null || inputUnavailable) Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(style.skin.sectionSpacing),
          ) {
            if (numberRows.isNotEmpty()) Spacer(Modifier.weight(style.skin.numberColumnWeight))
            Surface(
                color = style.compositionBackground,
                shape = RoundedCornerShape(style.popupRadius),
                modifier =
                    Modifier.weight(style.skin.mainColumnWeight)
                        .height(style.skin.compositionHeight),
            ) {
              Box(modifier = Modifier.padding(horizontal = 8.dp), contentAlignment = Alignment.CenterStart) {
                if (inputUnavailable) {
                  Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.input_unavailable), color = style.compositionText)
                    Text(stringResource(R.string.input_retry), color = style.compositionText, modifier = Modifier.clickable(onClick = onRetryInput))
                    Text(stringResource(R.string.search_system_ime), color = style.compositionText, modifier = Modifier.clickable(onClick = actions.onSystemIme))
                  }
                } else Text(text = composition.ifBlank { " " }, color = style.compositionText)
              }
            }
            if (actionKeys.isNotEmpty()) Spacer(Modifier.weight(style.skin.actionColumnWeight))
          }

          if (showCandidateStrip) Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(style.skin.sectionSpacing),
          ) {
            if (numberRows.isNotEmpty()) Spacer(Modifier.weight(style.skin.numberColumnWeight))
            SearchCandidateStrip(
                candidates = candidates,
                onSelect = onSelectCandidate,
                style = style,
                candidateExpanded = candidateExpanded,
                onToggleExpanded = onToggleCandidates,
                onVisibleCountChanged = { visibleCandidateCount = it },
                modifier = Modifier.weight(style.skin.mainColumnWeight),
            )
            if (actionKeys.isNotEmpty()) Spacer(Modifier.weight(style.skin.actionColumnWeight))
          }

          SearchInputMethodBoard(
              rows = keyboardRows,
              numberRows = numberRows,
              actionKeys = actionKeys,
              onKeyPress = onKeyPress,
              style = style,
              modifier = Modifier.fillMaxWidth(),
              mainOverlay = {
                // Expanded panel renders ONLY the candidates that did not fit in the strip,
                // as a multi-column wrapping grid (the same surface as the strip, grown to
                // cover the letter keys) — not a separate, from-scratch list.
                if (candidateExpanded && hiddenCandidates.isNotEmpty() && style.skin.expandedCandidatesCoverBoard) {
                  Surface(
                      color = style.compositionBackground,
                      contentColor = style.candidate.content,
                      shape = RoundedCornerShape(style.popupRadius),
                      modifier =
                          Modifier.fillMaxSize()
                              .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } }
                              .border(1.dp, style.popupBorder, RoundedCornerShape(style.popupRadius)),
                  ) {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 84.dp),
                        modifier = Modifier.fillMaxSize().padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                      items(hiddenCandidates, key = SearchCandidateItem::id) { candidate ->
                        Surface(
                            color = style.candidate.background,
                            contentColor = style.candidate.content,
                            shape = RoundedCornerShape(style.popupRadius),
                            modifier =
                                Modifier.height(40.dp).focusProperties { canFocus = false }.clickable { onSelectCandidate(candidate) },
                        ) {
                          Box(contentAlignment = Alignment.Center) {
                            Text(
                                candidate.label,
                                color = style.candidate.content,
                                maxLines = 1,
                            )
                          }
                        }
                      }
                    }
                  }
                }
              },
          )
        }
      },
      footer = {
        if (actionKeys.isEmpty()) {
          SearchActions(
              onBackspace = actions.onBackspace,
              onClear = actions.onClear,
              onSearch = actions.onSearch,
              onVoice = actions.onVoice,
              onSystemIme = requestSystemIme,
              onDismiss = actions.onDismiss,
              focusRequester = focusRequester,
              style = style,
              modifier = Modifier.fillMaxWidth(),
          )
        }
      },
  )
}
