package com.example.audiosyncapp.ui.auth

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.audiosyncapp.data.model.AuthResponse
import com.example.audiosyncapp.data.model.RegisterResponse
import com.example.audiosyncapp.data.repository.AuthRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.IOException

class AuthViewModel(private val repository: AuthRepository) : ViewModel() {

    private val _registerResult = MutableLiveData<Result<RegisterResponse>>()
    val registerResult: LiveData<Result<RegisterResponse>> = _registerResult

    private val _verifyResult = MutableLiveData<Result<AuthResponse>>()
    val verifyResult: LiveData<Result<AuthResponse>> = _verifyResult

    private val _sessionStatus = MutableLiveData<SessionStatus>()
    val sessionStatus: LiveData<SessionStatus> = _sessionStatus

    private val _resendTimer = MutableLiveData<String>()
    val resendTimer: LiveData<String> = _resendTimer

    private val _canResend = MutableLiveData<Boolean>(false)
    val canResend: LiveData<Boolean> = _canResend

    private var timerJob: Job? = null

    sealed class SessionStatus {
        object Loading : SessionStatus()
        data class Success(val authResponse: AuthResponse) : SessionStatus()
        object Invalid : SessionStatus()
        /** Sin red / timeout; sesión local conservada. */
        data class NetworkUnavailable(val message: String) : SessionStatus()
        data class Error(val message: String) : SessionStatus()
    }

    fun register(email: String, deviceId: String) {
        viewModelScope.launch {
            val result = repository.register(email, deviceId)
            _registerResult.value = result
            result.onSuccess { response ->
                response.otpExpiresIn?.let { startTimer(it) }
            }
        }
    }

    fun verifyOtp(email: String, otp: String, deviceId: String) {
        viewModelScope.launch {
            _verifyResult.value = repository.verifyOtp(email, otp, deviceId)
        }
    }

    fun checkSessionAndLoadSources() {
        viewModelScope.launch {
            _sessionStatus.value = SessionStatus.Loading
            
            val refreshToken = repository.getRefreshToken()
            if (refreshToken == null) {
                _sessionStatus.value = SessionStatus.Invalid
                return@launch
            }

            // Attempt to get sources (this will trigger Authenticator if access token is expired)
            val result = repository.getSourcesAvailable()
            
            result.onSuccess {
                _sessionStatus.value = SessionStatus.Success(it)
            }.onFailure { e ->
                when {
                    repository.getRefreshToken() == null ->
                        _sessionStatus.value = SessionStatus.Invalid
                    isLikelyNetworkFailure(e) ->
                        _sessionStatus.value = SessionStatus.NetworkUnavailable(
                            e.message ?: "Network error"
                        )
                    else ->
                        _sessionStatus.value = SessionStatus.Error(e.message ?: "Unknown error")
                }
            }
        }
    }

    private fun isLikelyNetworkFailure(e: Throwable): Boolean {
        var t: Throwable? = e
        while (t != null) {
            if (t is IOException) return true
            t = t.cause
        }
        return false
    }

    private fun startTimer(seconds: Int) {
        timerJob?.cancel()
        _canResend.value = false
        timerJob = viewModelScope.launch {
            var remaining = seconds
            while (remaining > 0) {
                val minutes = remaining / 60
                val secs = remaining % 60
                _resendTimer.value = String.format("%02d:%02d", minutes, secs)
                delay(1000)
                remaining--
            }
            _canResend.value = true
            _resendTimer.value = "00:00"
        }
    }

    fun isLoggedIn(): Boolean {
        return repository.getRefreshToken() != null
    }

    fun logout() {
        repository.logout()
    }
}
