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
 * El [dataSourceFactory] DEBE provenir de `RetrofitClient.createPlayerHttpDataSourceFactory(...)`
 * para que el player herede el flujo de auth (token dinámico + refresh en 401) de OkHttp. No
 * inyectar tokens estáticos aquí.
 */
class PlayerController(
    context: Context,
    dataSourceFactory: DataSource.Factory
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
        val hlsMediaSourceFactory = HlsMediaSource.Factory(dataSourceFactory)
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

    fun currentPosition(): Long = player.currentPosition

    fun bufferedPosition(): Long = player.bufferedPosition

    fun play() = player.play()

    fun pause() = player.pause()

    fun prepareAndPlay(url: String) {
        player.stop()
        player.clearMediaItems()
        val mediaItem = MediaItem.Builder()
            .setUri(url)
            .setMimeType(MimeTypes.APPLICATION_M3U8)
            .setLiveConfiguration(
                MediaItem.LiveConfiguration.Builder()
                    .setTargetOffsetMs(5000)
                    .setMinOffsetMs(500)
                    .setMaxOffsetMs(15000)
                    .build()
            )
            .build()
        player.setMediaItem(mediaItem)
        player.prepare()
        player.playWhenReady = true
    }

    /**
     * Estimación del retraso respecto al live para **logs y diagnóstico** (incluye
     * [Player.getCurrentLiveOffset] cuando está definido). No sustituye a [getMeasuredLiveDelayMs]
     * para reconciliar la UI con [seekToDelay], porque puede usar una definición distinta del borde.
     */
    fun getLiveDelayMs(): Long {
        val officialOffset = player.currentLiveOffset
        if (officialOffset != C.TIME_UNSET) return officialOffset

        val timeline = player.currentTimeline
        if (timeline.isEmpty) return 0L
        
        val window = Timeline.Window()
        player.currentTimeline.getWindow(player.currentMediaItemIndex, window)
        
        return if (window.durationMs != C.TIME_UNSET) {
            (window.durationMs - player.currentPosition).coerceAtLeast(0L)
        } else {
            0L
        }
    }

    /**
     * Retraso real como `(liveEdge - currentPosition)` usando el mismo [resolveLiveEdgeMs] que
     * [seekToDelay]. Pensado para **muestreos puntuales** (p. ej. al reanudar), no como bucle que
     * gobierne la UI. `null` si no hay borde resoluble.
     */
    fun getMeasuredLiveDelayMs(): Long? {
        if (!player.isCurrentMediaItemLive) return null
        val edge = resolveLiveEdgeMs()
        if (edge == C.TIME_UNSET) return null
        val pos = player.currentPosition
        val posMs = if (pos != C.TIME_UNSET) pos else 0L
        return (edge - posMs).coerceAtLeast(0L)
    }

    /**
     * Resuelve el live edge en ms con la misma lógica que [seekToDelay]. Para logging / diagnóstico.
     */
    fun getResolvedLiveEdgeMs(): Long {
        if (!player.isCurrentMediaItemLive) return C.TIME_UNSET
        return resolveLiveEdgeMs()
    }

    /**
     * Orden: `window.durationMs` si está definido; si no, `max(position, buffered)` (evita usar solo
     * buffered cuando no representa bien el borde).
     */
    private fun resolveLiveEdgeMs(): Long {
        val timeline = player.currentTimeline
        if (timeline.isEmpty) return C.TIME_UNSET

        val window = Timeline.Window()
        timeline.getWindow(player.currentMediaItemIndex, window)

        if (window.durationMs != C.TIME_UNSET) {
            return window.durationMs.coerceAtLeast(0L)
        }

        Log.w(TAG, "resolveLiveEdge: durationMs TIME_UNSET, usando max(position, buffered)")
        val pos = player.currentPosition
        val buf = player.bufferedPosition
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
        if (!player.isCurrentMediaItemLive) {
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
        player.seekTo(targetPosition)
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
    }
}
