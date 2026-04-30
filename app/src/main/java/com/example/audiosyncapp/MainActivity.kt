package com.example.audiosyncapp

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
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
import androidx.media3.common.MimeTypes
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
import com.example.audiosyncapp.data.repository.SessionRepository
import com.example.audiosyncapp.ui.auth.OtpActivity
import com.radiosync.BuildConfig
import com.radiosync.R
import kotlinx.coroutines.launch

data class AudioSource(val id: String, val name: String, val url: String, val playlistUrl: String, val active: Boolean) {
    override fun toString(): String = name
}

class MainActivity : AppCompatActivity() {

    private val TAG = "AudioSync"

    private val DEFAULT_DELAY_MS: Long = 5000L
    private val MAX_DELAY_MS: Long = 10000L
    private val STEP_MS: Long = 500L
    private var currentDelayMs: Long = DEFAULT_DELAY_MS

    private lateinit var player: ExoPlayer
    private lateinit var statusText: TextView
    private lateinit var btnPlay: Button
    private lateinit var btnMinus: Button
    private lateinit var btnPlus: Button
    private lateinit var btnLive: Button
    private lateinit var delayLabel: TextView
    private lateinit var sourceSpinner: Spinner
    private var selectedSourceUrl: String = ""

    private lateinit var tokenManager: TokenManager
    private lateinit var repository: AuthRepository
    private lateinit var sessionRepository: SessionRepository

    private lateinit var tvLiveWindow: TextView
    private lateinit var tvDefaultPosition: TextView
    private lateinit var tvPlaybackPosition: TextView
    private lateinit var tvBufferedPosition: TextView
    private lateinit var tvSeekableRange: TextView
    private lateinit var tvVersion: TextView

    private val handler = Handler(Looper.getMainLooper())
    private var isSwitching = false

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

        val deviceId = Settings.Secure.getString(contentResolver, Settings.Secure.ANDROID_ID) ?: "unknown_device"
        val sessionApiService = RetrofitClient.createSessionService(tokenManager)
        sessionRepository = SessionRepository(sessionApiService, deviceId)

        statusText = findViewById(R.id.statusText)
        btnPlay = findViewById(R.id.btnPlayPause)
        sourceSpinner = findViewById(R.id.sourceSpinner)
        btnMinus = findViewById(R.id.btnMinus)
        btnPlus = findViewById(R.id.btnPlus)
        btnLive = findViewById(R.id.btnLive)
        delayLabel = findViewById(R.id.delayLabel)
        tvVersion = findViewById(R.id.tvVersion)

        tvLiveWindow = findViewById(R.id.tvLiveWindow)
        tvDefaultPosition = findViewById(R.id.tvDefaultPosition)
        tvPlaybackPosition = findViewById(R.id.tvPlaybackPosition)
        tvBufferedPosition = findViewById(R.id.tvBufferedPosition)
        tvSeekableRange = findViewById(R.id.tvSeekableRange)

        tvVersion.text = "Versión: ${BuildConfig.VERSION_NAME}"

        refreshSourcesAndPlay(playFirst = false)

        val accessToken = tokenManager.getAccessToken()
        val httpDataSourceFactory = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setUserAgent("AudioSyncApp/${BuildConfig.VERSION_NAME}")
        
        if (accessToken != null) {
            httpDataSourceFactory.setDefaultRequestProperties(mapOf("Authorization" to "Bearer $accessToken"))
        }

        val hlsMediaSourceFactory = HlsMediaSource.Factory(httpDataSourceFactory)
            .setAllowChunklessPreparation(false)

        player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(hlsMediaSourceFactory)
            .build()

