package com.example.audiosyncapp.data.local

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.example.audiosyncapp.data.model.AudioSourceResponse
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

class TokenManager(context: Context) {
    private val masterKey = MasterKey.Builder(context)
        .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
        .build()

    private val prefs = EncryptedSharedPreferences.create(
        context,
        "auth_prefs",
        masterKey,
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
    )

    private val gson = Gson()

    fun saveTokens(accessToken: String, refreshToken: String, streams: List<AudioSourceResponse>? = null) {
        prefs.edit().apply {
            putString("access_token", accessToken)
            putString("refresh_token", refreshToken)
            streams?.let {
                putString("streams", gson.toJson(it))
            }
            apply()
        }
    }

    fun getAccessToken(): String? = prefs.getString("access_token", null)

    fun getRefreshToken(): String? = prefs.getString("refresh_token", null)

    fun getStreams(): List<AudioSourceResponse>? {
        val json = prefs.getString("streams", null) ?: return null
        val type = object : TypeToken<List<AudioSourceResponse>>() {}.type
        return try {
            gson.fromJson(json, type)
        } catch (e: Exception) {
            null
        }
    }

    fun clearTokens() {
        prefs.edit().clear().apply()
    }
}
