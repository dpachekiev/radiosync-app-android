package com.example.audiosyncapp.player

import android.content.Context
import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
import com.radiosync.BuildConfig

class PlayerController(
    context: Context,
    accessToken: String?
) {
    data class DebugInfo(
        val liveWindow: String,
        val defaultPosition: String,
        val playbackPosition: String,
        val bufferedPosition: String,
        val seekableRange: String
    )

    private val player: ExoPlayer

    init {
        val httpDataSourceFactory = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setUserAgent("AudioSyncApp/${BuildConfig.VERSION_NAME}")

        if (accessToken != null) {
            httpDataSourceFactory.setDefaultRequestProperties(
                mapOf("Authorization" to "Bearer $accessToken")
            )
        }

        val hlsMediaSourceFactory = HlsMediaSource.Factory(httpDataSourceFactory)
            .setAllowChunklessPreparation(false)

        player = ExoPlayer.Builder(context)
            .setMediaSourceFactory(hlsMediaSourceFactory)
            .build()
    }

    fun addListener(listener: Player.Listener) = player.addListener(listener)

    fun removeListener(listener: Player.Listener) = player.removeListener(listener)

    fun isPlaying(): Boolean = player.isPlaying

    fun playWhenReady(): Boolean = player.playWhenReady

    fun playbackState(): Int = player.playbackState

    fun isCurrentMediaItemLive(): Boolean = player.isCurrentMediaItemLive

    fun currentLiveOffset(): Long = player.currentLiveOffset

    fun currentTimeline(): Timeline = player.currentTimeline

    fun currentPosition(): Long = player.currentPosition

    fun bufferedPosition(): Long = player.bufferedPosition

    fun currentMediaItemIndex(): Int = player.currentMediaItemIndex

    fun play() = player.play()

    fun pause() = player.pause()

    fun seekToDefaultPosition() = player.seekToDefaultPosition()

    fun seekTo(positionMs: Long) = player.seekTo(positionMs)

    fun prepareAndPlay(url: String) {
        player.stop()
        player.clearMediaItems()
        val mediaItem = MediaItem.Builder()
            .setUri(url)
            .setMimeType(MimeTypes.APPLICATION_M3U8)
            .setLiveConfiguration(
                MediaItem.LiveConfiguration.Builder()
                    .setTargetOffsetMs(8000)
                    .setMinOffsetMs(1000)
                    .setMaxOffsetMs(20000)
                    .build()
            )
            .build()
        player.setMediaItem(mediaItem)
        player.prepare()
        player.playWhenReady = true
    }

    fun seekWithOffset(offsetMs: Long) {
        if (!player.isCurrentMediaItemLive) {
            logSeek("skip not live")
            return
        }
        val liveOffset = player.currentLiveOffset
        if (liveOffset == C.TIME_UNSET) {
            logSeek("skip liveOffset TIME_UNSET")
            return
        }
        val timeline = player.currentTimeline
        if (timeline.isEmpty) {
            logSeek("skip empty timeline")
            return
        }

        val window = Timeline.Window()
        timeline.getWindow(player.currentMediaItemIndex, window)
        val durationMs = window.durationMs

        val newOffset = (liveOffset + offsetMs).coerceIn(MIN_LIVE_OFFSET_MS, MAX_LIVE_OFFSET_MS)
        val delta = newOffset - liveOffset
        val rawTarget = player.currentPosition - delta
        val maxSeek = seekUpperBoundMs(durationMs)
        val targetPosition = clampSeekTarget(rawTarget, maxSeek)

        logSeek(
            "durationMs=$durationMs currentLiveOffset=$liveOffset newOffset=$newOffset " +
                "currentPosition=${player.currentPosition} delta=$delta rawTarget=$rawTarget " +
                "targetPosition=$targetPosition buffered=${player.bufferedPosition} " +
                "defaultPositionMs=${window.defaultPositionMs} seekUpperBound=$maxSeek"
        )

        player.seekTo(targetPosition)
    }

    private fun seekUpperBoundMs(durationMs: Long): Long =
        when {
            durationMs != C.TIME_UNSET && durationMs > 0 -> durationMs
            else -> player.bufferedPosition.coerceAtLeast(player.currentPosition)
        }

    private fun clampSeekTarget(rawTarget: Long, maxSeek: Long): Long {
        val minSeek = 0L
        return if (maxSeek >= minSeek) rawTarget.coerceIn(minSeek, maxSeek) else rawTarget
    }

    private fun logSeek(message: String) {
        if (BuildConfig.DEBUG) Log.d(TAG, "seekWithOffset: $message")
    }

    fun statusText(): String {
        return when (player.playbackState) {
            Player.STATE_IDLE -> "Detenido"
            Player.STATE_BUFFERING -> "Cargando..."
            Player.STATE_READY -> if (player.isPlaying) "Reproduciendo" else "Pausado"
            else -> "..."
        }
    }

    fun getDebugInfo(): DebugInfo? {
        val timeline = player.currentTimeline
        if (timeline.isEmpty) return null
        val window = Timeline.Window()
        timeline.getWindow(player.currentMediaItemIndex, window)
        return DebugInfo(
            liveWindow = "Live Window: ${window.durationUs / 1_000_000}s",
            defaultPosition = "Default: ${window.defaultPositionMs}ms",
            playbackPosition = "Playback: ${player.currentPosition}ms",
            bufferedPosition = "Buffered: ${player.bufferedPosition}ms",
            seekableRange = "Seekable: ${if (window.isSeekable) "[0, ${window.durationMs}]ms" else "No"}"
        )
    }

    fun release() = player.release()

    companion object {
        private const val TAG = "AudioSync:Player"
        /** Alineado con MainActivity (umbrales ± / maxDelayMs). */
        private const val MIN_LIVE_OFFSET_MS = 500L
        private const val MAX_LIVE_OFFSET_MS = 10_000L
    }
}
