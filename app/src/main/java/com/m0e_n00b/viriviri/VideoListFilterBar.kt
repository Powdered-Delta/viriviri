package com.m0e_n00b.viriviri

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.Button
import androidx.compose.material.ButtonDefaults
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.ViewModule
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.m0e_n00b.spatialworkbench.compose.WorkbenchPanelStyle

private data class VideoListFilterOption<T>(val value: T, val label: String)

@androidx.compose.runtime.Composable
internal fun VideoListFilterBar(
    state: VideoListFilterState,
    isGridView: Boolean,
    moreExpanded: Boolean,
    style: WorkbenchPanelStyle,
    onSortChanged: (VideoListSort) -> Unit,
    onDateChanged: (VideoListDateFilter) -> Unit,
    onDurationChanged: (VideoListDurationFilter) -> Unit,
    onToggleMore: () -> Unit,
    onToggleLayout: () -> Unit,
    isAtTop: Boolean,
    onTopOrRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    searchResults: Boolean = false,
    onDateRange: ((Long?, Long?) -> Unit)? = null,
) {
  val sorts = buildList {
    addAll(listOf(
      VideoListFilterOption(VideoListSort.COMPREHENSIVE, stringResource(R.string.list_sort_comprehensive)),
      VideoListFilterOption(VideoListSort.LATEST, stringResource(R.string.list_sort_latest)),
      VideoListFilterOption(VideoListSort.DANMAKU, stringResource(R.string.list_sort_danmaku)),
      VideoListFilterOption(VideoListSort.FAVORITES, stringResource(R.string.list_sort_favorites)),
    ))
    if (searchResults) add(1, VideoListFilterOption(VideoListSort.MOST_PLAYED, "最多播放"))
  }
  Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      sorts.forEach { option ->
        FilterButton(
            label = option.label,
            selected = state.sort == option.value,
            enabled = true,
            style = style,
            onClick = { onSortChanged(option.value) },
        )
      }
      FilterButton(
          label = stringResource(R.string.list_filter_more),
          selected = state.date != VideoListDateFilter.ANY || state.duration != VideoListDurationFilter.ANY || state.fromDay != null || state.throughDay != null,
          enabled = true,
          style = style,
          onClick = onToggleMore,
      )
      IconButton(onClick = onTopOrRefresh) {
        Icon(
            imageVector = if (isAtTop) Icons.Default.Refresh else Icons.Default.ArrowUpward,
            contentDescription = if (isAtTop) stringResource(R.string.list_refresh) else stringResource(R.string.list_to_top),
            tint = style.text,
        )
      }
      IconButton(onClick = onToggleLayout) {
        Icon(
            imageVector = if (isGridView) Icons.AutoMirrored.Filled.ViewList else Icons.Default.ViewModule,
            contentDescription = stringResource(R.string.list_toggle_layout),
            tint = style.text,
        )
      }
    }
    val showMore = moreExpanded || (!searchResults && (state.date != VideoListDateFilter.ANY || state.duration != VideoListDurationFilter.ANY))
    if (showMore) {
      Row(
          modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        listOf(
            VideoListFilterOption(VideoListDateFilter.ANY, stringResource(R.string.list_date_any)),
            VideoListFilterOption(VideoListDateFilter.TODAY, stringResource(R.string.list_date_today)),
            VideoListFilterOption(VideoListDateFilter.THIS_WEEK, stringResource(R.string.list_date_week)),
            if (searchResults) VideoListFilterOption(VideoListDateFilter.HALF_YEAR, "最近半年")
            else VideoListFilterOption(VideoListDateFilter.THIS_MONTH, stringResource(R.string.list_date_month)),
        ).forEach { option ->
          FilterButton(option.label, state.date == option.value && state.fromDay == null && state.throughDay == null, true, style) { onDateChanged(option.value) }
        }
        if (onDateRange != null) {
          SearchDateButton("开始日期", state.fromDay, max = state.throughDay, style = style) {
            onDateRange(it, state.throughDay)
          }
          SearchDateButton("结束日期", state.throughDay, min = state.fromDay, style = style) {
            onDateRange(state.fromDay, it)
          }
        }
      }
      Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        buildList {
          addAll(listOf(
            VideoListFilterOption(VideoListDurationFilter.ANY, stringResource(R.string.list_duration_any)),
            VideoListFilterOption(VideoListDurationFilter.SHORT, stringResource(R.string.list_duration_short)),
            VideoListFilterOption(VideoListDurationFilter.MEDIUM, stringResource(R.string.list_duration_medium)),
          ))
          if (searchResults) {
            add(VideoListFilterOption(VideoListDurationFilter.THIRTY_TO_SIXTY, "30–60 分钟"))
            add(VideoListFilterOption(VideoListDurationFilter.OVER_HOUR, "60 分钟以上"))
          } else add(VideoListFilterOption(VideoListDurationFilter.LONG, stringResource(R.string.list_duration_long)))
        }.forEach { option ->
          FilterButton(option.label, state.duration == option.value, true, style) { onDurationChanged(option.value) }
        }
      }
    }
  }
}

@androidx.compose.runtime.Composable
internal fun FilterButton(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    style: WorkbenchPanelStyle,
    onClick: () -> Unit,
) {
  Button(
      onClick = onClick,
      enabled = enabled,
      contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 0.dp),
      colors = ButtonDefaults.buttonColors(
          backgroundColor = if (selected) style.accent else Color.Transparent,
          contentColor = if (selected) style.accentContent else style.text,
          disabledContentColor = style.secondaryText.copy(alpha = 0.45f),
          disabledBackgroundColor = Color.Transparent,
      ),
  ) { Text(label, fontSize = 11.sp) }
}

@androidx.compose.runtime.Composable
private fun SearchDateButton(
    label: String, day: Long?, min: Long? = null, max: Long? = null,
    style: WorkbenchPanelStyle, onPick: (Long) -> Unit,
) {
  val context = androidx.compose.ui.platform.LocalContext.current
  val value = day?.let(java.time.LocalDate::ofEpochDay)
  FilterButton(value?.toString() ?: label, day != null, true, style) {
    val today = java.time.LocalDate.now()
    val initial = value ?: min?.let(java.time.LocalDate::ofEpochDay) ?: max?.let(java.time.LocalDate::ofEpochDay) ?: today
    android.app.DatePickerDialog(context, { _, year, month, date ->
      onPick(java.time.LocalDate.of(year, month + 1, date).toEpochDay())
    }, initial.year, initial.monthValue - 1, initial.dayOfMonth).apply {
      val zone = java.time.ZoneId.systemDefault()
      datePicker.maxDate = (max?.let(java.time.LocalDate::ofEpochDay) ?: today).atStartOfDay(zone).toInstant().toEpochMilli()
      min?.let { datePicker.minDate = java.time.LocalDate.ofEpochDay(it).atStartOfDay(zone).toInstant().toEpochMilli() }
    }.show()
  }
}
