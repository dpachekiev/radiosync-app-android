package com.example.audiosyncapp

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.Spinner
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.exoplayer.ExoPlayer

// Modelo de datos para las fuentes
data class AudioSource(val name: String, val url: String) {
    override fun toString(): String = name
}

class MainActivity : AppCompatActivity() {

    // Configuración de Sincronización
    private val SERVER_IP: String = "192.168.242.178" // IP PC en rlink
    // private val SERVER_IP: String = "10.0.2.2" // LocalHost
    //private val SERVER_IP: String = "192.168.242.178" // IP PC en Coqui
    private val DEFAULT_DELAY_MS: Long = 5000L
    private val MAX_DELAY_MS: Long = 10000L
    private val STEP_MS: Long = 500L
    private var currentDelayMs: Long = DEFAULT_DELAY_MS

    private lateinit var player: ExoPlayer
    private lateinit var statusText: TextView
    private lateinit var btnPlay: Button
    private lateinit var btnMinus: Button
    private lateinit var btnPlus: Button
    private lateinit var delayLabel: TextView
    private lateinit var delayLabel1: TextView
    private lateinit var sourceSpinner: Spinner
    private var selectedSourceUrl: String = ""

    // Debug Views
    private lateinit var tvLiveWindow: TextView
    private lateinit var tvDefaultPosition: TextView
    private lateinit var tvPlaybackPosition: TextView
    private lateinit var tvBufferedPosition: TextView
    private lateinit var tvSeekableRange: TextView

    private val handler = Handler(Looper.getMainLooper())

