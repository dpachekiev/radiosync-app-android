package com.example.audiosyncapp.player

import android.content.Context
import android.util.Log
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.datasource.DataSource
import androidx.media3.exoplayer.DefaultLivePlaybackSpeedControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
import com.example.audiosyncapp.playback.LiveStreamConfig
import com.example.audiosyncapp.playback.LiveTimelineInputs
import com.example.audiosyncapp.playback.LiveTimelineSnapshot

/**
 * Thin ExoPlayer + HLS wrapper; no live-edge policy or UI strings.
 * Construct with [com.example.audiosyncapp.data.api.RetrofitClient.createPlayerHttpDataSourceFactory].
 */
class HlsExoEngine(
    context: Context,
    dataSourceFactory: DataSource.Factory,
) {
    private val exoPlayer: ExoPlayer

    init {
        val hlsMediaSourceFactory = HlsMediaSource.Factory(dataSourceFactory)
            .setAllowChunklessPreparation(false)

        // Force speed to stay at 1.0x by configuring the speed control.
        val livePlaybackSpeedControl = DefaultLivePlaybackSpeedControl.Builder()
            .setFallbackMinPlaybackSpeed(1.0f)
            .setFallbackMaxPlaybackSpeed(1.0f)
            .build()

        exoPlayer = ExoPlayer.Builder(context.applicationContext)
            .setMediaSourceFactory(hlsMediaSourceFactory)
            .setLivePlaybackSpeedControl(livePlaybackSpeedControl)
            .build()

        // Guarantee starting speed is 1.0x
        exoPlayer.playbackParameters = PlaybackParameters(1.0f)

        exoPlayer.addListener(object : Player.Listener {
            override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
                Log.d("HlsExoEngine", "onPlaybackParametersChanged: speed=${playbackParameters.speed}")
                // If something else tries to change the speed, we log it.
                // With the current config, ExoPlayer shouldn't deviate from 1.0x.
            }
        })
    }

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

    fun seekTo(positionMs: Long) = exoPlayer.seekTo(positionMs)

    fun prepareAndPlay(url: String, config: LiveStreamConfig = LiveStreamConfig.Default) {
        exoPlayer.stop()
        exoPlayer.clearMediaItems()
        val mediaItem = MediaItem.Builder()
            .setUri(url)
            .setMimeType(MimeTypes.APPLICATION_M3U8)
            .setLiveConfiguration(
                MediaItem.LiveConfiguration.Builder()
                    .setTargetOffsetMs(config.targetOffsetMs)
                    .setMinOffsetMs(config.minOffsetMs)
                    .setMaxOffsetMs(config.maxOffsetMs)
                    // Lockdown playback speed within the MediaItem configuration as well.
                    .setMinPlaybackSpeed(1.0f)
                    .setMaxPlaybackSpeed(1.0f)
                    .build(),
            )
            .build()
        exoPlayer.setMediaItem(mediaItem)
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true
    }

    fun liveTimelineInputs(): LiveTimelineInputs =
        LiveTimelineInputs(
            isCurrentMediaItemLive = exoPlayer.isCurrentMediaItemLive,
            timeline = exoPlayer.currentTimeline,
            mediaItemIndex = exoPlayer.currentMediaItemIndex,
            currentPosition = exoPlayer.currentPosition,
            bufferedPosition = exoPlayer.bufferedPosition,
            currentLiveOffset = exoPlayer.currentLiveOffset,
        )

    fun timelineSnapshot(): LiveTimelineSnapshot? {
        val timeline = exoPlayer.currentTimeline
        if (timeline.isEmpty) return null
        val window = Timeline.Window()
        timeline.getWindow(exoPlayer.currentMediaItemIndex, window)
        return LiveTimelineSnapshot(
            liveWindowDurationSec = window.durationUs / 1_000_000,
            defaultPositionMs = window.defaultPositionMs,
            playbackPositionMs = exoPlayer.currentPosition,
            bufferedPositionMs = exoPlayer.bufferedPosition,
            durationMs = window.durationMs,
            isSeekable = window.isSeekable,
        )
    }

    fun release() = exoPlayer.release()
}
