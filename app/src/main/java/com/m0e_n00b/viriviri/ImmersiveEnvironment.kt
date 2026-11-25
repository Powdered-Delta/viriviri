package com.m0e_n00b.viriviri

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import com.meta.spatial.core.Entity
import com.meta.spatial.core.Pose
import com.meta.spatial.core.SystemBase
import com.meta.spatial.core.Vector3
import com.meta.spatial.toolkit.Transform
import com.meta.spatial.toolkit.Visible
import kotlinx.coroutines.flow.MutableStateFlow

internal enum class ImmersiveEnvironment { PASSTHROUGH, MEDIA_ROOM, COCKPIT }

internal data class ImmersiveEnvironmentUi(
    val environment: ImmersiveEnvironment = ImmersiveEnvironment.MEDIA_ROOM,
    val lightsOff: Boolean = false,
    val cockpitAvailable: Boolean = false,
)

// MRPanel is an IntentPanel Activity in the same process as the spatial host.
internal val immersiveEnvironmentUi = MutableStateFlow(ImmersiveEnvironmentUi())
internal val cockpitDockSelection = MutableStateFlow(emptySet<CockpitDockAction>())

internal fun cockpitDockSelectionAfter(
    current: Set<CockpitDockAction>, action: CockpitDockAction, open: Boolean,
): Set<CockpitDockAction> = if (!open) current - action else when (action) {
  CockpitDockAction.PLAYLIST -> current - CockpitDockAction.COMMENTS + action
  CockpitDockAction.COMMENTS -> current - CockpitDockAction.PLAYLIST + action
  else -> current + action
}

internal object CockpitStageLimits {
  val x = -.26f..0.26f
  val stageY = 1.60f..1.90f
  val z = 2.30f..2.88f
  val scale = .70f..1.13f
  const val MIN_CURVATURE_RADIUS = 2.2f
  const val DEFAULT_Y = 1.75f
  const val DEFAULT_Z = 2.60f

  // The grab bar sits below the stage by the current half-height plus a fixed gap. Use the
  // two allowed size extremes so changing zoom while idle cannot take the stage out of bounds.
  fun grabY(baseHalfHeight: Float, fixedGap: Float): ClosedFloatingPointRange<Float> =
      (stageY.start - baseHalfHeight * scale.start - fixedGap)..
          (stageY.endInclusive - baseHalfHeight * scale.endInclusive - fixedGap)

  fun constrainScale(value: Float) = PlaybackCanvasSize.clampStageScale(value).coerceIn(scale)
  fun constrainCurvature(value: PlaybackStageCurvature): PlaybackStageCurvature =
      value.radiusOrNull()?.let { PlaybackStageCurvature.fromRadius(it.coerceAtLeast(MIN_CURVATURE_RADIUS)) }
          ?: PlaybackStageCurvature.Flat
}

/** View-relative ornament only. This entity has no input or video ownership. */
internal class CockpitHelmetHudSystem(
    private val hud: () -> Entity?,
    private val enabled: () -> Boolean,
    private val viewerPose: () -> Pose,
) : SystemBase() {
  private var visible = false

  override fun execute() {
    val entity = hud() ?: return
    val next = enabled()
    if (next) {
      val head = viewerPose()
      entity.setComponent(Transform(head * Pose(Vector3(0f, 0f, 1.50f))))
    }
    if (next != visible) {
      entity.setComponent(Visible(next))
      visible = next
    }
  }
}

@Composable
internal fun CockpitHelmetHud() {
  Canvas(Modifier.fillMaxSize()) {
    val cyan = Color(0xFF78CBD4)
    val amber = Color(0xFFFFBB73)
    val unit = size.minDimension / 540f
    for (mirror in listOf(false, true)) {
      fun xy(x: Float, y: Float) = Offset(size.width * (if (mirror) 1f - x else x), size.height * y)
      fun segment(x: Float, y: Float, toX: Float, toY: Float, alpha: Float = .54f) =
          drawLine(cyan.copy(alpha = alpha), xy(x, y), xy(toX, toY), 1.2f * unit)
      segment(.055f, .16f, .151f, .16f)
      segment(.151f, .16f, .198f, .11f)
      segment(.198f, .11f, .274f, .11f)
      drawLine(amber.copy(alpha = .56f), xy(.274f, .11f), xy(.290f, .11f), 1.4f * unit)
      segment(.032f, .33f, .032f, .50f)
      segment(.032f, .50f, .073f, .56f)
      segment(.073f, .56f, .073f, .63f)
      segment(.118f, .70f, .146f, .62f, .40f)
      segment(.146f, .62f, .190f, .55f, .40f)
      for (index in 0..4) {
        val y = .37f + index * .056f
        segment(.018f, y, if (index % 2 == 0) .028f else .023f, y, .33f)
      }
    }
  }
}
