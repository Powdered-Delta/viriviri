package com.m0e_n00b.viriviri

import android.app.Activity
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal class AppPlaybackLifecycle(private val app: ViriViriAppState) {
  private val lifetime = PlaybackHostLifetime<Activity>()
  private val mutableVisibleMode = MutableStateFlow<PlaybackHostMode?>(null)
  val visibleMode = mutableVisibleMode.asStateFlow()
  private val handler = Handler(Looper.getMainLooper())
  private val shutdown = Runnable {
    Log.i(TAG, "Releasing playback and ending process")
    runCatching { app.shutdownPlayback() }.onFailure { Log.e(TAG, "Playback cleanup failed", it) }
    Process.killProcess(Process.myPid())
  }
  private val handoffTimeout = Runnable {
    apply(lifetime.expireHandoff(), "handoff timeout")
  }

  fun show(host: Activity, mode: PlaybackHostMode) {
    val effect = lifetime.show(host, mode)
    if (effect == PlaybackHostEffect.SHOW) {
      app.playerSession.beginOutputHandoff(to2d = mode == PlaybackHostMode.PANEL)
      mutableVisibleMode.value = mode
    }
    apply(effect, "host resumed")
    if (!lifetime.handoffPending) handler.removeCallbacks(handoffTimeout)
  }

  fun handoff(host: Activity, destination: PlaybackHostMode): Boolean {
    if (!lifetime.beginHandoff(host, destination)) return false
    handler.postDelayed(handoffTimeout, 8_000L)
    return true
  }

  fun stopped(host: Activity) {
    if (host.isChangingConfigurations) return
    if (lifetime.owner === host) mutableVisibleMode.value = null
    if (host.isFinishing) terminate(host, "activity finishing")
    else apply(lifetime.hide(host), "host stopped")
  }

  fun terminate(host: Activity, reason: String, removeTask: Boolean = false) {
    if (host.isChangingConfigurations) return
    val effect = lifetime.terminate(host)
    apply(effect, reason)
    if (effect == PlaybackHostEffect.EXIT && removeTask && !host.isFinishing) host.finishAndRemoveTask()
  }

  fun destroyed(host: Activity) {
    terminate(host, "activity destroyed")
    if (lifetime.exiting && lifetime.owner === host) {
      handler.removeCallbacks(shutdown)
      handler.post(shutdown)
    }
  }

  fun exitFromSettings() {
    val host = lifetime.owner ?: return
    if (lifetime.terminate(host, explicit = true) != PlaybackHostEffect.EXIT) return
    apply(PlaybackHostEffect.EXIT, "settings exit")
    host.finishAndRemoveTask()
  }

  private fun apply(effect: PlaybackHostEffect, reason: String) {
    when (effect) {
      PlaybackHostEffect.NONE -> Unit
      PlaybackHostEffect.SHOW -> app.playerSession.setPlaybackHostVisible(true)
      PlaybackHostEffect.PAUSE -> {
        app.localWatchHistory.save()
        app.playerSession.setPlaybackHostVisible(false)
      }
      PlaybackHostEffect.EXIT -> {
        mutableVisibleMode.value = null
        Log.i(TAG, "Exit requested: $reason")
        handler.removeCallbacks(handoffTimeout)
        handler.postDelayed(shutdown, 2_000L)
        app.playerSession.setPlaybackHostVisible(false)
      }
    }
  }

  private companion object {
    const val TAG = "ViriViriPlaybackExit"
  }
}
