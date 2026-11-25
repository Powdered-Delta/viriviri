package com.m0e_n00b.viriviri

internal enum class PlaybackHostMode { IMMERSIVE, PANEL }

internal enum class PlaybackHostEffect { NONE, SHOW, PAUSE, EXIT }

/** Main-thread ownership of the shared player across the two playback activities. */
internal class PlaybackHostLifetime<Host : Any> {
  private data class Handoff<Host>(
      val source: Host,
      val destination: PlaybackHostMode,
      var sourceTerminated: Boolean = false,
  )

  var owner: Host? = null
    private set
  var exiting: Boolean = false
    private set
  private var ownerVisible = false
  private var handoff: Handoff<Host>? = null
  val handoffPending: Boolean get() = handoff != null

  fun show(host: Host, mode: PlaybackHostMode): PlaybackHostEffect {
    if (exiting) return PlaybackHostEffect.NONE
    handoff?.let { pending ->
      if (host === pending.source) {
        if (!pending.sourceTerminated) ownerVisible = true
        return PlaybackHostEffect.NONE
      }
      if (mode != pending.destination) return PlaybackHostEffect.NONE
      handoff = null
    }
    owner = host
    ownerVisible = true
    return PlaybackHostEffect.SHOW
  }

  fun beginHandoff(source: Host, destination: PlaybackHostMode): Boolean {
    if (exiting || owner !== source || handoff != null) return false
    handoff = Handoff(source, destination)
    return true
  }

  fun hide(host: Host): PlaybackHostEffect {
    if (owner !== host || exiting) return PlaybackHostEffect.NONE
    ownerVisible = false
    return if (handoffPending) PlaybackHostEffect.NONE else PlaybackHostEffect.PAUSE
  }

  fun terminate(host: Host, explicit: Boolean = false): PlaybackHostEffect {
    if (exiting || owner !== host) return PlaybackHostEffect.NONE
    handoff?.let {
      if (!explicit) {
        it.sourceTerminated = true
        ownerVisible = false
        return PlaybackHostEffect.NONE
      }
    }
    handoff = null
    exiting = true
    return PlaybackHostEffect.EXIT
  }

  fun expireHandoff(): PlaybackHostEffect {
    val pending = handoff ?: return PlaybackHostEffect.NONE
    handoff = null
    return when {
      pending.sourceTerminated -> terminate(pending.source)
      ownerVisible -> PlaybackHostEffect.NONE
      else -> PlaybackHostEffect.PAUSE
    }
  }
}
