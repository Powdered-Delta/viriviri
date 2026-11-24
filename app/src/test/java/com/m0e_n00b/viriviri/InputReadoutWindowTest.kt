package com.m0e_n00b.viriviri

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import org.junit.Assert.*
import org.junit.Test

class InputReadoutWindowTest {
  @Test fun tailOfLongSearchFollowsCaretAndComposition() {
    val text = "字".repeat(1200) + "danmu"
    val result = TextFieldValue(text, TextRange(text.length), TextRange(1200, text.length)).inputReadoutWindow()
    assertEquals(text.takeLast(1000), result.text)
    assertEquals(TextRange(1000), result.selection)
    assertEquals(TextRange(995, 1000), result.composition)
  }

  @Test fun windowSkipsSplitEmojiAtBothEdgesAndClipsReversedSelection() {
    val text = "a".repeat(750) + "😀" + "中".repeat(999) + "😀" + "b".repeat(400)
    val result = TextFieldValue(text, TextRange(1990, 1251), TextRange(749, 752)).inputReadoutWindow()
    assertEquals("中".repeat(999), result.text)
    assertEquals(TextRange(999, 499), result.selection)
    assertNull(result.composition)
  }

  @Test fun shortTextKeepsSelectionAndComposingRange() {
    val input = TextFieldValue("a😀b", TextRange(3, 1), TextRange(1, 3))
    assertEquals(input, input.inputReadoutWindow())
  }
}
