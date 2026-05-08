package com.example.audiosyncapp.ui.main

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.example.audiosyncapp.data.repository.AuthRepository
import com.example.audiosyncapp.playback.PlaybackSessionPort

class MainViewModelFactory(
    private val authRepository: AuthRepository,
    private val sessionPort: PlaybackSessionPort,
) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(MainViewModel::class.java)) {
            @Suppress("UNCHECKED_CAST")
            return MainViewModel(authRepository, sessionPort) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class")
    }
}
