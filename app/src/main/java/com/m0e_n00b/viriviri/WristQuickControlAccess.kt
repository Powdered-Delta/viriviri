package com.m0e_n00b.viriviri

internal const val WRIST_UNLOCK_HOLD_MS = 650

/** Keep the lock choice across hosts, but discard gestures from a hidden panel or an old host. */
internal data class WristQuickControlAccess(
    private val host: Any? = null,
    val inputSourceId: Long? = null,
    val epoch: Long = 0L,
    val unlocked: Boolean = false,
) {
  fun belongsTo(host: Any): Boolean = this.host === host

  fun attach(host: Any): WristQuickControlAccess =
      if (belongsTo(host)) this else copy(host = host, inputSourceId = null, epoch = epoch + 1)

  fun detach(host: Any): WristQuickControlAccess =
      if (belongsTo(host)) copy(host = null, inputSourceId = null, epoch = epoch + 1) else this

  fun withInputSource(host: Any, inputSourceId: Long?): WristQuickControlAccess =
      if (!belongsTo(host) || this.inputSourceId == inputSourceId) this
      else copy(inputSourceId = inputSourceId, epoch = epoch + 1)

  fun unlockAfterRelease(host: Any, epoch: Long, heldMs: Long): WristQuickControlAccess =
      if (!unlocked && acceptsInput(host, epoch) && heldMs >= WRIST_UNLOCK_HOLD_MS) {
        copy(unlocked = true, epoch = this.epoch + 1)
      } else this

  fun lock(host: Any, epoch: Long): WristQuickControlAccess =
      if (canRunAction(host, epoch)) copy(unlocked = false, epoch = this.epoch + 1) else this

  fun canRunAction(host: Any, epoch: Long): Boolean = unlocked && acceptsInput(host, epoch)

  private fun acceptsInput(host: Any, epoch: Long): Boolean =
      belongsTo(host) && inputSourceId != null && this.epoch == epoch
}