    private val updateLiveOffsetRunnable = object : Runnable {
        override fun run() {
            if (player.isPlaying && player.isCurrentMediaItemLive) {
                val liveOffset = player.currentLiveOffset
                if (liveOffset != C.TIME_UNSET) {
                    delayLabel1.text = String.format("%.1fs", liveOffset / 1000.0)
                    // Sincronizamos currentDelayMs con la realidad para los botones
                    currentDelayMs = liveOffset
                    updateSyncUI()
                } else {
                    delayLabel1.text = "..."
                }
                updateDebugInfo()
            }
            handler.postDelayed(this, 1000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        // 1. Inicializar vistas
        statusText = findViewById(R.id.statusText)
        btnPlay = findViewById(R.id.btnPlayPause)
        sourceSpinner = findViewById(R.id.sourceSpinner)
        btnMinus = findViewById(R.id.btnMinus)
        btnPlus = findViewById(R.id.btnPlus)
        delayLabel = findViewById(R.id.delayLabel)
        delayLabel1 = findViewById(R.id.delayLabel1)

        // Debug Views
        tvLiveWindow = findViewById(R.id.tvLiveWindow)
        tvDefaultPosition = findViewById(R.id.tvDefaultPosition)
        tvPlaybackPosition = findViewById(R.id.tvPlaybackPosition)
        tvBufferedPosition = findViewById(R.id.tvBufferedPosition)
        tvSeekableRange = findViewById(R.id.tvSeekableRange)

        // 2. Configurar Fuentes de Audio
        val sources = listOf(
            AudioSource("Prueba (MP3)", "https://www.soundhelix.com/examples/mp3/SoundHelix-Song-1.mp3"),
            AudioSource("La Red AM 910 local", "http://10.0.2.2:8000/streams/radio1/index.m3u8"),
            AudioSource("La Red AM 910 red", "http://$SERVER_IP:8000/streams/radio1/index.m3u8"),
            AudioSource("Mitre AM 790", "http://$SERVER_IP:8000/streams/radio2/index.m3u8"),
            AudioSource("Continental AM 590", "http://$SERVER_IP:8000/streams/radio3/index.m3u8")
        )

        val adapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, sources)
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        sourceSpinner.adapter = adapter

        // 3. Inicializar Player
        player = ExoPlayer.Builder(this).build()

        // 4. Listener de Estados y Errores
        player.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) { updateStatus() }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                updateStatus()
                btnPlay.text = if (isPlaying) "PAUSE" else "PLAY"

                if (isPlaying) {
                    handler.post(updateLiveOffsetRunnable)
                } else {
                    handler.removeCallbacks(updateLiveOffsetRunnable)
                    delayLabel1.text = "0.0s"
                }
            }

            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                statusText.text = "Error: ${error.errorCodeName}"
                btnPlay.text = "REINTENTAR"
            }
        })

        // 5. Listener del Spinner
        sourceSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                val selectedSource = sourceSpinner.selectedItem as AudioSource
                if (selectedSourceUrl.isNotEmpty() && selectedSourceUrl != selectedSource.url) {
                    prepareNewSource(selectedSource.url)
                }
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        // 6. Lógica del Botón Play
        btnPlay.setOnClickListener {
            val selectedSource = sourceSpinner.selectedItem as AudioSource
            if (player.playbackState == Player.STATE_IDLE || selectedSourceUrl != selectedSource.url) {
                prepareNewSource(selectedSource.url)
            } else {
                if (player.isPlaying) player.pause() else player.play()
            }
        }

        // 7. Lógica de Botones de Sincronización (Movimiento relativo)
        /*
        btnMinus.setOnClickListener {
            // Atrasar: Mueve la posición de reproducción hacia atrás
            if (player.isCurrentMediaItemLive) {
                player.seekTo(player.currentPosition - STEP_MS)
                statusText.text = "Atrasando 0.5s..."
            }
        }
        */

        btnMinus.setOnClickListener {

            if (!player.isCurrentMediaItemLive) return@setOnClickListener

            val liveOffset = player.currentLiveOffset ?: return@setOnClickListener

            // Obtener ventana real del timeline
            val timeline = player.currentTimeline
            if (timeline.isEmpty) return@setOnClickListener

            val window = androidx.media3.common.Timeline.Window()
            timeline.getWindow(player.currentMediaItemIndex, window)

            val maxOffset = window.durationMs.coerceAtLeast(0L)

            // Nuevo offset (más atrás)
            val newOffset = (liveOffset + STEP_MS)
                .coerceAtMost(maxOffset - 500L)

            // Calcular live edge real
            val liveEdgePosition = player.currentPosition + liveOffset

            // Posición segura dentro de ventana
            val seekPosition = (liveEdgePosition - newOffset)
                .coerceIn(0L, window.durationMs)

            player.seekTo(seekPosition)
        }

        /*
        btnPlus.setOnClickListener {
            // Adelantar: Mueve la posición de reproducción hacia adelante
            if (player.isCurrentMediaItemLive) {
                player.seekTo(player.currentPosition + STEP_MS)
                statusText.text = "Adelantando 0.5s..."
            }
        }
        */

        btnPlus.setOnClickListener {

            if (!player.isCurrentMediaItemLive) return@setOnClickListener

            val liveOffset = player.currentLiveOffset ?: return@setOnClickListener

            val timeline = player.currentTimeline
            if (timeline.isEmpty) return@setOnClickListener

            val window = androidx.media3.common.Timeline.Window()
            timeline.getWindow(player.currentMediaItemIndex, window)

            // Nuevo offset (más cerca del vivo)
            val newOffset = (liveOffset - STEP_MS)
                .coerceAtLeast(300L)   // margen mínimo para no pegarse al live edge

            val liveEdgePosition = player.currentPosition + liveOffset

            val seekPosition = (liveEdgePosition - newOffset)
                .coerceIn(0L, window.durationMs)

            player.seekTo(seekPosition)
        }

        updateSyncUI()
    }

    private fun updateSyncUI() {
        delayLabel.text = String.format("%.1fs", currentDelayMs / 1000.0)

        // Límites visuales basados en la ventana de 10s
        btnMinus.isEnabled = currentDelayMs < MAX_DELAY_MS
        btnPlus.isEnabled = currentDelayMs > 500 // Evitar saltar más allá del live edge
        
        btnMinus.alpha = if (btnMinus.isEnabled) 1.0f else 0.5f
        btnPlus.alpha = if (btnPlus.isEnabled) 1.0f else 0.5f
    }

    private fun prepareNewSource(url: String) {
        selectedSourceUrl = url
        currentDelayMs = DEFAULT_DELAY_MS
        updateSyncUI()

        player.stop()
        player.clearMediaItems()

        // Configuramos el MediaItem con una ventana de 10s y objetivo de 5s
        val mediaItem = MediaItem.Builder()
            .setUri(url)
            .setLiveConfiguration(
                MediaItem.LiveConfiguration.Builder()
                    .setTargetOffsetMs(5000) // Target inicial: 5s
                    .setMaxOffsetMs(10000)   // Ventana máxima: 10s
                    .setMinOffsetMs(0)       // Borde en vivo: 0s
                    .build()
            )
            .build()

        player.setMediaItem(mediaItem)
        player.prepare()
        player.playWhenReady = true
        
        statusText.text = "Iniciando ventana de 10s..."
    }

    private fun updateStatus() {
        val state = player.playbackState
        statusText.text = when (state) {
            Player.STATE_IDLE -> "Estado: Detenido"
            Player.STATE_BUFFERING -> "Estado: Cargando..."
            Player.STATE_READY -> if (player.isPlaying) "Estado: Reproduciendo" else "Estado: Pausado"
            else -> "Estado: Desconocido"
        }
    }

    private fun updateDebugInfo() {
        if (player.currentTimeline.isEmpty) return

        val window = Timeline.Window()
        player.currentTimeline.getWindow(player.currentMediaItemIndex, window)

        tvLiveWindow.text = String.format("Live Window: %.1fs", window.durationUs / 1_000_000.0)
        tvDefaultPosition.text = String.format("Posición Default: %dms", window.defaultPositionMs)
        tvPlaybackPosition.text = String.format("Posición Playback: %dms", player.currentPosition)
        tvBufferedPosition.text = String.format("Posición Buffered: %dms", player.bufferedPosition)

        val seekableRange = if (window.isSeekable) {
            val start = 0
            val end = window.durationMs
            String.format("[%d, %d]ms", start, end)
        } else {
            "No seekable"
        }
        tvSeekableRange.text = "Rango Seekable: $seekableRange"
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacksAndMessages(null)
        player.release()
    }
}
