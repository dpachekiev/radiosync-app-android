package com.example.audiosyncapp.data.repository

import com.example.audiosyncapp.data.api.SessionApiService
import com.example.audiosyncapp.data.model.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

class SessionRepository(
    private val apiService: SessionApiService,
    private val deviceId: String
) {
    class HttpCodeException(val code: Int, message: String) : Exception(message)

    private val sessionMutex = Mutex()

    private val _currentStreamId = MutableStateFlow<String?>(null)
    val currentStreamId: StateFlow<String?> = _currentStreamId

    suspend fun start(streamId: String): Result<Boolean> {
        return sessionMutex.withLock {
            if (_currentStreamId.value == streamId) {
                return@withLock Result.success(true)
            }
            try {
                val response = apiService.start(SessionStartRequest(streamId, deviceId))
                if (response.isSuccessful && response.body()?.ok == true) {
                    _currentStreamId.value = streamId
                    Result.success(true)
                } else {
                    Result.failure(HttpCodeException(response.code(), "Failed to start session: ${response.code()}"))
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
    }

    /**
     * Intenta notificar [stop] al backend y **siempre** limpia la sesion local al final.
     * Asi un 403/errores de red no dejan el cliente creyendo que sigue habiendo sesion abierta.
     */
    suspend fun stop(): Result<Boolean> {
        return sessionMutex.withLock {
            val streamId = _currentStreamId.value ?: return@withLock Result.success(true)
            val outcome = try {
                val response = apiService.stop(SessionStopRequest(streamId, deviceId, StopReason.USER_CLOSED))
                if (response.isSuccessful && response.body()?.ok == true) {
                    Result.success(true)
                } else {
                    Result.failure(
                        HttpCodeException(response.code(), "Failed to stop session: ${response.code()}")
                    )
                }
            } catch (e: Exception) {
                Result.failure(e)
            } finally {
                _currentStreamId.value = null
            }
            outcome
        }
    }

    suspend fun heartbeat(): Result<Boolean> {
        val streamId = _currentStreamId.value ?: return Result.failure(Exception("No active session"))
        return try {
            val response = apiService.heartbeat(HeartbeatRequest(streamId, deviceId))
            if (response.isSuccessful && response.body()?.ok == true) {
                Result.success(true)
            } else {
                Result.failure(HttpCodeException(response.code(), "Heartbeat failed: ${response.code()}"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Cambio atomico vía API [switch]. **SessionManager** usa [stop]+[start] para alinear estadísticas de evento;
     * este método queda disponible si el backend prioriza una sola petición equivalente.
     */
    suspend fun switch(fromId: String, toId: String): Result<String?> {
        return sessionMutex.withLock {
            try {
                val response = apiService.switch(SessionSwitchRequest(fromId, toId, deviceId))
                if (response.isSuccessful && response.body()?.ok == true) {
                    _currentStreamId.value = toId
                    Result.success(response.body()?.hlsIndexUrl)
                } else {
                    Result.failure(HttpCodeException(response.code(), "Switch failed: ${response.code()}"))
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
    }
}
