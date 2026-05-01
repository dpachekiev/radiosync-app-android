package com.example.audiosyncapp.ui.main

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.audiosyncapp.data.api.ApiConfig
import com.example.audiosyncapp.data.model.AudioSourceResponse
import com.example.audiosyncapp.data.model.shouldSendSessionMetrics
import com.example.audiosyncapp.data.repository.AuthRepository
import kotlinx.coroutines.launch

class MainViewModel(
    private val authRepository: AuthRepository
) : ViewModel() {

    private val _sources = MutableLiveData<List<AudioSource>>(emptyList())
    val sources: LiveData<List<AudioSource>> = _sources

    private val _shouldOpenOtp = MutableLiveData(false)
    val shouldOpenOtp: LiveData<Boolean> = _shouldOpenOtp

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
                metricsEligible = res.shouldSendSessionMetrics()
            )
        }
    }
}
