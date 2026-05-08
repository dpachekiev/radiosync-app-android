package com.example.audiosyncapp.ui.playback

import androidx.media3.common.Player
import com.example.audiosyncapp.playback.LiveTimelineSnapshot
import com.example.audiosyncapp.playback.PlaybackPhase

/**
 * Maps playback/domain types to user-visible strings (replace with string resources when migrating UI).
 */
object PlaybackUiMapper {

    /** For notification / lightweight UI that only sees raw Media3 state. */
    fun phaseFromPlayerState(playbackState: Int, isPlaying: Boolean): PlaybackPhase =
        when (playbackState) {
            Player.STATE_IDLE -> PlaybackPhase.Idle
            Player.STATE_BUFFERING -> PlaybackPhase.Buffering
            Player.STATE_READY ->
                if (isPlaying) PlaybackPhase.Playing else PlaybackPhase.Paused
            Player.STATE_ENDED -> PlaybackPhase.Idle
            else -> PlaybackPhase.Idle
        }

    fun statusLabel(phase: PlaybackPhase): String =
        when (phase) {
            PlaybackPhase.Idle -> "Detenido"
            PlaybackPhase.Buffering -> "Cargando..."
            PlaybackPhase.Playing -> "Reproduciendo"
            PlaybackPhase.Paused -> "Pausado"
            is PlaybackPhase.Error -> phase.message.ifBlank { "Error de reproducción" }
        }

    fun playButtonLabel(isPlaying: Boolean): String = if (isPlaying) "PAUSE" else "PLAY"

    fun notificationContentText(phase: PlaybackPhase): String = statusLabel(phase)

    fun formatDebugLines(snapshot: LiveTimelineSnapshot): DebugLines =
        DebugLines(
            liveWindow = "Live Window: ${snapshot.liveWindowDurationSec}s",
            defaultPosition = "Default: ${snapshot.defaultPositionMs}ms",
            playbackPosition = "Playback: ${snapshot.playbackPositionMs}ms",
            bufferedPosition = "Buffered: ${snapshot.bufferedPositionMs}ms",
            seekableRange = "Seekable: " +
                if (snapshot.isSeekable && snapshot.durationMs >= 0) {
                    "[0, ${snapshot.durationMs}]ms"
                } else {
                    "No"
                },
        )

    data class DebugLines(
        val liveWindow: String,
        val defaultPosition: String,
        val playbackPosition: String,
        val bufferedPosition: String,
        val seekableRange: String,
    )
}
