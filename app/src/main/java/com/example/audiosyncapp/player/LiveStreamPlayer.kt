package com.example.audiosyncapp.player

import android.content.Context
import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.datasource.DataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource

/**
 * Motor HLS/live único compartido por la app; debe construirse con
 * [com.example.audiosyncapp.data.api.RetrofitClient.createPlayerHttpDataSourceFactory].
 */
class LiveStreamPlayer(
    context: Context,
    dataSourceFactory: DataSource.Factory,
) {
    data class DebugInfo(
        val liveWindow: String,
        val defaultPosition: String,
        val playbackPosition: String,
        val bufferedPosition: String,
        val seekableRange: String,
    )

    private val exoPlayer: ExoPlayer

    init {
        val hlsMediaSourceFactory = HlsMediaSource.Factory(dataSourceFactory)
            .setAllowChunklessPreparation(false)

        exoPlayer = ExoPlayer.Builder(context.applicationContext)
            .setMediaSourceFactory(hlsMediaSourceFactory)
            .build()
    }

    /** Para [androidx.media3.session.MediaSession.Builder]. */
    fun asPlayer(): Player = exoPlayer

    fun addListener(listener: Player.Listener) = exoPlayer.addListener(listener)

    fun removeListener(listener: Player.Listener) = exoPlayer.removeListener(listener)

    fun isPlaying(): Boolean = exoPlayer.isPlaying

    fun playWhenReady(): Boolean = exoPlayer.playWhenReady

    fun playbackState(): Int = exoPlayer.playbackState

    fun isCurrentMediaItemLive(): Boolean = exoPlayer.isCurrentMediaItemLive

    fun currentLiveOffset(): Long = exoPlayer.currentLiveOffset

    fun currentPosition(): Long = exoPlayer.currentPosition

    fun bufferedPosition(): Long = exoPlayer.bufferedPosition

    fun play() = exoPlayer.play()

    fun pause() = exoPlayer.pause()

    fun prepareAndPlay(url: String) {
        exoPlayer.stop()
        exoPlayer.clearMediaItems()
        val mediaItem = MediaItem.Builder()
            .setUri(url)
            .setMimeType(MimeTypes.APPLICATION_M3U8)
            .setLiveConfiguration(
                MediaItem.LiveConfiguration.Builder()
                    .setTargetOffsetMs(5000)
                    .setMinOffsetMs(500)
                    .setMaxOffsetMs(15000)
                    .build(),
            )
            .build()
        exoPlayer.setMediaItem(mediaItem)
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true
    }

    fun getLiveDelayMs(): Long {
        val officialOffset = exoPlayer.currentLiveOffset
        if (officialOffset != C.TIME_UNSET) return officialOffset

        val timeline = exoPlayer.currentTimeline
        if (timeline.isEmpty) return 0L

        val window = Timeline.Window()
        exoPlayer.currentTimeline.getWindow(exoPlayer.currentMediaItemIndex, window)

        return if (window.durationMs != C.TIME_UNSET) {
            (window.durationMs - exoPlayer.currentPosition).coerceAtLeast(0L)
        } else {
            0L
        }
    }

    fun getMeasuredLiveDelayMs(): Long? {
        if (!exoPlayer.isCurrentMediaItemLive) return null
        val edge = resolveLiveEdgeMs()
        if (edge == C.TIME_UNSET) return null
        val pos = exoPlayer.currentPosition
        val posMs = if (pos != C.TIME_UNSET) pos else 0L
        return (edge - posMs).coerceAtLeast(0L)
    }

    fun getResolvedLiveEdgeMs(): Long {
        if (!exoPlayer.isCurrentMediaItemLive) return C.TIME_UNSET
        return resolveLiveEdgeMs()
    }

    private fun resolveLiveEdgeMs(): Long {
        val timeline = exoPlayer.currentTimeline
        if (timeline.isEmpty) return C.TIME_UNSET

        val window = Timeline.Window()
        timeline.getWindow(exoPlayer.currentMediaItemIndex, window)

        if (window.durationMs != C.TIME_UNSET) {
            return window.durationMs.coerceAtLeast(0L)
        }

        Log.w(TAG, "resolveLiveEdge: durationMs TIME_UNSET, usando max(position, buffered)")
        val pos = exoPlayer.currentPosition
        val buf = exoPlayer.bufferedPosition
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

    fun seekToDelay(targetDelayMs: Long) {
        if (!exoPlayer.isCurrentMediaItemLive) {
            Log.d(TAG, "seekToDelay: omitido (no live)")
            return
        }

        val liveEdge = resolveLiveEdgeMs()
        if (liveEdge == C.TIME_UNSET || liveEdge < 0) {
            Log.w(TAG, "seekToDelay: no se pudo resolver live edge")
            return
        }

        val maxDelay = liveEdge.coerceAtLeast(0L)
        val safeDelay = targetDelayMs.coerceIn(0L, maxDelay)
        val targetPosition = (liveEdge - safeDelay).coerceAtLeast(0L)

        if (safeDelay != targetDelayMs) {
            Log.d(TAG, "seekToDelay: clamp delay $targetDelayMs ms -> $safeDelay ms (maxDelay=$maxDelay)")
        }
        Log.d(TAG, "seekToDelay: delay=$safeDelay ms -> pos=$targetPosition (liveEdge=$liveEdge)")
        exoPlayer.seekTo(targetPosition)
    }

    fun statusText(): String {
        return when (exoPlayer.playbackState) {
            Player.STATE_IDLE -> "Detenido"
            Player.STATE_BUFFERING -> "Cargando..."
            Player.STATE_READY -> if (exoPlayer.isPlaying) "Reproduciendo" else "Pausado"
            else -> "..."
        }
    }

    fun getDebugInfo(): DebugInfo? {
        val timeline = exoPlayer.currentTimeline
        if (timeline.isEmpty) return null
        val window = Timeline.Window()
        timeline.getWindow(exoPlayer.currentMediaItemIndex, window)
        return DebugInfo(
            liveWindow = "Live Window: ${window.durationUs / 1_000_000}s",
            defaultPosition = "Default: ${window.defaultPositionMs}ms",
            playbackPosition = "Playback: ${exoPlayer.currentPosition}ms",
            bufferedPosition = "Buffered: ${exoPlayer.bufferedPosition}ms",
            seekableRange = "Seekable: ${if (window.isSeekable) "[0, ${window.durationMs}]ms" else "No"}",
        )
    }

    fun release() = exoPlayer.release()

    companion object {
        private const val TAG = "AudioSync:Player"
    }
}
