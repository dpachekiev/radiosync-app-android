package com.example.audiosyncapp.playback

import androidx.media3.common.C
import androidx.media3.common.Timeline

/**
 * Live window navigation: relative seeks from [androidx.media3.common.Player.getCurrentPosition],
 * with safety margins and forward cap at the window default / fallback live-safe position.
 */
object LiveWindowNavigator {

    /** Same as nudge step; also used as edge margin from seekable extremes. */
    const val MARGIN_MS = 250L

    data class Policy(
        /** Programme default position and upper clamp for `+` / LIVE (same timeline coordinates as [Player.getCurrentPosition]). */
        val defaultPositionMs: Long,
        /** Earliest seekable anchor (window start) without margin. */
        val lowerBoundRawMs: Long,
        /** Minimum allowed playback position: lowerBound + margin (cannot seek behind this). */
        val minAllowedPositionMs: Long,
        /** Same as [defaultPositionMs] after resolution (forward clamp). */
        val maxAllowedPositionMs: Long,
    ) {
        fun clampPosition(positionMs: Long): Long =
            positionMs.coerceIn(minAllowedPositionMs, maxAllowedPositionMs)
    }

    fun policyFrom(inputs: LiveTimelineInputs): Policy? {
        if (!inputs.isCurrentMediaItemLive || inputs.timeline.isEmpty) return null

        val window = Timeline.Window()
        inputs.timeline.getWindow(inputs.mediaItemIndex, window)

        val edge = LiveEdgeResolver.resolveLiveEdgeMs(inputs)
        val defaultPos = window.defaultPositionMs

        val lowerBoundRaw = computeLowerBoundRaw(window, inputs, edge)

        val minAllowed = lowerBoundRaw + MARGIN_MS

        val forwardCap =
            when {
                defaultPos != C.TIME_UNSET -> defaultPos
                edge != C.TIME_UNSET -> (edge - MARGIN_MS).coerceAtLeast(minAllowed)
                inputs.bufferedPosition != C.TIME_UNSET ->
                    inputs.bufferedPosition.coerceAtLeast(minAllowed)
                else -> minAllowed
            }.coerceAtLeast(minAllowed)

        return Policy(
            defaultPositionMs = forwardCap,
            lowerBoundRawMs = lowerBoundRaw,
            minAllowedPositionMs = minAllowed,
            maxAllowedPositionMs = forwardCap,
        )
    }

    private fun computeLowerBoundRaw(window: Timeline.Window, inputs: LiveTimelineInputs, edge: Long): Long {
        return when {
            window.durationMs != C.TIME_UNSET && edge != C.TIME_UNSET -> {
                (edge - window.durationMs).coerceAtLeast(0L)
            }
            window.durationMs != C.TIME_UNSET && window.defaultPositionMs != C.TIME_UNSET -> {
                (window.defaultPositionMs - window.durationMs).coerceAtLeast(0L)
            }
            else -> {
                val pos = if (inputs.currentPosition != C.TIME_UNSET) inputs.currentPosition else 0L
                val buf = inputs.bufferedPosition
                when {
                    buf != C.TIME_UNSET && buf < pos -> buf
                    else -> (pos - 120_000L).coerceAtLeast(0L)
                }
            }
        }
    }

    fun shouldEnableMinus(currentPosition: Long, policy: Policy): Boolean =
        currentPosition > policy.minAllowedPositionMs

    fun shouldEnablePlus(currentPosition: Long, policy: Policy): Boolean =
        currentPosition < policy.defaultPositionMs - MARGIN_MS

    fun shouldEnableLiveJump(currentPosition: Long, policy: Policy): Boolean =
        shouldEnablePlus(currentPosition, policy)
}
