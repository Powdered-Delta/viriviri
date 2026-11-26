package com.m0e_n00b.viriviri

import com.m0e_n00b.spatialworkbench.core.*

data class InputKey(
    val id: String,
    val label: String = "",
    val hint: String = "",
    val widthWeight: Float = 1f,
    val action: InputAction,
    @androidx.annotation.StringRes val labelRes: Int? = null,
)
data class InputKeyboard(val numberRows: List<List<InputKey>>, val mainRows: List<List<InputKey>>, val actionKeys: List<InputKey>)

object InputKeyboardLayout {
  fun forSession(
      session: InputSession,
      kind: InputFieldKind = InputFieldKind.TEXT,
      @androidx.annotation.StringRes actionLabelRes: Int = R.string.keyboard_done,
  ): InputKeyboard {
    val enterLabelRes = when {
      session.raw.isEmpty() -> actionLabelRes
      session.language == InputLanguage.JAPANESE -> R.string.keyboard_commit_kana
      else -> R.string.keyboard_keep_pinyin
    }
    val actions = listOf(
        InputKey("backspace", action = InputAction.Backspace, labelRes = R.string.keyboard_backspace),
        InputKey("enter", action = InputAction.Enter, labelRes = enterLabelRes),
        // The console handles visibility directly before dispatching editor actions.
        InputKey("hide", action = InputAction.Finish, labelRes = R.string.search_collapse),
    )
    if (kind == InputFieldKind.NUMBER) {
      return InputKeyboard(emptyList(), listOf("123", "456", "789", "0").map(::digits), actions)
    }
    val symbols = session.layer == InputLayer.SYMBOLS
    val toggle = InputKey("symbols", action = InputAction.ToggleSymbols,
        labelRes = if (symbols) R.string.keyboard_letters else R.string.keyboard_symbols)
    val numbers = listOf("789", "456", "123").map(::digits) +
        listOf(listOf(toggle.copy(id = "operators", labelRes = if (symbols) R.string.keyboard_digits else R.string.keyboard_operators), digit('0'), symbol('.')))
    val spaceLabelRes = when {
      session.candidates.isNotEmpty() -> R.string.keyboard_first_candidate
      session.raw.isEmpty() -> R.string.keyboard_space
      else -> enterLabelRes
    }
    val space = InputKey("space", widthWeight = 4f, action = InputAction.Space, labelRes = spaceLabelRes)
    val main = if (symbols) symbolRows(toggle, space) else letterRows(session, kind, toggle, space)
    return InputKeyboard(numbers, main, actions)
  }

  private fun digit(value: Char) = InputKey("digit:$value", value.toString(), action = InputAction.Text(value.toString()))
  private fun digits(values: String) = values.map(::digit)
  private fun symbol(value: Char) = InputKey("symbol:$value", value.toString(), action = InputAction.Text(value.toString()))

  private fun symbolRows(toggle: InputKey, space: InputKey) = listOf(
      "@#\$%^&*-+\\/".map(::symbol),
      "~`\"':;_=|()".map(::symbol),
      "{}[]<>《》¥".map(::symbol) + toggle,
      "，。、".map(::symbol) + space + "！？‘’".map(::symbol),
  )

  private fun letterRows(session: InputSession, kind: InputFieldKind, toggle: InputKey, space: InputKey): List<List<InputKey>> {
    fun letters(values: String) = values.map { letter ->
      val label = if (session.shift == InputShift.OFF) letter.toString() else letter.uppercase()
      InputKey("letter:$letter", label, action = InputAction.Text(letter.toString()))
    }
    val englishLabel = when (session.shift) {
      InputShift.OFF -> "eng"
      InputShift.SHIFTED -> "Eng"
      InputShift.CAPS_LOCK -> "ENG"
    }
    val first = when (kind) {
      InputFieldKind.EMAIL -> symbol('@')
      InputFieldKind.PASSWORD -> symbol('_')
      else -> when (session.language) {
        InputLanguage.CHINESE -> InputKey("language", action = InputAction.CycleLanguage, labelRes = R.string.keyboard_language_zh)
        InputLanguage.JAPANESE -> InputKey("language", action = InputAction.CycleLanguage, labelRes = R.string.keyboard_language_ja)
        InputLanguage.ENGLISH -> InputKey("language", englishLabel, action = InputAction.CycleLanguage)
      }
    }
    val shift = InputKey("shift", if (session.shift == InputShift.CAPS_LOCK) "⇪" else "⇧", action = InputAction.Shift)
    return listOf(
        letters("qwertyuiop"),
        letters("asdfghjkl"),
        listOf(shift) + letters("zxcvbnm") + toggle,
        listOf(first, symbol(','), symbol('.'), space, symbol('!'), symbol('?'), symbol('\'')),
    )
  }
}
