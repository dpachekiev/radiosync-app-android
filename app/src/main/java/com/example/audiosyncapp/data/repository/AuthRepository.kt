package com.example.audiosyncapp.data.repository

import com.example.audiosyncapp.data.api.AuthApiService
import com.example.audiosyncapp.data.local.TokenManager
import com.example.audiosyncapp.data.model.*
import com.google.gson.Gson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import retrofit2.Response

class AuthRepository(
    private val apiService: AuthApiService,
    private val tokenManager: TokenManager
) {
    suspend fun register(email: String, deviceId: String): Result<RegisterResponse> = withContext(Dispatchers.IO) {
        try {
            val response = apiService.register(RegisterRequest(email, deviceId))
            handleResponse(response)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun verifyOtp(email: String, otp: String, deviceId: String): Result<AuthResponse> = withContext(Dispatchers.IO) {
        try {
            val response = apiService.verifyOtp(VerifyOtpRequest(email, otp, deviceId))
            if (response.isSuccessful) {
                response.body()?.let {
                    tokenManager.saveTokens(it.accessToken, it.refreshToken, it.streams)
                    Result.success(it)
                } ?: Result.failure(Exception("Empty body"))
            } else {
                val errorBody = response.errorBody()?.string()
                val message = try {
                    Gson().fromJson(errorBody, ErrorResponse::class.java).message
                } catch (e: Exception) {
                    "Error desconocido"
                }
                Result.failure(Exception(message))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun refreshToken(refreshToken: String): Result<AuthResponse> = withContext(Dispatchers.IO) {
        try {
            val deviceId = tokenManager.getDeviceId()
            val response = apiService.refreshToken(RefreshRequest(refreshToken, deviceId))
            if (response.isSuccessful) {
                response.body()?.let {
                    tokenManager.saveTokens(it.accessToken, it.refreshToken, it.streams)
                    Result.success(it)
                } ?: Result.failure(Exception("Empty body"))
            } else {
                if (response.code() == 401) {
                    tokenManager.clearTokens()
                }
                Result.failure(Exception("Refresh failed: ${response.code()}"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun getSourcesAvailable(): Result<AuthResponse> = withContext(Dispatchers.IO) {
        try {
            val response = apiService.getSourcesAvailable()
            if (response.isSuccessful) {
                response.body()?.let {
                    // Update streams in local storage if provided
                    if (it.streams != null) {
                        val accessToken = tokenManager.getAccessToken()
                        val refreshToken = tokenManager.getRefreshToken()
                        if (accessToken != null && refreshToken != null) {
                            tokenManager.saveTokens(accessToken, refreshToken, it.streams)
                        }
                    }
                    Result.success(it)
                } ?: Result.failure(Exception("Empty body"))
            } else {
                Result.failure(Exception("Error fetching sources: ${response.code()}"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun <T> handleResponse(response: Response<T>): Result<T> {
        return if (response.isSuccessful) {
            response.body()?.let { Result.success(it) } ?: Result.failure(Exception("Empty body"))
        } else {
            val errorBody = response.errorBody()?.string()
            val message = try {
                Gson().fromJson(errorBody, ErrorResponse::class.java).message
            } catch (e: Exception) {
                "Error del servidor: ${response.code()}"
            }
            Result.failure(Exception(message))
        }
    }
    
    fun getAccessToken() = tokenManager.getAccessToken()
    fun getRefreshToken() = tokenManager.getRefreshToken()
    fun logout() = tokenManager.clearTokens()
    fun getLocalStreams() = tokenManager.getStreams()
}