        player.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) { 
                updateStatus() 
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                updateStatus()
                btnPlay.text = if (isPlaying) "PAUSE" else "PLAY"
                if (isPlaying) {
                    handler.post(updateLiveOffsetRunnable)
                    if (!isSwitching) {
                        val currentSource = sourceSpinner.selectedItem as? AudioSource
                        currentSource?.let { lifecycleScope.launch { sessionRepository.start(it.id) } }
                    }
                } else {
                    handler.removeCallbacks(updateLiveOffsetRunnable)
                    if (!player.playWhenReady && !isSwitching) {
                        lifecycleScope.launch { sessionRepository.stop() }
                    }
                }
            }

            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                Log.e(TAG, "Player Error: ${error.message}", error)
                statusText.text = "Error de reproducción"
            }
        })

        sourceSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                val selectedSource = sourceSpinner.selectedItem as? AudioSource
                selectedSource?.let {
                    if (selectedSourceUrl != it.url && selectedSourceUrl.isNotEmpty()) {
                        if (player.isPlaying || player.playWhenReady) {
                            performSwitch(it)
                        } else {
                            prepareNewSource(it.url)
                        }
                    }
                }
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        btnPlay.setOnClickListener {
            val selectedItem = sourceSpinner.selectedItem
            if (selectedItem is AudioSource) {
                if (player.playbackState == Player.STATE_IDLE || selectedSourceUrl != selectedItem.url) {
                    prepareNewSource(selectedItem.url)
                } else {
                    if (player.isPlaying) player.pause() else player.play()
                }
            } else {
                refreshSourcesAndPlay()
            }
        }

        btnMinus.setOnClickListener { seekWithOffset(STEP_MS) }
        btnPlus.setOnClickListener { seekWithOffset(-STEP_MS) }
        btnLive.setOnClickListener { if (player.isCurrentMediaItemLive) player.seekToDefaultPosition() }

        updateSyncUI()
    }

    private fun performSwitch(newSource: AudioSource) {
        val currentId = sessionRepository.currentStreamId.value
        if (currentId == null) {
            prepareNewSource(newSource.url)
            return
        }
        
        isSwitching = true
        lifecycleScope.launch {
            val result = sessionRepository.switch(currentId, newSource.id)
            result.onSuccess { hlsUrl ->
                val baseUrl = ApiConfig.BASE_URL.removeSuffix("/")
                val targetUrl = if (!hlsUrl.isNullOrEmpty()) {
                    if (hlsUrl.startsWith("/")) "$baseUrl$hlsUrl" else "$baseUrl/$hlsUrl"
                } else {
                    newSource.url
                }
                Log.d(TAG, "Switch OK, cargando URL: $targetUrl")
                prepareNewSource(targetUrl)
                isSwitching = false
            }.onFailure {
                Log.e(TAG, "Switch FALLÓ: ${it.message}. Reintentando con START.")
                isSwitching = false
                prepareNewSource(newSource.url)
            }
        }
    }

    private fun seekWithOffset(offsetMs: Long) {
        if (!player.isCurrentMediaItemLive) return
        val liveOffset = player.currentLiveOffset
        if (liveOffset == C.TIME_UNSET) return
        val timeline = player.currentTimeline
        if (timeline.isEmpty) return
        val window = Timeline.Window()
        player.currentTimeline.getWindow(player.currentMediaItemIndex, window)
        
        val newOffset = (liveOffset + offsetMs).coerceIn(500L, window.durationMs.coerceAtLeast(1000L) - 500L)
        val liveEdgePosition = player.currentPosition + liveOffset
        player.seekTo((liveEdgePosition - newOffset).coerceIn(0L, window.durationMs))
    }

    private fun refreshSourcesAndPlay(playFirst: Boolean = true) {
        lifecycleScope.launch {
            repository.getSourcesAvailable().onSuccess { response ->
                response.streams?.let { streams ->
                    updateSpinner(streams)
                    if (playFirst) {
                        handler.postDelayed({
                            (sourceSpinner.selectedItem as? AudioSource)?.let { prepareNewSource(it.url) }
                        }, 500)
                    }
                }
            }.onFailure {
                if (repository.getRefreshToken() == null) {
                    startActivity(Intent(this@MainActivity, OtpActivity::class.java))
                    finish()
                }
            }
        }
    }

    private fun updateSpinner(streamResponses: List<AudioSourceResponse>) {
        val baseUrl = ApiConfig.BASE_URL.removeSuffix("/")
        val audioSources = streamResponses.map { res ->
            val url = "$baseUrl/api/mobile/streams/${res.id}/index.m3u8"
            AudioSource(res.id, res.name, url, url, res.active ?: true)
        }
        sourceSpinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, audioSources).apply {
            setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
    }

    private fun prepareNewSource(url: String) {
        if (url.isEmpty()) return
        selectedSourceUrl = url
        currentDelayMs = DEFAULT_DELAY_MS
        updateSyncUI()

        player.stop()
        player.clearMediaItems()
        val mediaItem = MediaItem.Builder()
            .setUri(url)
            .setMimeType(MimeTypes.APPLICATION_M3U8)
            .setLiveConfiguration(MediaItem.LiveConfiguration.Builder()
                .setTargetOffsetMs(8000).setMinOffsetMs(1000).setMaxOffsetMs(20000).build())
            .build()

        player.setMediaItem(mediaItem)
        player.prepare()
        player.playWhenReady = true
        statusText.text = "Iniciando..."
    }

    private fun updateStatus() {
        val state = player.playbackState
        statusText.text = when (state) {
            Player.STATE_IDLE -> "Detenido"
            Player.STATE_BUFFERING -> "Cargando..."
            Player.STATE_READY -> if (player.isPlaying) "Reproduciendo" else "Pausado"
            else -> "..."
        }
    }

    private fun updateSyncUI() {
        delayLabel.text = String.format("%.1fs", currentDelayMs / 1000.0)
        btnMinus.isEnabled = currentDelayMs < MAX_DELAY_MS
        btnPlus.isEnabled = currentDelayMs > 500
        btnLive.isEnabled = player.isCurrentMediaItemLive && currentDelayMs > 1500
        
        listOf(btnMinus, btnPlus, btnLive).forEach { it.alpha = if (it.isEnabled) 1.0f else 0.5f }
    }

    private fun updateDebugInfo() {
        if (player.currentTimeline.isEmpty) return
        val window = Timeline.Window()
        player.currentTimeline.getWindow(player.currentMediaItemIndex, window)
        tvLiveWindow.text = "Live Window: ${window.durationUs / 1_000_000}s"
        tvDefaultPosition.text = "Default: ${window.defaultPositionMs}ms"
        tvPlaybackPosition.text = "Playback: ${player.currentPosition}ms"
        tvBufferedPosition.text = "Buffered: ${player.bufferedPosition}ms"
        tvSeekableRange.text = "Seekable: ${if (window.isSeekable) "[0, ${window.durationMs}]ms" else "No"}"
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacksAndMessages(null)
        lifecycleScope.launch { sessionRepository.stop() }
        player.release()
    }
}
