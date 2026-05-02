package com.example.audiosyncapp.data.api

import android.util.Log
import com.example.audiosyncapp.data.local.TokenManager
import com.example.audiosyncapp.data.model.RefreshRequest
import kotlinx.coroutines.runBlocking
import okhttp3.Authenticator
import okhttp3.Request
import okhttp3.Response
import okhttp3.Route
import java.io.IOException
import com.radiosync.BuildConfig

class TokenAuthenticator(
    private val tokenManager: TokenManager,
    private val apiService: AuthApiService
) : Authenticator {

    override fun authenticate(route: Route?, response: Response): Request? {
        if (responseCount(response) >= MAX_AUTH_RETRIES) {
            log("authenticate: max retries reached; not clearing tokens")
            return null
        }

        val refreshToken = tokenManager.getRefreshToken()
        if (refreshToken == null) {
            log("authenticate: no refresh token")
            return null
        }

        val deviceId = tokenManager.getDeviceId()

        synchronized(this) {
            val currentToken = tokenManager.getAccessToken()

            if (response.request.header("Authorization") != "Bearer $currentToken") {
                log("authenticate: retry with updated access token from another refresh")
                return response.request.newBuilder()
                    .header("Authorization", "Bearer $currentToken")
                    .build()
            }

            log("authenticate: attempting refresh")
            return runBlocking {
                try {
                    val refreshResponse = apiService.refreshToken(RefreshRequest(refreshToken, deviceId))
                    when {
                        refreshResponse.isSuccessful -> {
                            val body = refreshResponse.body()
                            if (body != null) {
                                tokenManager.saveTokens(
                                    body.accessToken,
                                    body.refreshToken,
                                    body.streams
                                )
                                log("authenticate: refresh OK (code=${refreshResponse.code()})")
                                response.request.newBuilder()
                                    .header("Authorization", "Bearer ${body.accessToken}")
                                    .build()
                            } else {
                                log("authenticate: refresh 2xx but empty body; not clearing tokens")
                                null
                            }
                        }
                        refreshResponse.code() == HTTP_UNAUTHORIZED -> {
                            log("authenticate: refresh returned 401 — invalid refresh token, clearing session")
                            tokenManager.clearTokens()
                            null
                        }
                        else -> {
                            log("authenticate: refresh failed http=${refreshResponse.code()} — not clearing tokens")
                            null
                        }
                    }
                } catch (e: IOException) {
                    log("authenticate: refresh network error — ${e.javaClass.simpleName}: ${e.message}; not clearing tokens")
                    null
                } catch (e: Exception) {
                    log("authenticate: refresh unexpected error — ${e.javaClass.simpleName}: ${e.message}; not clearing tokens")
                    null
                }
            }
        }
    }

    private fun responseCount(response: Response): Int {
        var result = 1
        var res = response.priorResponse
        while (res != null) {
            result++
            res = res.priorResponse
        }
        return result
    }

    private fun log(message: String) {
        if (BuildConfig.DEBUG) Log.d(TAG, message) else Log.w(TAG, message)
    }

    companion object {
        private const val TAG = "AudioSync:Auth"
        private const val MAX_AUTH_RETRIES = 3
        private const val HTTP_UNAUTHORIZED = 401
    }
}
