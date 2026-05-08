package com.example.audiosyncapp.ui.main

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.audiosyncapp.data.api.ApiConfig
import com.example.audiosyncapp.data.model.AudioSourceResponse
import com.example.audiosyncapp.data.model.shouldSendSessionMetrics
import com.example.audiosyncapp.data.repository.AuthRepository
import com.example.audiosyncapp.playback.LivePlaybackController
import com.example.audiosyncapp.playback.PlaybackSessionPort
import com.example.audiosyncapp.playback.PlaybackUiState
import com.example.audiosyncapp.player.HlsExoEngine
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class MainViewModel(
    private val authRepository: AuthRepository,
    sessionPort: PlaybackSessionPort,
) : ViewModel() {

    private val playbackController = LivePlaybackController(sessionPort, viewModelScope)

    private val _sources = MutableLiveData<List<AudioSource>>(emptyList())
    val sources: LiveData<List<AudioSource>> = _sources

    private val _shouldOpenOtp = MutableLiveData(false)
    val shouldOpenOtp: LiveData<Boolean> = _shouldOpenOtp

    val playbackUiState: StateFlow<PlaybackUiState> = playbackController.uiState

    fun attachPlaybackEngine(engine: HlsExoEngine) {
        playbackController.attachEngine(engine)
    }

    fun detachPlaybackEngine() {
        playbackController.detachEngine()
    }

    fun preparePlaybackSource(source: AudioSource) {
        playbackController.selectSource(source)
    }

    fun onSpinnerSourceSelected(source: AudioSource) {
        val prev = playbackUiState.value.selectedSourceUrl
        if (prev.isNotEmpty() && prev != source.url) {
            playbackController.selectSource(source)
        } else {
            playbackController.syncSelectedSource(source)
        }
    }

    fun onPlayPauseClicked(selectedItem: AudioSource?) {
        playbackController.togglePlayPause(selectedItem)
    }

    fun onDelayMinus() {
        playbackController.nudgeAwayFromLive()
    }

    fun onDelayPlus() {
        playbackController.nudgeTowardLive()
    }

    fun onLiveEdgeClicked() {
        playbackController.seekToDefaultPosition()
    }

    fun refreshSources() {
        viewModelScope.launch {
            authRepository.getSourcesAvailable()
                .onSuccess { response ->
                    response.streams?.let { streamResponses ->
                        _sources.value = streamResponses.mapToAudioSources()
                    }
                }
                .onFailure {
                    if (authRepository.getRefreshToken() == null) {
                        _shouldOpenOtp.value = true
                    }
                }
        }
    }

    fun onOtpNavigationHandled() {
        _shouldOpenOtp.value = false
    }

    private fun List<AudioSourceResponse>.mapToAudioSources(): List<AudioSource> {
        val baseUrl = ApiConfig.BASE_URL.removeSuffix("/")
        return map { res ->
            val url = res.url ?: res.playlistUrl ?: "$baseUrl/api/mobile/streams/${res.id}/index.m3u8"
            AudioSource(
                id = res.id,
                name = res.name,
                url = url,
                playlistUrl = url,
                active = res.active ?: true,
                metricsEligible = res.shouldSendSessionMetrics(),
            )
        }
    }
}
