package com.m0e_n00b.viriviri

import com.m0e_n00b.spatialworkbench.core.*
import org.junit.Assert.*
import org.junit.Test

class InputKeyboardLayoutTest {
  @Test fun ordinaryLayoutHasStableQwertyNumericAndActionColumnsAcrossLanguages() {
    val layouts = InputLanguage.entries.map { InputKeyboardLayout.forSession(InputSession(language = it)) }
    layouts.forEach { layout ->
      assertEquals(listOf(10, 9, 9, 7), layout.mainRows.map { it.size })
      assertEquals(listOf("7", "8", "9"), layout.numberRows.first().map { it.label })
      assertEquals(listOf(3, 3, 3, 3), layout.numberRows.map { it.size })
      assertEquals(listOf("backspace", "enter", "hide"), layout.actionKeys.map { it.id })
      assertEquals(4f, layout.mainRows.last().single { it.id == "space" }.widthWeight)
      assertEquals(InputAction.ToggleSymbols, layout.numberRows.last().first().action)
    }
    assertEquals(listOf("中", "eng", "日"), layouts.map { it.mainRows.last().first().label })
  }

  @Test fun numberAndEmailFieldsHaveDirectKeys() {
    val session = InputSession(language = InputLanguage.ENGLISH)
    val phone = InputKeyboardLayout.forSession(session, InputFieldKind.NUMBER, "下一项")
    assertTrue(phone.numberRows.isEmpty())
    assertEquals(listOf("123", "456", "789", "0"), phone.mainRows.map { row -> row.joinToString("") { it.label } })
    assertEquals("下一项", phone.actionKeys.single { it.id == "enter" }.label)
    val email = InputKeyboardLayout.forSession(session, InputFieldKind.EMAIL)
    val actions = email.mainRows.flatten().map { it.action }
    assertTrue(listOf(InputAction.Text("@"), InputAction.Text(".")).all { it in actions })
  }

  @Test fun everyPrintableAsciiCharacterIsReachableWhenTypingAPassword() {
    val composer = InputComposer(object : InputEngine {
      override fun evaluate(language: InputLanguage, raw: String): InputComposition = error("password prediction")
    })
    val reachable = mutableSetOf<Char>()
    for (layer in InputLayer.entries) for (shift in listOf(InputShift.OFF, InputShift.SHIFTED)) {
      val session = InputSession(language = InputLanguage.ENGLISH, sensitive = true, shift = shift, layer = layer)
      val layout = InputKeyboardLayout.forSession(session, InputFieldKind.PASSWORD)
      for (key in (layout.mainRows + layout.numberRows).flatten()) {
        composer.reduce(session, key.action).edits.filterIsInstance<InputEdit.Commit>()
            .forEach { reachable.addAll(it.text.toList()) }
      }
    }
    assertEquals(emptySet<Char>(), (' '..'~').toSet() - reachable)
  }

  @Test fun composingLabelsDescribeTheActualCommit() {
    val session = InputSession(raw = "danmu", candidates = listOf(InputCandidate("弹幕", CompositionRange(0, 5))))
    fun layout(value: InputSession) = InputKeyboardLayout.forSession(value, actionLabel = "搜索")
    assertEquals("选首项", layout(session).mainRows.last().single { it.id == "space" }.label)
    assertEquals("保留拼音", layout(session).actionKeys[1].label)
    assertEquals("确定假名", layout(session.copy(language = InputLanguage.JAPANESE)).actionKeys[1].label)
    assertEquals("搜索", layout(InputSession()).actionKeys[1].label)
  }
}
