package com.example.audiosyncapp.data.model

import com.google.gson.annotations.SerializedName

data class RegisterRequest(
    val email: String,
    @SerializedName("device_id") val deviceId: String
)

data class RegisterResponse(
    val message: String?,
    @SerializedName("otp_expires_in") val otpExpiresIn: Int?
)

data class VerifyOtpRequest(
    val email: String,
    val otp: String,
    @SerializedName("device_id") val deviceId: String
)

data class AudioSourceResponse(
    val id: String,
    val name: String,
    val url: String? = null,
    @SerializedName("playlist_url") val playlistUrl: String? = null,
    val active: Boolean? = true
)

data class AuthResponse(
    @SerializedName("access_token") val accessToken: String,
    @SerializedName("refresh_token") val refreshToken: String,
    val streams: List<AudioSourceResponse>? = null
)

data class RefreshRequest(
    @SerializedName("refresh_token") val refreshToken: String
)

data class ErrorResponse(
    val message: String
)
