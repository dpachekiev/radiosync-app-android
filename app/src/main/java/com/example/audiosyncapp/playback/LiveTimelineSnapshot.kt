package com.example.audiosyncapp.playback

/**
 * Raw timeline/debug metrics for UI mapping (no formatted strings).
 */
data class LiveTimelineSnapshot(
    val liveWindowDurationSec: Long,
    val defaultPositionMs: Long,
    val playbackPositionMs: Long,
    val bufferedPositionMs: Long,
    val durationMs: Long,
    val isSeekable: Boolean,
)
