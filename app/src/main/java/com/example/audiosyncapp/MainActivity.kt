package com.example.audiosyncapp

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import android.widget.AdapterView
import android.widget.Button
import android.widget.TextView
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.AppCompatSpinner
import androidx.media3.common.Player
import com.example.audiosyncapp.data.api.RetrofitClient
import com.example.audiosyncapp.data.local.TokenManager
import com.example.audiosyncapp.data.repository.AuthRepository
import com.example.audiosyncapp.player.PlayerController
import com.example.audiosyncapp.ui.auth.OtpActivity
import com.example.audiosyncapp.ui.main.AudioSource
import com.example.audiosyncapp.ui.main.MainViewModel
import com.example.audiosyncapp.ui.main.MainViewModelFactory
import com.example.audiosyncapp.ui.widget.AudioSourceSpinnerAdapter
import com.radiosync.BuildConfig
import com.radiosync.R

class MainActivity : AppCompatActivity() {

    private val tag = "AudioSync"
    private val defaultDelayMs: Long = 5000L
    private val maxDelayMs: Long = 10000L

    private lateinit var playerController: PlayerController
    private lateinit var statusText: TextView
    private lateinit var btnPlay: Button
    private lateinit var btnMinus: Button
    private lateinit var btnPlus: Button
    private lateinit var btnLive: Button
    private lateinit var sourceSpinner: AppCompatSpinner
    private lateinit var sourceSpinnerAdapter: AudioSourceSpinnerAdapter
    private lateinit var tvLiveWindow: TextView
    private lateinit var tvDefaultPosition: TextView
    private lateinit var tvPlaybackPosition: TextView
    private lateinit var tvBufferedPosition: TextView
    private lateinit var tvSeekableRange: TextView
    private lateinit var tvVersion: TextView

    private var currentDelayMs: Long = defaultDelayMs
    private var selectedSourceUrl: String = ""
    private var initialSeekDone: Boolean = false
    private var suppressSpinnerSelectionFire: Boolean = false

    private val handler = Handler(Looper.getMainLooper())

    private var cachedSources: List<AudioSource> = emptyList()
    private var selectedSourceIndex: Int = 0

    private val viewModel: MainViewModel by viewModels {
        val tokenManager = TokenManager(this)
        val authService = RetrofitClient.createAuthenticatedService(tokenManager)
        val authRepository = AuthRepository(authService, tokenManager)
        MainViewModelFactory(authRepository)
    }

    private val playerListener = object : Player.Listener {
        override fun onPlaybackStateChanged(state: Int) {
            updateStatus()
            refreshSpinnerActiveSpeakerIcon()
            if (state == Player.STATE_READY && !initialSeekDone && playerController.isCurrentMediaItemLive()) {
                initialSeekDone = true
                playerController.seekToDelay(currentDelayMs)
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            updateStatus()
            btnPlay.text = if (isPlaying) "PAUSE" else "PLAY"

            handler.removeCallbacks(updateLiveOffsetRunnable)

            if (isPlaying) {
                syncCurrentDelayFromPlayer()
                handler.post(updateLiveOffsetRunnable)
            } else {
                if (!playerController.playWhenReady() && playerController.playbackState() != Player.STATE_BUFFERING) {
                    AudioService.stopSession(this@MainActivity)
                }
            }
            refreshSpinnerActiveSpeakerIcon()
        }

        override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
            Log.e(tag, "Player Error: ${error.message}", error)
            statusText.text = "Error de reproducción"
            refreshSpinnerActiveSpeakerIcon()
        }
    }

