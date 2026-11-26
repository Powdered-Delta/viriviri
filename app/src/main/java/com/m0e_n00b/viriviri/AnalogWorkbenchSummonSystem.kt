package com.m0e_n00b.viriviri

import com.meta.spatial.core.Entity
import com.meta.spatial.core.Query
import com.meta.spatial.core.SystemBase
import com.meta.spatial.core.SystemDependencies
import com.meta.spatial.core.SystemDependencyConfig
import com.meta.spatial.runtime.ButtonBits
import com.meta.spatial.toolkit.Controller
import com.meta.spatial.toolkit.ControllerType

internal val triggerClickBits = ButtonBits.ButtonTriggerL or ButtonBits.ButtonTriggerR
internal val handPinchClickBits = triggerClickBits or ButtonBits.ButtonSqueezeL or ButtonBits.ButtonSqueezeR

/** Extend only the native masks of already-interactive panels; leave the SDK event stream intact. */
internal fun immersivePanelClickMask(mask: Int, isHand: Boolean, isCockpit: Boolean): Int = when {
  isHand && mask != 0 -> mask or handPinchClickBits
  !isHand && isCockpit -> mask and ButtonBits.ButtonA.inv()
  else -> mask
}

internal fun immersivePanelClickButtons(mask: Int, source: Entity): Int = immersivePanelClickMask(
    mask,
    source.tryGetComponent<Controller>()?.type == ControllerType.HAND,
    immersiveEnvironmentUi.value.environment == ImmersiveEnvironment.COCKPIT,
)

/** A invokes the same workbench action as aiming and clicking the stage. */
internal class AnalogWorkbenchSummonSystem(
    private val enabled: () -> Boolean,
    private val controllerInputConsumed: (Entity) -> Boolean,
    private val onSummon: () -> Unit,
) : SystemBase() {
  override fun getDependencies() = SystemDependencies(
      mustRunBefore = mutableSetOf(SystemDependencyConfig(SpatialManipulationSystem::class)),
  )

  override fun execute() {
    if (!enabled()) return
    val pressed = Query.where { has(Controller.id) }.eval().any { entity ->
      if (!entity.isLocal() || controllerInputConsumed(entity) ||
          !PointerInfoSystem.isRightControllerOrRightHand(entity)) return@any false
      val controller = entity.getComponent<Controller>()
      controller.isActive && controller.type == ControllerType.CONTROLLER &&
          controller.isPressed(ButtonBits.ButtonA)
    }
    if (pressed) onSummon()
  }
}
