package com.m0e_n00b.viriviri

import com.m0e_n00b.spatialworkbench.core.*

data class InputKey(val id: String, val label: String, val hint: String = "", val widthWeight: Float = 1f, val action: InputAction)
data class InputKeyboard(val numberRows: List<List<InputKey>>, val mainRows: List<List<InputKey>>, val actionKeys: List<InputKey>)

object InputKeyboardLayout {
  fun forSession(
      session: InputSession,
      kind: InputFieldKind = InputFieldKind.TEXT,
      actionLabel: String = "完成",
  ): InputKeyboard {
    val enterLabel = when {
      session.raw.isEmpty() -> actionLabel
      session.language == InputLanguage.JAPANESE -> "确定假名"
      else -> "保留拼音"
    }
    val actions = listOf(
        InputKey("backspace", "退格", action = InputAction.Backspace),
        InputKey("enter", enterLabel, action = InputAction.Enter),
        // The console handles visibility directly before dispatching editor actions.
        InputKey("hide", "收起", action = InputAction.Finish),
    )
    if (kind == InputFieldKind.NUMBER) {
      return InputKeyboard(emptyList(), listOf("123", "456", "789", "0").map(::digits), actions)
    }
    val symbols = session.layer == InputLayer.SYMBOLS
    val toggle = InputKey("symbols", if (symbols) "字母" else "符号", action = InputAction.ToggleSymbols)
    val numbers = listOf("789", "456", "123").map(::digits) +
        listOf(listOf(toggle.copy(id = "operators", label = if (symbols) "数字" else "运算"), digit('0'), symbol('.')))
    val spaceLabel = when {
      session.candidates.isNotEmpty() -> "选首项"
      session.raw.isEmpty() -> "空格"
      else -> enterLabel
    }
    val space = InputKey("space", spaceLabel, widthWeight = 4f, action = InputAction.Space)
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
    val language = when (session.language) {
      InputLanguage.CHINESE -> "中"
      InputLanguage.JAPANESE -> "日"
      InputLanguage.ENGLISH -> when (session.shift) {
        InputShift.OFF -> "eng"
        InputShift.SHIFTED -> "Eng"
        InputShift.CAPS_LOCK -> "ENG"
      }
    }
    val first = when (kind) {
      InputFieldKind.EMAIL -> symbol('@')
      InputFieldKind.PASSWORD -> symbol('_')
      else -> InputKey("language", language, action = InputAction.CycleLanguage)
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
