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
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer

// Modelo de datos para las fuentes
data class AudioSource(val name: String, val url: String) {
    override fun toString(): String = name
}

class MainActivity : AppCompatActivity() {

    // Configuración de Sincronización
    private var currentDelayMs: Long = 0L
    private val MAX_DELAY_MS: Long = 30000L // 30 segundos máximo
    private val STEP_MS: Long = 500L        // Saltos de 0.5 segundos

    private lateinit var player: ExoPlayer
    private lateinit var statusText: TextView
    private lateinit var btnPlay: Button
    private lateinit var btnMinus: Button
    private lateinit var btnPlus: Button
    private lateinit var delayLabel: TextView
    private lateinit var sourceSpinner: Spinner
    private var selectedSourceUrl: String = ""

    private val handler = Handler(Looper.getMainLooper())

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

        // 2. Configurar Fuentes de Audio
        val sources = listOf(
            AudioSource("Prueba (MP3)", "https://www.soundhelix.com/examples/mp3/SoundHelix-Song-1.mp3"),
            AudioSource("La Red AM 910", "https://playerservices.streamtheworld.com/api/livestream-redirect/LA_RED_AM910AAC.aac"),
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
            override fun onPlaybackStateChanged(state: Int) { updateStatus() }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                updateStatus()
                btnPlay.text = if (isPlaying) "PAUSE" else "PLAY"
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
        currentDelayMs = 0L // Al cambiar de fuente, volvemos al tiempo real
        updateSyncUI()

        player.stop()
        player.clearMediaItems()

        val mediaItem = MediaItem.fromUri(url)
        player.setMediaItem(mediaItem)
        player.playWhenReady = true
        player.prepare()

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

    private fun applyDelay(delayMs: Long) {
        handler.removeCallbacksAndMessages(null) // Limpiar ejecuciones pendientes

        if (delayMs == 0L) {
            prepareNewSource(selectedSourceUrl)
            return
        }

        if (player.isCurrentMediaItemSeekable && player.contentDuration > delayMs) {
            val targetPosition = player.contentDuration - delayMs
            player.seekTo(targetPosition.coerceAtLeast(0))
            statusText.text = "Sincronizado a -${delayMs/1000.0}s"
        } else {
            // Técnica de pausa programada para streams que no permiten seek
            player.stop()
            player.clearMediaItems()
            statusText.text = "Sincronizando (${delayMs / 1000.0}s)..."

            val mediaItem = MediaItem.fromUri(selectedSourceUrl)
            player.setMediaItem(mediaItem)

            handler.postDelayed({
                player.prepare()
                player.play()
            }, delayMs)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacksAndMessages(null)
        player.release()
    }
}