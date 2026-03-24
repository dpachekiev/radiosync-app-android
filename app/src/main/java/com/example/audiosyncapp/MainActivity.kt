package com.radiosync

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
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
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import kotlin.concurrent.thread

// Modelo de datos para las fuentes
data class AudioSource(val id: String, val name: String, val url: String, val playlistUrl: String, val active: Boolean) {
    override fun toString(): String = name
}

class MainActivity : AppCompatActivity() {

    // Configuración de Sincronización
    private val SERVER_URL: String = "cargomeet.com"
    private val SERVER_IP: String = "35.223.183.63"
    private val SERVER_PORT: Int = 8122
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
    private lateinit var sourceSpinner: Spinner
    private var selectedSourceUrl: String = ""

    // Debug Views
    private lateinit var tvLiveWindow: TextView
    private lateinit var tvDefaultPosition: TextView
    private lateinit var tvPlaybackPosition: TextView
    private lateinit var tvBufferedPosition: TextView
    private lateinit var tvSeekableRange: TextView
    private lateinit var tvVersion: TextView

    private val handler = Handler(Looper.getMainLooper())

    private val updateLiveOffsetRunnable = object : Runnable {
        override fun run() {
            if (player.isPlaying && player.isCurrentMediaItemLive) {
                val liveOffset = player.currentLiveOffset
                if (liveOffset != C.TIME_UNSET) {
                    // Sincronizamos currentDelayMs con la realidad para los botones
                    currentDelayMs = liveOffset
                    updateSyncUI()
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
        tvVersion = findViewById(R.id.tvVersion)

        // Debug Views
        tvLiveWindow = findViewById(R.id.tvLiveWindow)
        tvDefaultPosition = findViewById(R.id.tvDefaultPosition)
        tvPlaybackPosition = findViewById(R.id.tvPlaybackPosition)
        tvBufferedPosition = findViewById(R.id.tvBufferedPosition)
        tvSeekableRange = findViewById(R.id.tvSeekableRange)

        // Mostrar Versión
        tvVersion.text = "Versión: ${BuildConfig.VERSION_NAME}"

        // 2. Cargar Fuentes de Audio desde el Servidor
        fetchSources()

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
            val selectedItem = sourceSpinner.selectedItem
            if (selectedItem is AudioSource) {
                if (player.playbackState == Player.STATE_IDLE || selectedSourceUrl != selectedItem.url) {
                    prepareNewSource(selectedItem.url)
                } else {
                    if (player.isPlaying) player.pause() else player.play()
                }
            } else {
                statusText.text = "Seleccione una fuente"
            }
        }

        // 7. Lógica de Botones de Sincronización
        btnMinus.setOnClickListener {
            if (!player.isCurrentMediaItemLive) return@setOnClickListener
            val liveOffset = player.currentLiveOffset ?: return@setOnClickListener
            val timeline = player.currentTimeline
            if (timeline.isEmpty) return@setOnClickListener
            val window = Timeline.Window()
            timeline.getWindow(player.currentMediaItemIndex, window)
            val maxOffset = window.durationMs.coerceAtLeast(0L)
            val newOffset = (liveOffset + STEP_MS).coerceAtMost(maxOffset - 500L)
            val liveEdgePosition = player.currentPosition + liveOffset
            val seekPosition = (liveEdgePosition - newOffset).coerceIn(0L, window.durationMs)
            player.seekTo(seekPosition)
        }

        btnPlus.setOnClickListener {
            if (!player.isCurrentMediaItemLive) return@setOnClickListener
            val liveOffset = player.currentLiveOffset ?: return@setOnClickListener
            val timeline = player.currentTimeline
            if (timeline.isEmpty) return@setOnClickListener
            val window = Timeline.Window()
            timeline.getWindow(player.currentMediaItemIndex, window)
            val newOffset = (liveOffset - STEP_MS).coerceAtLeast(300L)
            val liveEdgePosition = player.currentPosition + liveOffset
            val seekPosition = (liveEdgePosition - newOffset).coerceIn(0L, window.durationMs)
            player.seekTo(seekPosition)
        }

        updateSyncUI()
    }

    private fun fetchSources() {
        thread {
            val primaryBaseUrl = "https://$SERVER_URL"
            val fallbackBaseUrl = "http://$SERVER_IP:$SERVER_PORT"

            Log.d("MainActivity", "Intentando conectar a: $primaryBaseUrl")
            var success = tryFetch(primaryBaseUrl)
            
            if (!success) {
                Log.w("MainActivity", "Fallo conexión con dominio. Intentando fallback: $fallbackBaseUrl")
                success = tryFetch(fallbackBaseUrl)
            }

            if (!success) {
                runOnUiThread {
                    statusText.text = "Error: No se pudo conectar a ningún servidor"
                }
            }
        }
    }

    private fun tryFetch(baseUrl: String): Boolean {
        return try {
            val url = URL("$baseUrl/api/sources")
            val connection = url.openConnection() as HttpURLConnection
            connection.requestMethod = "GET"
            connection.connectTimeout = 5000
            connection.readTimeout = 5000
            connection.connect()

            if (connection.responseCode == 200) {
                val text = connection.inputStream.bufferedReader().use { it.readText() }
                val json = JSONObject(text)
                val sourcesArray = json.getJSONArray("sources")
                val sources = mutableListOf<AudioSource>()

                for (i in 0 until sourcesArray.length()) {
                    val obj = sourcesArray.getJSONObject(i)
                    val playlistUrl = obj.getString("playlist_url")
                    
                    // Si la playlist_url es relativa, usamos el baseUrl que funcionó
                    val absoluteUrl = if (playlistUrl.startsWith("/")) {
                        "$baseUrl$playlistUrl"
                    } else {
                        playlistUrl
                    }
                    
                    sources.add(
                        AudioSource(
                            id = obj.getString("id"),
                            name = obj.getString("name"),
                            url = absoluteUrl,
                            playlistUrl = playlistUrl,
                            active = obj.getBoolean("active")
                        )
                    )
                    Log.d("TryFetch", "Adding source: $absoluteUrl")
                }

                runOnUiThread {
                    val adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_item, sources)
                    adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
                    sourceSpinner.adapter = adapter
                    statusText.text = "Fuentes cargadas desde: ${URL(baseUrl).host}"
                }
                true
            } else {
                false
            }
        } catch (e: Exception) {
            Log.e("MainActivity", "Error conectando a $baseUrl: ${e.message}")
            false
        }
    }

    private fun updateSyncUI() {
        delayLabel.text = String.format("%.1fs", currentDelayMs / 1000.0)
        btnMinus.isEnabled = currentDelayMs < MAX_DELAY_MS
        btnPlus.isEnabled = currentDelayMs > 500
        btnMinus.alpha = if (btnMinus.isEnabled) 1.0f else 0.5f
        btnPlus.alpha = if (btnPlus.isEnabled) 1.0f else 0.5f
    }

    private fun prepareNewSource(url: String) {
        selectedSourceUrl = url
        currentDelayMs = DEFAULT_DELAY_MS
        updateSyncUI()

        player.stop()
        player.clearMediaItems()

        val mediaItem = MediaItem.Builder()
            .setUri(url)
            .setLiveConfiguration(
                MediaItem.LiveConfiguration.Builder()
                    .setTargetOffsetMs(5000)
                    .setMaxOffsetMs(10000)
                    .setMinOffsetMs(0)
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
        val seekableRange = if (window.isSeekable) "[0, ${window.durationMs}]ms" else "No seekable"
        tvSeekableRange.text = "Rango Seekable: $seekableRange"
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacksAndMessages(null)
        player.release()
    }
}
