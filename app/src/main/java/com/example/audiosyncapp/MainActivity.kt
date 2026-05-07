package com.example.audiosyncapp

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import android.view.View
import android.widget.AdapterView
import android.widget.Button
import android.widget.TextView
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.AppCompatSpinner
import androidx.core.content.ContextCompat
import androidx.media3.common.Player
import com.example.audiosyncapp.data.api.RetrofitClient
import com.example.audiosyncapp.data.local.TokenManager
import com.example.audiosyncapp.data.repository.AuthRepository
import com.example.audiosyncapp.player.LiveStreamPlayer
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

    private lateinit var liveStreamPlayer: LiveStreamPlayer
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

    private val playbackConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            val binder = service as AudioService.PlaybackBinder
            liveStreamPlayer = binder.getLiveStreamPlayer()
            liveStreamPlayer.addListener(playerListener)
            refreshSpinnerActiveSpeakerIcon()
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            // Servicio reiniciado por el sistema; volver a enlazar si la activity sigue visible.
        }
    }

    private val playerListener = object : Player.Listener {
        override fun onPlaybackStateChanged(state: Int) {
            updateStatus()
            refreshSpinnerActiveSpeakerIcon()
            if (!::liveStreamPlayer.isInitialized) return
            if (state == Player.STATE_READY && !initialSeekDone && liveStreamPlayer.isCurrentMediaItemLive()) {
                initialSeekDone = true
                liveStreamPlayer.seekToDelay(currentDelayMs)
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (!::liveStreamPlayer.isInitialized) return
            updateStatus()
            btnPlay.text = if (isPlaying) "PAUSE" else "PLAY"

            handler.removeCallbacks(updateLiveOffsetRunnable)

            if (isPlaying) {
                syncCurrentDelayFromPlayer()
                handler.post(updateLiveOffsetRunnable)
            } else {
                if (!liveStreamPlayer.playWhenReady() && liveStreamPlayer.playbackState() != Player.STATE_BUFFERING) {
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
            if (!::liveStreamPlayer.isInitialized) return
            if (liveStreamPlayer.isPlaying()) {
                if (liveStreamPlayer.isCurrentMediaItemLive()) {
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
        requestNotificationPermissionIfNeeded()
        bindPlaybackService()
        setupObservers()
        setupListeners()
        tvVersion.text = "Versión: ${BuildConfig.VERSION_NAME}"
        viewModel.refreshSources()
        updateSyncUI()
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
            ) {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 0)
            }
        }
    }

    private fun bindPlaybackService() {
        val intent = Intent(this, AudioService::class.java)
        bindService(intent, playbackConnection, Context.BIND_AUTO_CREATE)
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
            if (!::liveStreamPlayer.isInitialized) return@setOnClickListener
            val selectedItem = cachedSources.getOrNull(selectedSourceIndex)
            if (selectedItem != null) {
                if (liveStreamPlayer.playbackState() == Player.STATE_IDLE || selectedSourceUrl != selectedItem.url) {
                    prepareNewSource(selectedItem)
                } else {
                    if (liveStreamPlayer.isPlaying()) {
                        liveStreamPlayer.pause()
                    } else {
                        liveStreamPlayer.play()
                        AudioService.changeStream(this, selectedItem.id, selectedItem.metricsEligible)
                    }
                }
            } else {
                viewModel.refreshSources()
            }
            refreshSpinnerActiveSpeakerIcon()
        }

        btnMinus.setOnClickListener {
            if (!::liveStreamPlayer.isInitialized) return@setOnClickListener
            val newDelay = (currentDelayMs + STEP_MS).coerceAtMost(maxDelayMs)
            currentDelayMs = newDelay
            liveStreamPlayer.seekToDelay(newDelay)
            Log.d(tag, "BTN_MINUS → delay=${currentDelayMs}")
            updateSyncUI()
        }
        btnPlus.setOnClickListener {
            if (!::liveStreamPlayer.isInitialized) return@setOnClickListener
            val newDelay = (currentDelayMs - STEP_MS).coerceAtLeast(0L)
            currentDelayMs = newDelay
            liveStreamPlayer.seekToDelay(newDelay)
            Log.d(tag, "BTN_PLUS → delay=${currentDelayMs}")
            updateSyncUI()
        }
        btnLive.setOnClickListener {
            if (!::liveStreamPlayer.isInitialized) return@setOnClickListener
            if (!liveStreamPlayer.isCurrentMediaItemLive()) return@setOnClickListener
            currentDelayMs = 0L
            liveStreamPlayer.seekToDelay(0L)
            updateSyncUI()
        }
    }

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
        if (!::liveStreamPlayer.isInitialized || selectedSourceUrl.isEmpty()) return false
        val state = liveStreamPlayer.playbackState()
        return liveStreamPlayer.isPlaying() ||
            state == Player.STATE_BUFFERING ||
            (liveStreamPlayer.playWhenReady() && state != Player.STATE_IDLE)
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
        AudioService.prepareAndPlayForeground(this, source.url)
        AudioService.changeStream(this, source.id, source.metricsEligible)
        statusText.text = "Iniciando..."
        refreshSpinnerActiveSpeakerIcon()
    }

    private fun updateStatus() {
        if (!::liveStreamPlayer.isInitialized) return
        statusText.text = liveStreamPlayer.statusText()
    }

    private fun syncCurrentDelayFromPlayer() {
        if (!::liveStreamPlayer.isInitialized) return
        if (!liveStreamPlayer.isCurrentMediaItemLive()) return
        if (liveStreamPlayer.playbackState() != Player.STATE_READY) return
        val measured = liveStreamPlayer.getMeasuredLiveDelayMs() ?: return
        val clamped = measured.coerceIn(0L, maxDelayMs)
        if (clamped != currentDelayMs) {
            currentDelayMs = clamped
            updateSyncUI()
        }
    }

    private fun updateSyncUI() {
        if (!::liveStreamPlayer.isInitialized) return
        btnMinus.isEnabled = currentDelayMs < maxDelayMs
        btnPlus.isEnabled = currentDelayMs > 0
        btnLive.isEnabled = currentDelayMs > 0 && liveStreamPlayer.isCurrentMediaItemLive()
        listOf(btnMinus, btnPlus, btnLive).forEach { it.alpha = if (it.isEnabled) 1.0f else 0.5f }
    }

    private fun updateDebugInfo() {
        if (!::liveStreamPlayer.isInitialized) return
        val info = liveStreamPlayer.getDebugInfo() ?: return
        tvLiveWindow.text = info.liveWindow
        tvDefaultPosition.text = info.defaultPosition
        tvPlaybackPosition.text = info.playbackPosition
        tvBufferedPosition.text = info.bufferedPosition
        tvSeekableRange.text = info.seekableRange
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacksAndMessages(null)
        if (::liveStreamPlayer.isInitialized) {
            liveStreamPlayer.removeListener(playerListener)
        }
        try {
            unbindService(playbackConnection)
        } catch (_: IllegalArgumentException) {
            // Ya no enlazado
        }
    }

    companion object {
        private const val STEP_MS = 250L
    }
}
