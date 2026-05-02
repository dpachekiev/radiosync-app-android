package com.example.audiosyncapp.data.local

import android.content.Context
import android.content.SharedPreferences
import android.provider.Settings
import android.util.Log
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.example.audiosyncapp.data.model.AudioSourceResponse
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

class TokenManager(private val context: Context) {
    private val fileName = "auth_prefs_v5"

    private val prefs: SharedPreferences by lazy {
        try {
            val masterKey = MasterKey.Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()

            EncryptedSharedPreferences.create(
                context,
                fileName,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        } catch (e: Exception) {
            Log.e("TokenManager", "Fallo de cifrado. Usando modo fallback para evitar crash.", e)
            context.getSharedPreferences("auth_prefs_fallback", Context.MODE_PRIVATE)
        }
    }

    private val gson = Gson()

    fun getDeviceId(): String {
        return Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID) ?: "unknown_device"
    }

    fun saveTokens(accessToken: String, refreshToken: String, streams: List<AudioSourceResponse>? = null) {
        try {
            prefs.edit().apply {
                putString("access_token", accessToken)
                putString("refresh_token", refreshToken)
                streams?.let { putString("streams", gson.toJson(it)) }
                apply()
            }
        } catch (e: Exception) {
            Log.e("TokenManager", "Error al guardar", e)
        }
    }

    fun getAccessToken(): String? = try { prefs.getString("access_token", null) } catch (e: Exception) { null }
    fun getRefreshToken(): String? = try { prefs.getString("refresh_token", null) } catch (e: Exception) { null }

    fun getStreams(): List<AudioSourceResponse>? {
        val json = try { prefs.getString("streams", null) } catch (e: Exception) { null } ?: return null
        return try {
            gson.fromJson(json, object : TypeToken<List<AudioSourceResponse>>() {}.type)
        } catch (e: Exception) {
            null
        }
    }

    fun clearTokens() {
        try { prefs.edit().clear().apply() } catch (e: Exception) { }
    }
}