    private val updateLiveOffsetRunnable = object : Runnable {
        override fun run() {
            if (playerController.isPlaying()) {
                if (playerController.isCurrentMediaItemLive()) {
                    updateDebugInfo()
                }
                handler.postDelayed(this, 1000)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        setupViews()
        setupPlayer()
        setupObservers()
        setupListeners()
        tvVersion.text = "Versión: ${BuildConfig.VERSION_NAME}"
        viewModel.refreshSources()
        updateSyncUI()
    }

    private fun setupViews() {
        statusText = findViewById(R.id.statusText)
        btnPlay = findViewById(R.id.btnPlayPause)
        sourceSpinner = findViewById(R.id.sourceSpinner)
        sourceSpinnerAdapter = AudioSourceSpinnerAdapter(this)
        sourceSpinner.adapter = sourceSpinnerAdapter
        btnMinus = findViewById(R.id.btnMinus)
        btnPlus = findViewById(R.id.btnPlus)
        btnLive = findViewById(R.id.btnLive)
        tvVersion = findViewById(R.id.tvVersion)
        tvLiveWindow = findViewById(R.id.tvLiveWindow)
        tvDefaultPosition = findViewById(R.id.tvDefaultPosition)
        tvPlaybackPosition = findViewById(R.id.tvPlaybackPosition)
        tvBufferedPosition = findViewById(R.id.tvBufferedPosition)
        tvSeekableRange = findViewById(R.id.tvSeekableRange)
    }

    private fun setupPlayer() {
        val tokenManager = TokenManager(this)
        val dataSourceFactory = RetrofitClient.createPlayerHttpDataSourceFactory(tokenManager)
        playerController = PlayerController(this, dataSourceFactory)
        playerController.addListener(playerListener)
    }

    private fun setupObservers() {
        viewModel.sources.observe(this) { streams ->
            bindAudioSources(streams)
        }
        viewModel.shouldOpenOtp.observe(this) { shouldOpen ->
            if (shouldOpen) {
                startActivity(Intent(this, OtpActivity::class.java))
                finish()
                viewModel.onOtpNavigationHandled()
            }
        }
    }

    private fun setupListeners() {
        sourceSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                if (suppressSpinnerSelectionFire) return
                val selectedSource = parent?.getItemAtPosition(position) as? AudioSource ?: return
                selectedSourceIndex = position
                onAudioSourceChosenFromDropdown(selectedSource)
            }

            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }

        btnPlay.setOnClickListener {
            val selectedItem = cachedSources.getOrNull(selectedSourceIndex)
            if (selectedItem != null) {
                if (playerController.playbackState() == Player.STATE_IDLE || selectedSourceUrl != selectedItem.url) {
                    prepareNewSource(selectedItem)
                } else {
                    if (playerController.isPlaying()) {
                        playerController.pause()
                    } else {
                        playerController.play()
                        AudioService.changeStream(this, selectedItem.id, selectedItem.metricsEligible)
                    }
                }
            } else {
                viewModel.refreshSources()
            }
            refreshSpinnerActiveSpeakerIcon()
        }

        btnMinus.setOnClickListener {
            val newDelay = (currentDelayMs + STEP_MS).coerceAtMost(maxDelayMs)
            currentDelayMs = newDelay
            playerController.seekToDelay(newDelay)
            Log.d(tag, "BTN_MINUS → delay=${currentDelayMs}")
            updateSyncUI()
        }
        btnPlus.setOnClickListener {
            val newDelay = (currentDelayMs - STEP_MS).coerceAtLeast(0L)
            currentDelayMs = newDelay
            playerController.seekToDelay(newDelay)
            Log.d(tag, "BTN_PLUS → delay=${currentDelayMs}")
            updateSyncUI()
        }
        btnLive.setOnClickListener {
            if (!playerController.isCurrentMediaItemLive()) return@setOnClickListener
            currentDelayMs = 0L
            playerController.seekToDelay(0L)
            updateSyncUI()
        }
    }

    /**
     * Id de stream “activo” para el parlante en UI: mismo [selectedSourceUrl] y reproducción
     * de audio en curso (play, buffering, o listo por reproducir).
     */
    private fun refreshSpinnerActiveSpeakerIcon() {
        if (!::sourceSpinnerAdapter.isInitialized) return
        val audible = audiblePlaybackForSpeakerIcon()
        val id =
            if (audible && selectedSourceUrl.isNotEmpty()) {
                cachedSources.firstOrNull { it.url == selectedSourceUrl }?.id.orEmpty()
            } else {
                ""
            }
        sourceSpinnerAdapter.activePlaybackStreamId = id
    }

