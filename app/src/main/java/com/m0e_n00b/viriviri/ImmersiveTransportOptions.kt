package com.m0e_n00b.viriviri

import android.content.Context
import android.view.InputDevice
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.widget.FrameLayout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.dp
import com.m0e_n00b.spatialworkbench.compose.LocalWorkbenchTheme
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel

/** Uses the SDK's panel-targeted scroll without changing its hover or click stream. */
internal class ImmersivePlaybackToolsView(context: Context) : FrameLayout(context) {
  private var stickScroll: ((Float) -> Unit)? = null

  fun registerStickScroll(callback: (Float) -> Unit): () -> Unit {
    stickScroll = callback
    return { if (stickScroll === callback) stickScroll = null }
  }

  override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
    val scroll = stickScroll
    // Meta Spatial SDK 0.13.2 uses the bare pointer class for its thumbstick ACTION_SCROLL.
    if (scroll != null && event.actionMasked == MotionEvent.ACTION_SCROLL &&
        event.source == InputDevice.SOURCE_CLASS_POINTER) {
      val dy = immersiveMenuScrollPixels(
          event.getAxisValue(MotionEvent.AXIS_VSCROLL),
          ViewConfiguration.get(context).scaledVerticalScrollFactor,
      )
      if (dy != 0f) {
        scroll(dy)
        return true // Do not dispatch the same scroll again through Compose hit testing.
      }
    }
    return super.dispatchGenericMotionEvent(event)
  }
}

internal fun immersiveMenuScrollPixels(axis: Float, pixelsPerUnit: Float): Float =
    if (axis.isFinite()) -axis * pixelsPerUnit else 0f

internal data class ImmersiveOptionMenu(
    val title: String,
    val labels: List<String>,
    val selected: Int,
    val readOnly: Boolean = false,
    val disabledIndices: Set<Int> = emptySet(),
    val actionIndex: Int = -1,
    val choose: (Int) -> Unit,
)

@Composable
internal fun ImmersiveTransportOptions(
    menu: ImmersiveOptionMenu?,
    volume: Float,
    onVolume: (Float) -> Unit,
    registerStickScroll: ((Float) -> Unit) -> (() -> Unit),
    onClose: () -> Unit,
) {
  val theme = LocalWorkbenchTheme.current
  val tokens = theme.panel
  val surface = theme.menuSurface
  val accent = tokens.accent
  Box(Modifier.fillMaxSize().clickable(onClickLabel = stringResource(R.string.playback_close_options), onClick = onClose), contentAlignment = Alignment.BottomCenter) {
    Surface(
        Modifier.padding(bottom = 8.dp)
            .width(if (menu == null) 104.dp else if (menu.readOnly) 216.dp else 158.dp)
            .clickable {},
        color = surface, contentColor = tokens.text, shape = MaterialTheme.shapes.medium,
    ) {
      Column {
        Row(Modifier.fillMaxWidth().height(34.dp).padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
          Text(menu?.title ?: stringResource(R.string.playback_volume), Modifier.weight(1f), style = MaterialTheme.typography.subtitle2)
          com.m0e_n00b.spatialworkbench.compose.WorkbenchIconButton(Icons.Default.Close, stringResource(R.string.common_close), onClose,
              style = tokens, size = 34.dp, focusable = false)
        }
        if (menu == null) {
          Column(Modifier.fillMaxWidth().padding(bottom = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(PlaybackVolumeControl.compactLabel(volume))
            VerticalVolumeSlider(volume, accent, tokens.secondaryText, onVolume)
          }
        } else {
          val list = rememberLazyListState()
          val stickDeltas = remember(menu.title) { Channel<Float>(8, onBufferOverflow = BufferOverflow.DROP_OLDEST) }
          DisposableEffect(registerStickScroll, stickDeltas) {
            val unregister = registerStickScroll { stickDeltas.trySend(it) }
            onDispose { unregister() }
          }
          LaunchedEffect(list, stickDeltas) {
            for (dy in stickDeltas) list.scrollBy(dy)
          }
          LaunchedEffect(menu.title, menu.selected) {
            val target = menu.selected.takeIf { it >= 0 }
            if (target != null && list.layoutInfo.visibleItemsInfo.none { it.index == target }) list.scrollToItem(target)
          }
          LazyColumn(state = list, modifier = Modifier.heightIn(max = 176.dp), contentPadding = PaddingValues(4.dp)) {
            itemsIndexed(menu.labels) { index, label ->
              val selected = index == menu.selected
              val disabled = index in menu.disabledIndices
              val action = index == menu.actionIndex
              val click = { menu.choose(index) }
              val itemModifier = if (menu.readOnly || disabled) Modifier else if (menu.selected >= 0 && !action) {
                Modifier.selectable(selected = selected, role = Role.RadioButton, onClick = click)
              } else Modifier.clickable(role = Role.Button, onClick = click)
              Row(itemModifier.fillMaxWidth().heightIn(min = 32.dp).padding(horizontal = 12.dp),
                  verticalAlignment = Alignment.CenterVertically) {
                Text(label, Modifier.weight(1f), color = when {
                  disabled -> tokens.secondaryText
                  selected || action -> theme.highlight
                  else -> tokens.text
                }, style = MaterialTheme.typography.body2)
                if (selected) Icon(Icons.Default.Check, null, tint = theme.highlight, modifier = Modifier.size(20.dp))
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun VerticalVolumeSlider(volume: Float, accent: Color, track: Color, onVolume: (Float) -> Unit) {
  val value = volume.coerceIn(0f, 1f)
  val update by rememberUpdatedState(onVolume)
  val volumeDescription = stringResource(R.string.playback_volume_description)
  Canvas(Modifier.size(width = 56.dp, height = 132.dp)
      .semantics {
        contentDescription = volumeDescription
        progressBarRangeInfo = ProgressBarRangeInfo(value, 0f..1f)
        setProgress {
          update(it.coerceIn(0f, 1f))
          true
        }
      }
      .pointerInput(Unit) {
        val inset = 12.dp.toPx()
        awaitEachGesture {
          val down = awaitFirstDown()
          fun fraction(y: Float): Float = (1f - (y - inset) / (size.height - 2f * inset)).coerceIn(0f, 1f)
          update(fraction(down.position.y))
          down.consume()
          while (true) {
            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
            if (!change.pressed) break
            update(fraction(change.position.y))
            change.consume()
          }
        }
      }) {
    val start = Offset(center.x, 12.dp.toPx())
    val end = Offset(center.x, size.height - start.y)
    val thumb = Offset(center.x, end.y - (end.y - start.y) * value)
    drawLine(track, start, end, strokeWidth = 4.dp.toPx(), cap = StrokeCap.Round)
    drawLine(accent, end, thumb, strokeWidth = 4.dp.toPx(), cap = StrokeCap.Round)
    drawCircle(accent, radius = 9.dp.toPx(), center = thumb)
  }
}
