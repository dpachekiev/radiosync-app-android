package com.example.audiosyncapp.playback

/**
 * Target/min/max live offsets for HLS (maps to [androidx.media3.common.MediaItem.LiveConfiguration]).
 */
data class LiveStreamConfig(
    val targetOffsetMs: Long,
    val minOffsetMs: Long,
    val maxOffsetMs: Long,
) {
    companion object {
        val Default = LiveStreamConfig(
            targetOffsetMs = 5000L,
            minOffsetMs = 500L,
            maxOffsetMs = 15000L,
        )
    }
}