    private fun audiblePlaybackForSpeakerIcon(): Boolean {
        if (selectedSourceUrl.isEmpty()) return false
        val state = playerController.playbackState()
        return playerController.isPlaying() ||
            state == Player.STATE_BUFFERING ||
            (playerController.playWhenReady() && state != Player.STATE_IDLE)
    }

    private fun onAudioSourceChosenFromDropdown(source: AudioSource) {
        if (selectedSourceUrl != source.url && selectedSourceUrl.isNotEmpty()) {
            prepareNewSource(source)
        }
    }

    private fun bindAudioSources(audioSources: List<AudioSource>) {
        cachedSources = audioSources
        when {
            audioSources.isEmpty() -> {
                sourceSpinnerAdapter.submit(emptyList())
                sourceSpinner.isEnabled = false
                refreshSpinnerActiveSpeakerIcon()
            }

            else -> {
                sourceSpinner.isEnabled = true
                sourceSpinnerAdapter.submit(audioSources)
                val matchIndex = audioSources.indexOfFirst { it.url == selectedSourceUrl }
                selectedSourceIndex = if (selectedSourceUrl.isNotEmpty() && matchIndex >= 0) {
                    matchIndex
                } else {
                    0
                }
                suppressSpinnerSelectionFire = true
                try {
                    val last = sourceSpinnerAdapter.count - 1
                    if (last >= 0) {
                        sourceSpinner.setSelection(selectedSourceIndex.coerceIn(0, last), false)
                    }
                } finally {
                    sourceSpinner.post { suppressSpinnerSelectionFire = false }
                }
                refreshSpinnerActiveSpeakerIcon()
            }
        }
    }

    private fun prepareNewSource(source: AudioSource) {
        if (source.url.isEmpty()) return
        initialSeekDone = false
        selectedSourceUrl = source.url
        currentDelayMs = defaultDelayMs
        selectedSourceIndex = cachedSources.indexOfFirst { it.url == source.url }.coerceAtLeast(0).let {
            if (cachedSources.isNotEmpty()) it.coerceAtMost(cachedSources.lastIndex) else 0
        }
        suppressSpinnerSelectionFire = true
        try {
            val last = sourceSpinnerAdapter.count - 1
            if (last >= 0) {
                sourceSpinner.setSelection(selectedSourceIndex.coerceIn(0, last), false)
            }
        } finally {
            sourceSpinner.post { suppressSpinnerSelectionFire = false }
        }
        updateSyncUI()
        playerController.prepareAndPlay(source.url)
        AudioService.changeStream(this, source.id, source.metricsEligible)
        statusText.text = "Iniciando..."
        refreshSpinnerActiveSpeakerIcon()
    }

    private fun updateStatus() {
        statusText.text = playerController.statusText()
    }

    private fun syncCurrentDelayFromPlayer() {
        if (!playerController.isCurrentMediaItemLive()) return
        if (playerController.playbackState() != Player.STATE_READY) return
        val measured = playerController.getMeasuredLiveDelayMs() ?: return
        val clamped = measured.coerceIn(0L, maxDelayMs)
        if (clamped != currentDelayMs) {
            currentDelayMs = clamped
            updateSyncUI()
        }
    }

    private fun updateSyncUI() {
        btnMinus.isEnabled = currentDelayMs < maxDelayMs
        btnPlus.isEnabled = currentDelayMs > 0
        btnLive.isEnabled = currentDelayMs > 0 && playerController.isCurrentMediaItemLive()
        listOf(btnMinus, btnPlus, btnLive).forEach { it.alpha = if (it.isEnabled) 1.0f else 0.5f }
    }

    private fun updateDebugInfo() {
        val info = playerController.getDebugInfo() ?: return
        tvLiveWindow.text = info.liveWindow
        tvDefaultPosition.text = info.defaultPosition
        tvPlaybackPosition.text = info.playbackPosition
        tvBufferedPosition.text = info.bufferedPosition
        tvSeekableRange.text = info.seekableRange
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacksAndMessages(null)
        AudioService.stopSession(this)
        playerController.removeListener(playerListener)
        playerController.release()
    }

    companion object {
        private const val STEP_MS = 250L
    }
}