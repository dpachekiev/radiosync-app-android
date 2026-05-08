package com.example.audiosyncapp.playback

import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.Timeline

/**
 * Pure live-edge geometry over timeline snapshots (no ExoPlayer dependency).
 */
object LiveEdgeResolver {

    private const val TAG = "AudioSync:LiveEdge"

    fun resolveLiveEdgeMs(inputs: LiveTimelineInputs): Long {
        val timeline = inputs.timeline
        if (timeline.isEmpty) return C.TIME_UNSET

        val window = Timeline.Window()
        timeline.getWindow(inputs.mediaItemIndex, window)

        if (window.durationMs != C.TIME_UNSET) {
            return window.durationMs.coerceAtLeast(0L)
        }

        Log.w(TAG, "resolveLiveEdge: durationMs TIME_UNSET, usando max(position, buffered)")
        val pos = inputs.currentPosition
        val buf = inputs.bufferedPosition
        val posOk = if (pos != C.TIME_UNSET) pos else 0L
        val bufOk = if (buf != C.TIME_UNSET) buf else 0L
        val fallbackEdge = maxOf(posOk, bufOk)
        return when {
            fallbackEdge > 0L -> fallbackEdge
            pos != C.TIME_UNSET -> pos.coerceAtLeast(0L)
            buf != C.TIME_UNSET -> buf.coerceAtLeast(0L)
            else -> C.TIME_UNSET
        }
    }

    /**
     * Delay behind live edge (ms), preferring Exo's [androidx.media3.common.Player.getCurrentLiveOffset] when set.
     */
    fun observedLiveDelayMs(inputs: LiveTimelineInputs): Long {
        val official = inputs.currentLiveOffset
        if (official != C.TIME_UNSET) return official

        if (inputs.timeline.isEmpty) return 0L

        val window = Timeline.Window()
        inputs.timeline.getWindow(inputs.mediaItemIndex, window)

        return if (window.durationMs != C.TIME_UNSET) {
            (window.durationMs - inputs.currentPosition).coerceAtLeast(0L)
        } else {
            0L
        }
    }

    fun measuredDelayMs(inputs: LiveTimelineInputs): Long? {
        if (!inputs.isCurrentMediaItemLive) return null
        val edge = resolveLiveEdgeMs(inputs)
        if (edge == C.TIME_UNSET) return null
        val pos = inputs.currentPosition
        val posMs = if (pos != C.TIME_UNSET) pos else 0L
        return (edge - posMs).coerceAtLeast(0L)
    }

    /**
     * Returns target playback position for the given desired delay behind [liveEdgeMs], or null if invalid.
     */
    fun seekPositionForDelay(targetDelayMs: Long, liveEdgeMs: Long): Long? {
        if (liveEdgeMs == C.TIME_UNSET || liveEdgeMs < 0) return null
        val maxDelay = liveEdgeMs.coerceAtLeast(0L)
        val safeDelay = targetDelayMs.coerceIn(0L, maxDelay)
        return (liveEdgeMs - safeDelay).coerceAtLeast(0L)
    }

    fun clampDelayRequest(targetDelayMs: Long, liveEdgeMs: Long): Long {
        if (liveEdgeMs == C.TIME_UNSET || liveEdgeMs < 0) return targetDelayMs.coerceAtLeast(0L)
        val maxDelay = liveEdgeMs.coerceAtLeast(0L)
        return targetDelayMs.coerceIn(0L, maxDelay)
    }
}
