package com.m0e_n00b.viriviri

import androidx.compose.foundation.layout.*
import androidx.compose.material.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.m0e_n00b.spatialworkbench.compose.LocalWorkbenchTheme
import com.m0e_n00b.spatialworkbench.core.CinemaPalette

/** Profile action only. Caller provides a live UID/route predicate for final protocol admission. */
@Composable
internal fun FollowButton(app: ViriViriAppState, uid: Long, palette: CinemaPalette, admitted: () -> Boolean) {
  if (!app.supports(PlatformFeature.LEGACY_INTERACTIONS)) return
  val accountController = app.accountController ?: return
  val follows = app.follows ?: return
  val account by accountController.state.collectAsState()
  val states by follows.states.collectAsState()
  val lifecycle = LocalLifecycleOwner.current.lifecycle
  val style = LocalWorkbenchTheme.current.panelFor(palette)
  val actor = account.account?.uid
  if (uid <= 0 || actor == uid) return
  if (!admitted()) return
  val key = actor?.let { FollowKey(uid, it, account.sessionRevision) }
  val liveAdmission by rememberUpdatedState(admitted)
  androidx.compose.runtime.key(key) {
    var confirm by remember { mutableStateOf(false) }
    var retryGeneration by remember { mutableIntStateOf(0) }
    DisposableEffect(key, retryGeneration, lifecycle) {
      var release: (() -> Unit)? = null
      fun sync() {
        if (key != null && lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
          if (release == null) release = follows.acquire(key)
        } else { release?.invoke(); release = null }
      }
      val observer = LifecycleEventObserver { _, _ -> sync() }
      lifecycle.addObserver(observer); sync()
      onDispose { lifecycle.removeObserver(observer); release?.invoke() }
    }
    val value = states[key]
    fun active(minimumState: Lifecycle.State) = liveAdmission() && lifecycle.currentState.isAtLeast(minimumState)
    val canRetry = key != null && value?.loading != true && value?.busy != true && value?.needsRead != false
    Column {
      val status = when {
        value?.busy == true -> "正在提交…"
        value?.loading == true -> "读取关注状态…"
        value?.attribute == 128 && !canRetry -> "已拉黑"
        else -> null
      }
      if (status != null) {
        Text(status, color = style.secondaryText, modifier = Modifier.padding(vertical = 8.dp))
      } else {
        Button(onClick = {
          if (canRetry) {
            if (active(Lifecycle.State.STARTED) && !follows.retryRead(key)) retryGeneration++
          } else if (active(Lifecycle.State.RESUMED)) {
            if (actor == null) app.openAccountWorkspace()
            else if (value?.following == true) confirm = true
            else if (key != null) follows.change(key, true) { active(Lifecycle.State.RESUMED) }
          }
        }, colors = ButtonDefaults.buttonColors(backgroundColor = style.accent, contentColor = style.accentContent)) {
          val icon = when {
            canRetry -> Icons.Default.Refresh
            value?.following == true -> Icons.Default.Check
            else -> Icons.Default.PersonAdd
          }
          Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(Modifier.width(6.dp))
          Text(when {
            actor == null -> "登录后关注"
            canRetry -> "重试关注状态"
            value?.attribute == 6 -> "已互关"
            value?.following == true -> "已关注"
            else -> "关注"
          })
        }
      }
      if (confirm && key != null) Row {
        TextButton(onClick = { if (active(Lifecycle.State.RESUMED)) { confirm = false; follows.change(key, false) { active(Lifecycle.State.RESUMED) } } }) { Text("确认取消关注", color = style.text) }
        TextButton(onClick = { confirm = false }) { Text("保留关注", color = style.text) }
      }
      value?.message?.let { Text(it, color = style.secondaryText) }
      value?.error?.let { Text(it, color = style.secondaryText) }

    }
  }
}
