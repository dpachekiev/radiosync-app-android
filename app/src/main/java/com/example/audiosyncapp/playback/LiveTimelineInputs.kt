package com.example.audiosyncapp.playback

import androidx.media3.common.Timeline

/**
 * Snapshot of player state used by [LiveEdgeResolver] (testable inputs).
 */
data class LiveTimelineInputs(
    val isCurrentMediaItemLive: Boolean,
    val timeline: Timeline,
    val mediaItemIndex: Int,
    val currentPosition: Long,
    val bufferedPosition: Long,
    val currentLiveOffset: Long,
)
