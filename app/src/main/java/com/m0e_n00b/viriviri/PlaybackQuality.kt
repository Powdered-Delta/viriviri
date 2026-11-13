package com.m0e_n00b.viriviri

enum class PlaybackQuality(
    val label: String,
    val maximumHeight: Int?,
) {
  AUTO("Auto", null),
  P360("360p", 360),
  P480("480p", 480),
  P720("720p", 720),
  P1080("1080p", 1080),
}
