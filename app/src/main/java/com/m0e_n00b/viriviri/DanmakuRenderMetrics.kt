package com.m0e_n00b.viriviri

data class DanmakuRenderMetrics(
    /** Horizontal text bounds before the stroke, measured at the base canvas scale. */
    val textWidthPx: Float,
    val fontScale: Float,
    val textColorArgb: Int,
    val outlineWidthPx: Float,
)

internal fun danmakuInkWidth(advance: Float, left: Int, right: Int): Float =
    maxOf(advance, right.toFloat()) - minOf(0f, left.toFloat())
