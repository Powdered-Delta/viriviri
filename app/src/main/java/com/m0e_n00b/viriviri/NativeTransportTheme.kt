package com.m0e_n00b.viriviri

import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.widget.SeekBar
import android.widget.TextView
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.m0e_n00b.spatialworkbench.compose.WorkbenchThemeTokens
import kotlin.math.roundToInt

internal fun applyNativeTransportTheme(root: View, tokens: WorkbenchThemeTokens) {
  val density = root.resources.displayMetrics.density
  fun shape(fill: Color, radius: Float) = GradientDrawable().apply {
    setColor(fill.toArgb())
    cornerRadius = radius * density
  }
  root.background = shape(tokens.transportScrim, tokens.transportRadius.value)
  val padding = (tokens.transportInset.value * density).roundToInt()
  root.setPadding(padding, padding, padding, padding)

  val foreground = ColorStateList(
      arrayOf(intArrayOf(-android.R.attr.state_enabled), intArrayOf()),
      intArrayOf(tokens.inactiveTrack.toArgb(), tokens.mediaForeground.toArgb()),
  )
  val labels = intArrayOf(
      R.id.browse_button, R.id.back_button, R.id.play_pause_button, R.id.forward_button,
      R.id.volume_button, R.id.quality_button, R.id.speed_button, R.id.stage_settings_button,
      R.id.danmaku_button, R.id.elapsed_time, R.id.duration_time,
  )
  for (id in labels) {
    val label = root.findViewById<TextView>(id)
    label.textSize = tokens.transportLabelSize.value
    label.setTextColor(foreground)
    label.compoundDrawableTintList = foreground
  }

  root.findViewById<TextView>(R.id.danmaku_button).compoundDrawableTintList = ColorStateList(
      arrayOf(intArrayOf(android.R.attr.state_selected), intArrayOf()),
      intArrayOf(tokens.activeTrack.toArgb(), tokens.mediaForeground.toArgb()),
  )
  root.findViewById<SeekBar>(R.id.seek_bar).apply {
    progressTintList = ColorStateList.valueOf(tokens.activeTrack.toArgb())
    progressBackgroundTintList = ColorStateList.valueOf(tokens.inactiveTrack.toArgb())
    thumbTintList = progressTintList
  }
}

internal fun applyStageGrabBarTheme(root: View, tokens: WorkbenchThemeTokens) {
  val density = root.resources.displayMetrics.density
  val foreground = tokens.mediaForeground
  root.background = GradientDrawable().apply {
    setColor(tokens.mediaButtonScrim.toArgb())
    cornerRadius = tokens.cardRadius.value * density
    setStroke(density.roundToInt(), foreground.copy(alpha = tokens.dividerOpacity).toArgb())
  }
  root.findViewById<android.widget.ImageView>(R.id.grab_bar_icon).imageTintList =
      ColorStateList.valueOf(foreground.toArgb())
  root.findViewById<TextView>(R.id.grab_bar_label).apply {
    setTextColor(foreground.toArgb())
    textSize = tokens.captionSize.value
  }
}
