package com.example.audiosyncapp

import android.content.Intent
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
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
import com.example.audiosyncapp.data.api.ApiConfig
import com.example.audiosyncapp.data.api.RetrofitClient
import com.example.audiosyncapp.data.local.TokenManager
import com.example.audiosyncapp.data.model.AudioSourceResponse
import com.example.audiosyncapp.data.repository.AuthRepository
import com.example.audiosyncapp.ui.auth.OtpActivity
import com.radiosync.BuildConfig
import com.radiosync.R
import kotlinx.coroutines.launch

// Modelo de datos para las fuentes
data class AudioSource(val id: String, val name: String, val url: String, val playlistUrl: String, val active: Boolean) {
    override fun toString(): String = name
}

class MainActivity : AppCompatActivity() {

    private val TAG = "AudioSync"

    // Configuración de Sincronización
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

    private lateinit var tokenManager: TokenManager
    private lateinit var repository: AuthRepository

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

        tokenManager = TokenManager(this)
        val apiService = RetrofitClient.createAuthenticatedService(tokenManager)
        repository = AuthRepository(apiService, tokenManager)

        statusText = findViewById(R.id.statusText)
        btnPlay = findViewById(R.id.btnPlayPause)
        sourceSpinner = findViewById(R.id.sourceSpinner)
        btnMinus = findViewById(R.id.btnMinus)
        btnPlus = findViewById(R.id.btnPlus)
        delayLabel = findViewById(R.id.delayLabel)
        tvVersion = findViewById(R.id.tvVersion)

        tvLiveWindow = findViewById(R.id.tvLiveWindow)
        tvDefaultPosition = findViewById(R.id.tvDefaultPosition)
        tvPlaybackPosition = findViewById(R.id.tvPlaybackPosition)
        tvBufferedPosition = findViewById(R.id.tvBufferedPosition)
        tvSeekableRange = findViewById(R.id.tvSeekableRange)

        tvVersion.text = "Versión: ${BuildConfig.VERSION_NAME}"

        refreshSourcesAndPlay(playFirst = false)

        // 3. Inicializar Player con soporte para Headers de Autenticación
        val accessToken = tokenManager.getAccessToken()
        val httpDataSourceFactory = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
        
        if (accessToken != null) {
            httpDataSourceFactory.setDefaultRequestProperties(mapOf("Authorization" to "Bearer $accessToken"))
            Log.d(TAG, "ExoPlayer inicializado con Token de acceso")
        } else {
            Log.w(TAG, "ExoPlayer inicializado SIN Token de acceso")
        }

        val hlsMediaSourceFactory = HlsMediaSource.Factory(httpDataSourceFactory)

        player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(hlsMediaSourceFactory)
            .build()

        player.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) { 
                Log.d(TAG, "Player State Changed: $state")
                updateStatus() 
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                updateStatus()
                btnPlay.text = if (isPlaying) "PAUSE" else "PLAY"
                if (isPlaying) handler.post(updateLiveOffsetRunnable) else handler.removeCallbacks(updateLiveOffsetRunnable)
            }

            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                Log.e(TAG, "Player Error: ${error.message}", error)
                statusText.text = "Error: ${error.errorCodeName}"
                btnPlay.text = "REINTENTAR"
            }
        })

        sourceSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                val selectedSource = sourceSpinner.selectedItem as? AudioSource
                selectedSource?.let {
                    Log.d(TAG, "Spinner onItemSelected: ${it.name}, URL: ${it.url}")
                    if (selectedSourceUrl != it.url) {
                        prepareNewSource(it.url)
                    }
                }
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        btnPlay.setOnClickListener {
            val selectedItem = sourceSpinner.selectedItem
            if (selectedItem is AudioSource) {
                Log.d(TAG, "Play Clicked. Current URL: $selectedSourceUrl, Target URL: ${selectedItem.url}")
                if (player.playbackState == Player.STATE_IDLE || selectedSourceUrl != selectedItem.url) {
                    prepareNewSource(selectedItem.url)
                } else {
                    if (player.isPlaying) player.pause() else player.play()
                }
            } else {
                statusText.text = "Cargando fuentes..."
                refreshSourcesAndPlay()
            }
        }

        btnMinus.setOnClickListener {
            if (!player.isCurrentMediaItemLive) return@setOnClickListener
            val liveOffset = player.currentLiveOffset
            if (liveOffset == C.TIME_UNSET) return@setOnClickListener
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
            val liveOffset = player.currentLiveOffset
            if (liveOffset == C.TIME_UNSET) return@setOnClickListener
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

    private fun refreshSourcesAndPlay(playFirst: Boolean = true) {
        lifecycleScope.launch {
            val result = repository.getSourcesAvailable()
            result.onSuccess { response ->
                val streams = response.streams
                if (streams.isNullOrEmpty()) {
                    statusText.text = "no hay fuentes de audio disponibles"
                } else {
                    updateSpinner(streams)
                    if (playFirst) {
                        handler.postDelayed({
                            val firstSource = sourceSpinner.selectedItem as? AudioSource
                            firstSource?.let { prepareNewSource(it.url) }
                        }, 500)
                    }
                }
            }.onFailure {
                Log.e(TAG, "Error fetching sources", it)
                if (repository.getRefreshToken() == null) {
                    statusText.text = "Sesión expirada. Por favor reingresa."
                    startActivity(Intent(this@MainActivity, OtpActivity::class.java))
                    finish()
                } else {
                    statusText.text = "Error al obtener fuentes: ${it.message}"
                }
            }
        }
    }

    private fun updateSpinner(streamResponses: List<AudioSourceResponse>) {
        val baseUrl = ApiConfig.BASE_URL.removeSuffix("/")
        val audioSources = streamResponses.map { res ->
            val absoluteUrl = "$baseUrl/api/mobile/streams/${res.id}/index.m3u8"
            Log.d(TAG, "Mapping source: ${res.name} -> URL: $absoluteUrl")
            AudioSource(res.id, res.name, absoluteUrl, absoluteUrl, res.active ?: true)
        }

        val adapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, audioSources)
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        sourceSpinner.adapter = adapter
        statusText.text = "Fuentes actualizadas"
    }

    private fun updateSyncUI() {
        delayLabel.text = String.format("%.1fs", currentDelayMs / 1000.0)
        btnMinus.isEnabled = currentDelayMs < MAX_DELAY_MS
        btnPlus.isEnabled = currentDelayMs > 500
        btnMinus.alpha = if (btnMinus.isEnabled) 1.0f else 0.5f
        btnPlus.alpha = if (btnPlus.isEnabled) 1.0f else 0.5f
    }

    private fun prepareNewSource(url: String) {
        Log.i(TAG, "prepareNewSource INICIADO con URL: '$url'")
        
        if (url.isEmpty()) {
            Log.e(TAG, "URL VACÍA. Abortando prepareNewSource.")
            statusText.text = "Error: URL de audio vacía"
            return
        }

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
        
        statusText.text = "Iniciando stream..."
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
