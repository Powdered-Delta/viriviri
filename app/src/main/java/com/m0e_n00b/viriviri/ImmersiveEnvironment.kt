package com.m0e_n00b.viriviri

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import com.meta.spatial.core.Entity
import com.meta.spatial.core.Pose
import com.meta.spatial.core.SystemBase
import com.meta.spatial.core.Vector3
import com.meta.spatial.toolkit.Transform
import com.meta.spatial.toolkit.Visible
import kotlin.math.sin
import kotlinx.coroutines.flow.MutableStateFlow

internal const val MIN_IMMERSIVE_VIDEO_BRIGHTNESS = .05f

internal enum class ImmersiveEnvironment(val id: String) {
  MEDIA_ROOM("media-room"),
  COCKPIT("cockpit");

  fun isAvailable(cockpitAvailable: Boolean): Boolean = this != COCKPIT || cockpitAvailable

  companion object {
    fun restore(id: String?, cockpitAvailable: Boolean): ImmersiveEnvironment =
        entries.firstOrNull { it.id == id && it.isAvailable(cockpitAvailable) } ?: MEDIA_ROOM
  }
}

internal data class ImmersiveEnvironmentUi(
    val environment: ImmersiveEnvironment = ImmersiveEnvironment.MEDIA_ROOM,
    val passthrough: Boolean = false,
    val brightness: Float = 1f,
    val videoBrightness: Float = 1f,
    val cockpitAvailable: Boolean = false,
    val cockpitStageScale: Float = PlaybackCanvasSize.STANDARD.scale,
    val cockpitStageCurvature: PlaybackStageCurvature = PlaybackStageCurvature.Flat,
    private val lastLitBrightness: Float = brightness.takeIf { it > 0f } ?: 1f,
) {
  val lightsOff get() = brightness == 0f
  val sceneLightsTarget: Float? get() = when {
    passthrough -> null
    lightsOff -> lastLitBrightness
    else -> 0f
  }

  fun withSceneBrightness(level: Float): ImmersiveEnvironmentUi {
    if (!level.isFinite()) return this
    val next = level.coerceIn(0f, 1f)
    return if (next == brightness) this
    else copy(brightness = next, lastLitBrightness = if (next > 0f) next else lastLitBrightness)
  }
}

// MRPanel is an IntentPanel Activity in the same process as the spatial host.
internal val immersiveEnvironmentUi = MutableStateFlow(ImmersiveEnvironmentUi())
internal val cockpitDanmakuMode = MutableStateFlow(CockpitDanmakuMode.SIDE)
internal val cockpitRayTargets = MutableStateFlow(emptySet<Int>())
internal val cockpitDockSelection = MutableStateFlow(emptySet<CockpitDockAction>())
internal val cockpitDockCurvature = PlaybackStageCurvature.Cylinder(4.8f)
internal val cockpitHelmetCurvature = PlaybackStageCurvature.Cylinder(7f)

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
  val z = 1.60f..2.50f
  val scale = .70f..1.65f
  const val MIN_CURVATURE_RADIUS = 1.5f
  const val DEFAULT_Y = 1.75f
  const val DEFAULT_Z = 1.94f

  /** The existing centre limits define the outer envelope at maximum size. */
  fun dragLimits(layout: PlaybackStageLayout, stageOffset: Float): ManipulationLimits {
    val viewport = layout.geometry.viewport
    val radius = layout.geometry.curvature.radiusOrNull()
    val halfWidth = if (radius == null) viewport.halfWidth else radius * sin(viewport.halfWidth / radius)
    val sizeDifference = (scale.endInclusive / layout.scale - 1f).coerceAtLeast(0f)
    val extraX = halfWidth * sizeDifference
    val extraY = viewport.halfHeight * sizeDifference
    return ManipulationLimits(
        x = (x.start - extraX)..(x.endInclusive + extraX),
        y = (stageY.start - extraY - stageOffset)..(stageY.endInclusive + extraY - stageOffset),
        z = z,
    )
  }

  fun preserveStageY(barY: Float, oldOffset: Float, newOffset: Float): Float =
      barY + oldOffset - newOffset

  fun constrainScale(value: Float) = PlaybackCanvasSize.clampStageScale(value).coerceIn(scale)
  fun constrainCurvature(value: PlaybackStageCurvature): PlaybackStageCurvature =
      value.radiusOrNull()?.let { PlaybackStageCurvature.fromRadius(it.coerceAtLeast(MIN_CURVATURE_RADIUS)) }
          ?: PlaybackStageCurvature.Flat
}

/** Reports ray focus for styling. Native panels continue to own button input. */
internal class CockpitRayHoverSystem(
    private val pointerInfo: PointerInfoSystem,
    private val dock: () -> Entity?,
    private val enabled: () -> Boolean,
) : SystemBase() {
  private val header = Entity(R.id.mr_panel)

  override fun execute() {
    if (!enabled()) {
      cockpitRayTargets.value = emptySet()
      return
    }
    val left = pointerInfo.leftEntity
    val right = pointerInfo.rightEntity
    val dockEntity = dock()
    val aimsAtHeader = header == left || header == right
    val aimsAtDock = dockEntity != null && (dockEntity == left || dockEntity == right)
    cockpitRayTargets.value = when {
      aimsAtHeader && aimsAtDock -> BOTH
      aimsAtHeader -> HEADER
      aimsAtDock -> DOCK
      else -> emptySet()
    }
  }

  private companion object {
    val HEADER = setOf(R.id.mr_panel)
    val DOCK = setOf(R.id.cockpit_dock)
    val BOTH = HEADER + DOCK
  }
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
      val axisDepth = cockpitHelmetCurvature.entityLocalZForSurface(1.50f)
      entity.setComponent(Transform(head * Pose(Vector3(0f, 0f, axisDepth))))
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
      fun segment(x: Float, y: Float, toX: Float, toY: Float, alpha: Float = .54f, color: Color = cyan) {
        val start = xy(x, y)
        val end = xy(toX, toY)
        drawLine(color.copy(alpha = alpha * .055f), start, end, 8f * unit, cap = StrokeCap.Round)
        drawLine(color.copy(alpha = alpha * .10f), start, end, 5.4f * unit, cap = StrokeCap.Round)
        drawLine(color.copy(alpha = alpha * .17f), start, end, 3f * unit, cap = StrokeCap.Round)
        drawLine(color.copy(alpha = alpha), start, end, 1.2f * unit, cap = StrokeCap.Round)
      }
      segment(.055f, .16f, .151f, .16f)
      segment(.151f, .16f, .198f, .11f)
      segment(.198f, .11f, .274f, .11f)
      segment(.274f, .11f, .290f, .11f, alpha = .56f, color = amber)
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
