package com.m0e_n00b.spatialworkbench.compose

import com.m0e_n00b.spatialworkbench.core.CinemaColorRole
import com.m0e_n00b.spatialworkbench.core.CinemaPalette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class InputConsoleStyleTest {
  @Test
  fun paletteMappingUsesSemanticCinemaRoles() {
    val dark = InputConsoleStyle.fromPalette(CinemaPalette.DARK)
    val light = InputConsoleStyle.fromPalette(CinemaPalette.LIGHT)

    assertNotEquals(dark.shell.background, light.shell.background)
    assertNotEquals(dark.alphabetKey.background, light.alphabetKey.background)
    assertEquals(CinemaPalette.DARK.composeColor(CinemaColorRole.SURFACE), dark.shell.background)
    assertEquals(CinemaPalette.LIGHT.composeColor(CinemaColorRole.SURFACE), light.shell.background)
    for (style in listOf(dark, light)) {
      assertEquals(1f, style.shell.background.alpha, 0f)
      assertEquals(1f, style.candidate.background.alpha, 0f)
      assertEquals(1f, style.candidate.selectedBackground.alpha, 0f)
    }
    assertTrue(dark.skin.candidateStripHeight.value > 0f)
  }

  @Test
  fun gboardSkinOwnsStableConsoleGeometry() {
    val skin = InputConsoleStyle.fromPalette(CinemaPalette.DARK).skin

    assertEquals("gboard-qwerty-v1", skin.id)
    assertEquals(20f, skin.compositionHeight.value, 0.001f)
    assertEquals(48f, skin.candidateStripHeight.value, 0.001f)
    assertEquals(0.20f, skin.numberColumnWeight, 0.001f)
    assertEquals(0.65f, skin.mainColumnWeight, 0.001f)
    assertEquals(0.15f, skin.actionColumnWeight, 0.001f)
    assertTrue(skin.expandedCandidatesCoverBoard)
  }

  @Test
  fun voiceCallbackContractIsOneSharedActionForBothEntryPoints() {
    var voiceCalls = 0
    val voice: () -> Unit = { voiceCalls++; Unit }
    val actions =
        CinemaInputConsoleActions(
            onBackspace = {},
            onClear = {},
            onSearch = {},
            onVoice = voice,
        )

    actions.onVoice()
    actions.onVoice()

    assertEquals(2, voiceCalls)
  }
}
