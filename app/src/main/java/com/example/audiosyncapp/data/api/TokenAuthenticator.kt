package com.example.audiosyncapp.data.api

import com.example.audiosyncapp.data.local.TokenManager
import com.example.audiosyncapp.data.model.RefreshRequest
import kotlinx.coroutines.runBlocking
import okhttp3.Authenticator
import okhttp3.Request
import okhttp3.Response
import okhttp3.Route

class TokenAuthenticator(
    private val tokenManager: TokenManager,
    private val apiService: AuthApiService
) : Authenticator {

    override fun authenticate(route: Route?, response: Response): Request? {
        // Stop retrying after 3 attempts to avoid infinite loops
        if (responseCount(response) >= 3) {
            tokenManager.clearTokens()
            return null
        }

        val refreshToken = tokenManager.getRefreshToken() ?: return null

        synchronized(this) {
            val currentToken = tokenManager.getAccessToken()
            
            // If the token in the request is already different from the one we have, 
            // it means another thread already refreshed it. Just retry with the new one.
            if (response.request.header("Authorization") != "Bearer $currentToken") {
                return response.request.newBuilder()
                    .header("Authorization", "Bearer $currentToken")
                    .build()
            }

            // Otherwise, we need to perform the refresh call.
            // This call uses a separate OkHttpClient (via apiService) that doesn't have this Authenticator.
            return runBlocking {
                try {
                    val refreshResponse = apiService.refreshToken(RefreshRequest(refreshToken))
                    if (refreshResponse.isSuccessful) {
                        val authResponse = refreshResponse.body()
                        if (authResponse != null) {
                            tokenManager.saveTokens(authResponse.accessToken, authResponse.refreshToken)
                            return@runBlocking response.request.newBuilder()
                                .header("Authorization", "Bearer ${authResponse.accessToken}")
                                .build()
                        }
                    }
                } catch (e: Exception) {
                    // Handle network errors during refresh if necessary
                }
                
                // If refresh fails (401, 403, network error), clear tokens and force logout
                tokenManager.clearTokens()
                null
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
}
