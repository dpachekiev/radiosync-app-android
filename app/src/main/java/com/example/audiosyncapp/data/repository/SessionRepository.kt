package com.example.audiosyncapp.data.repository

import android.util.Log
import com.example.audiosyncapp.data.api.SessionApiService
import com.example.audiosyncapp.data.model.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

class SessionRepository(
    private val apiService: SessionApiService,
    private val deviceId: String
) {
    private val TAG = "SessionRepository"

    private val _currentStreamId = MutableStateFlow<String?>(null)
    val currentStreamId: StateFlow<String?> = _currentStreamId

    suspend fun start(streamId: String): Result<Boolean> {
        return try {
            val response = apiService.start(SessionStartRequest(streamId, deviceId))
            if (response.isSuccessful && response.body()?.ok == true) {
                _currentStreamId.value = streamId
                Result.success(true)
            } else {
                Result.failure(Exception("Failed to start session: ${response.code()}"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun stop(): Result<Boolean> {
        val streamId = _currentStreamId.value ?: return Result.success(true)
        return try {
            val response = apiService.stop(SessionStopRequest(streamId, deviceId, StopReason.USER_CLOSED))
            if (response.isSuccessful && response.body()?.ok == true) {
                _currentStreamId.value = null
                Result.success(true)
            } else {
                Result.failure(Exception("Failed to stop session: ${response.code()}"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun heartbeat(): Result<Boolean> {
        val streamId = _currentStreamId.value ?: return Result.failure(Exception("No active session"))
        return try {
            val response = apiService.heartbeat(HeartbeatRequest(streamId, deviceId))
            if (response.isSuccessful && response.body()?.ok == true) {
                Result.success(true)
            } else {
                Result.failure(Exception("Heartbeat failed: ${response.code()}"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun switch(fromId: String, toId: String): Result<String?> {
        return try {
            val response = apiService.switch(SessionSwitchRequest(fromId, toId, deviceId))
            if (response.isSuccessful && response.body()?.ok == true) {
                _currentStreamId.value = toId
                Result.success(response.body()?.hlsIndexUrl)
            } else {
                Result.failure(Exception("Switch failed: ${response.code()}"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
