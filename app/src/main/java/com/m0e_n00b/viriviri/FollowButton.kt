package com.m0e_n00b.viriviri

import androidx.compose.ui.res.stringResource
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
internal fun FollowButton(app: ViriViriAppState, uid: Long, palette: CinemaPalette,
    showIncognitoNotice: Boolean = false, admitted: () -> Boolean) {
  if (!app.supports(PlatformFeature.LEGACY_INTERACTIONS)) return
  val accountController = app.accountController ?: return
  val follows = app.follows ?: return
  val account by accountController.state.collectAsState()
  val states by follows.states.collectAsState()
  val lifecycle = LocalLifecycleOwner.current.lifecycle
  val style = LocalWorkbenchTheme.current.panelFor(palette)
  val actor = account.interactionUid
  if (uid <= 0 || actor == uid) return
  if (!admitted()) return
  val key = actor?.let { FollowKey(uid, it, account.sessionRevision) }
  val liveAdmission by rememberUpdatedState(admitted)
  androidx.compose.runtime.key(key) {
    var confirm by remember { mutableStateOf(false) }
    var retryGeneration by remember { mutableIntStateOf(0) }
    DisposableEffect(key, retryGeneration, lifecycle, account.guestMode) {
      var release: (() -> Unit)? = null
      fun sync() {
        if (key != null && lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
          if (release == null) release = follows.acquire(key, account.guestMode)
        } else { release?.invoke(); release = null }
      }
      val observer = LifecycleEventObserver { _, _ -> sync() }
      lifecycle.addObserver(observer); sync()
      onDispose { lifecycle.removeObserver(observer); release?.invoke() }
    }
    val value = states[key]
    fun active(minimumState: Lifecycle.State) = liveAdmission() && lifecycle.currentState.isAtLeast(minimumState)
    val needsRetry = if (account.guestMode) value?.error != null || value?.uncertain == true else value?.needsRead != false
    val canRetry = key != null && value?.loading != true && value?.busy != true && needsRetry
    Column {
      if (showIncognitoNotice && account.guestMode && actor != null) IncognitoInteractionNotice(style)
      val status = when {
        actor == null && account.restoring -> stringResource(R.string.account_restoring)
        value?.busy == true -> stringResource(R.string.follow_submitting)
        value?.loading == true -> stringResource(R.string.follow_loading)
        value?.attribute == 128 && !canRetry -> stringResource(R.string.follow_blocked)
        else -> null
      }
      if (status != null) {
        Text(status, color = style.secondaryText, modifier = Modifier.padding(vertical = 8.dp))
      } else {
        Button(onClick = {
          if (canRetry) {
            if (active(Lifecycle.State.RESUMED) && !follows.retryRead(key) { active(Lifecycle.State.RESUMED) }) retryGeneration++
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
            actor == null -> stringResource(R.string.follow_sign_in)
            canRetry -> stringResource(R.string.follow_retry)
            value?.attribute == 6 -> stringResource(R.string.follow_mutual)
            value?.following == true -> stringResource(R.string.follow_following)
            else -> stringResource(R.string.follow_action)
          })
        }
      }
      if (confirm && key != null) Row {
        TextButton(onClick = { if (active(Lifecycle.State.RESUMED)) { confirm = false; follows.change(key, false) { active(Lifecycle.State.RESUMED) } } }) { Text(stringResource(R.string.follow_confirm_unfollow), color = style.text) }
        TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.follow_keep_following), color = style.text) }
      }
      value?.message?.let { Text(it, color = style.secondaryText) }
      value?.error?.let { Text(it, color = style.secondaryText) }

    }
  }
}
