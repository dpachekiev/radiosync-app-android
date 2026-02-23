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
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.common.Timeline

// Modelo de datos para las fuentes
data class AudioSource(val name: String, val url: String) {
    override fun toString(): String = name
}

class MainActivity : AppCompatActivity() {

    // Configuración de Sincronización
    private var currentDelayMs: Long = 0L
    private val MAX_DELAY_MS: Long = 30000L // 30 segundos máximo
    private val STEP_MS: Long = 500L        // Saltos de 0.5 segundos

    private val DEFAULT_DELAY_MS: Long = 5000L // 5 segundos

    private lateinit var player: ExoPlayer
    private lateinit var statusText: TextView
    private lateinit var btnPlay: Button
    private lateinit var btnMinus: Button
    private lateinit var btnPlus: Button
    private lateinit var delayLabel: TextView
    private lateinit var delayLabel1: TextView
    private lateinit var sourceSpinner: Spinner
    private var selectedSourceUrl: String = ""

    private var liveEdgeAvailable = false
    private var targetDelayMs = 4500L   // o el valor que elijas

    private val handler = Handler(Looper.getMainLooper())

    private val updateLiveOffsetRunnable = object : Runnable {
        override fun run() {
            if (player.isPlaying && player.isCurrentMediaItemLive) {
                val liveOffset = player.currentLiveOffset
                if (liveOffset != C.TIME_UNSET) {
                    delayLabel1.text = String.format("%.1fs", liveOffset / 1000.0)
                } else {
                    delayLabel1.text = "..."
                }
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

        // 2. Configurar Fuentes de Audio
        val sources = listOf(
            AudioSource("Prueba (MP3)", "https://www.soundhelix.com/examples/mp3/SoundHelix-Song-1.mp3"),
            AudioSource("La Red AM 910", "http://10.0.2.2:8000/streams/radio1/index.m3u8"),
            AudioSource("Mitre AM 790", "https://playerservices.streamtheworld.com/api/livestream-redirect/AM790_56AAC.aac"),
            AudioSource("Continental AM 590", "https://radio.garden/api/ara/content/listen/tiyNem2X/channel.mp3?1770490907342")
        )

        val adapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, sources)
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        sourceSpinner.adapter = adapter

        // 3. Inicializar Player
        player = ExoPlayer.Builder(this).build()

        // 4. Listener de Estados y Errores
        player.addListener(object : Player.Listener {

            override fun onPlaybackStateChanged(state: Int) {
                updateStatus()
                checkLiveEdge()   // 👈 importante
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                updateStatus()
                btnPlay.text = if (isPlaying) "PAUSE" else "PLAY"

                if (isPlaying) {
                    handler.post(updateLiveOffsetRunnable)
                    checkLiveEdge()   // 👈 importante
                } else {
                    handler.removeCallbacks(updateLiveOffsetRunnable)
                    delayLabel1.text = "0.0s"
                    liveEdgeAvailable = false   // 👈 reset al pausar
                }
            }

            override fun onEvents(player: Player, events: Player.Events) {
                if (
                    events.contains(Player.EVENT_TIMELINE_CHANGED) ||
                    events.contains(Player.EVENT_POSITION_DISCONTINUITY)
                ) {
                    checkLiveEdge()   // 👈 clave
                }
            }

            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                statusText.text = "Error: ${error.errorCodeName}"
                btnPlay.text = "REINTENTAR"
                liveEdgeAvailable = false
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

        // 7. Lógica de Botones de Sincronización
        btnMinus.setOnClickListener {
            if (currentDelayMs < MAX_DELAY_MS) {
                currentDelayMs += STEP_MS
                applyDelay(currentDelayMs)
                updateSyncUI()
            }
        }

        btnPlus.setOnClickListener {
            if (currentDelayMs > 0) {
                currentDelayMs -= STEP_MS
                applyDelay(currentDelayMs)
                updateSyncUI()
            }
        }

        updateSyncUI() // Estado inicial de los botones
    }

    // Actualiza el texto del delay y habilita/deshabilita botones según límites
    private fun updateSyncUI() {
        delayLabel.text = "${currentDelayMs / 1000.0}s"

        // Botón "-" (Atrasar): Se deshabilita si llegamos al máximo
        btnMinus.isEnabled = currentDelayMs < MAX_DELAY_MS
        btnMinus.alpha = if (btnMinus.isEnabled) 1.0f else 0.5f

        // Botón "+" (Adelantar): Se deshabilita si estamos en tiempo real (0s)
        btnPlus.isEnabled = currentDelayMs > 0
        btnPlus.alpha = if (btnPlus.isEnabled) 1.0f else 0.5f
    }

    private fun prepareNewSource(url: String) {
        selectedSourceUrl = url
        currentDelayMs = DEFAULT_DELAY_MS // Al cambiar de fuente, se carga el delay por default
        updateSyncUI()

        player.stop()
        player.clearMediaItems()

        val mediaItem = MediaItem.fromUri(url)
        player.setMediaItem(mediaItem)
        player.playWhenReady = true
        player.prepare()
        applyDelay(currentDelayMs)

        statusText.text = "Cargando..."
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

    private fun checkLiveEdge() {
        if (liveEdgeAvailable) return
        if (!player.isCurrentMediaItemLive) return
        if (player.playbackState != Player.STATE_READY) return

        val offset = player.currentLiveOffset
        if (offset == null || offset == C.TIME_UNSET) return

        // 🎉 LIVE-EDGE DETECTADO
        liveEdgeAvailable = true

        delayLabel1.text = "Live edge listo (${offset / 1000.0}s)"

        // Aplicar automáticamente el delay deseado
        applyDelay(targetDelayMs)
    }


    private fun applyDelay(delayMs: Long) {
        currentDelayMs = delayMs

        if (player.isCurrentMediaItemLive) {

            val liveOffset = player.currentLiveOffset ?: return

            val adjustment = delayMs - liveOffset

            val newPosition = player.currentPosition - adjustment

            player.seekTo(newPosition)

            statusText.text = "Delay fijo: ${delayMs / 1000.0}s"
        } else {
            statusText.text = "Stream no live"
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacksAndMessages(null)
        player.release()
    }
}
