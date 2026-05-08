package com.example.audiosyncapp

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.AdapterView
import android.widget.Button
import android.widget.TextView
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.AppCompatSpinner
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.audiosyncapp.data.api.RetrofitClient
import com.example.audiosyncapp.data.local.TokenManager
import com.example.audiosyncapp.data.repository.AuthRepository
import com.example.audiosyncapp.playback.IntentPlaybackSession
import com.example.audiosyncapp.playback.PlaybackUiState
import com.example.audiosyncapp.ui.auth.OtpActivity
import com.example.audiosyncapp.ui.main.AudioSource
import com.example.audiosyncapp.ui.main.MainViewModel
import com.example.audiosyncapp.ui.main.MainViewModelFactory
import com.example.audiosyncapp.ui.playback.PlaybackUiMapper
import com.example.audiosyncapp.ui.widget.AudioSourceSpinnerAdapter
import com.radiosync.BuildConfig
import com.radiosync.R
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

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

    private var suppressSpinnerSelectionFire: Boolean = false

    private var cachedSources: List<AudioSource> = emptyList()
    private var selectedSourceIndex: Int = 0

    private val viewModel: MainViewModel by viewModels {
        val tokenManager = TokenManager(this)
        val authService = RetrofitClient.createAuthenticatedService(tokenManager)
        val authRepository = AuthRepository(authService, tokenManager)
        MainViewModelFactory(authRepository, IntentPlaybackSession(this))
    }

    private val playbackConnection =
        object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, service: android.os.IBinder?) {
                val binder = service as AudioService.PlaybackBinder
                viewModel.attachPlaybackEngine(binder.getHlsExoEngine())
            }

            override fun onServiceDisconnected(name: ComponentName?) = Unit
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        setupViews()
        requestNotificationPermissionIfNeeded()
        bindPlaybackService()
        setupObservers()
        setupListeners()
        observePlaybackUi()
        tvVersion.text = "Versión: ${BuildConfig.VERSION_NAME}"
        viewModel.refreshSources()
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
        bindService(Intent(this, AudioService::class.java), playbackConnection, Context.BIND_AUTO_CREATE)
    }

    private fun observePlaybackUi() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.playbackUiState.collect { state ->
                    renderPlaybackUi(state)
                }
            }
        }
    }

    private fun renderPlaybackUi(state: PlaybackUiState) {
        statusText.text = state.statusLabel
        btnPlay.text = state.playButtonLabel
        btnMinus.isEnabled = state.minusEnabled
        btnPlus.isEnabled = state.plusEnabled
        btnLive.isEnabled = state.liveEdgeButtonEnabled
        listOf(btnMinus, btnPlus, btnLive).forEach { it.alpha = if (it.isEnabled) 1.0f else 0.5f }

        sourceSpinnerAdapter.activePlaybackStreamId = state.activeStreamIdForIcon

        val snap = state.debugSnapshot
        if (snap != null) {
            val lines = PlaybackUiMapper.formatDebugLines(snap)
            tvLiveWindow.text = lines.liveWindow
            tvDefaultPosition.text = lines.defaultPosition
            tvPlaybackPosition.text = lines.playbackPosition
            tvBufferedPosition.text = lines.bufferedPosition
            tvSeekableRange.text = lines.seekableRange
        } else {
            tvLiveWindow.text = ""
            tvDefaultPosition.text = ""
            tvPlaybackPosition.text = ""
            tvBufferedPosition.text = ""
            tvSeekableRange.text = ""
        }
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
        sourceSpinner.onItemSelectedListener =
            object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                    if (suppressSpinnerSelectionFire) return
                    val selectedSource = parent?.getItemAtPosition(position) as? AudioSource ?: return
                    selectedSourceIndex = position
                    viewModel.onSpinnerSourceSelected(selectedSource)
                }

                override fun onNothingSelected(parent: AdapterView<*>?) = Unit
            }

        btnPlay.setOnClickListener {
            val selectedItem = cachedSources.getOrNull(selectedSourceIndex)
            if (selectedItem != null) {
                viewModel.onPlayPauseClicked(selectedItem)
            } else {
                viewModel.refreshSources()
            }
        }

        btnMinus.setOnClickListener { viewModel.onDelayMinus() }
        btnPlus.setOnClickListener { viewModel.onDelayPlus() }
        btnLive.setOnClickListener { viewModel.onLiveEdgeClicked() }
    }

    private fun bindAudioSources(audioSources: List<AudioSource>) {
        cachedSources = audioSources
        when {
            audioSources.isEmpty() -> {
                sourceSpinnerAdapter.submit(emptyList())
                sourceSpinner.isEnabled = false
            }

            else -> {
                sourceSpinner.isEnabled = true
                sourceSpinnerAdapter.submit(audioSources)
                val selectedUrl = viewModel.playbackUiState.value.selectedSourceUrl
                val matchIndex = audioSources.indexOfFirst { it.url == selectedUrl }
                selectedSourceIndex =
                    if (selectedUrl.isNotEmpty() && matchIndex >= 0) {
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
            }
        }
    }

    override fun onDestroy() {
        viewModel.detachPlaybackEngine()
        try {
            unbindService(playbackConnection)
        } catch (_: IllegalArgumentException) {
            // Not bound
        }
        super.onDestroy()
    }
}
