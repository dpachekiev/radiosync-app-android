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

// Session Models
data class SessionStartRequest(
    @SerializedName("stream_id") val streamId: String,
    @SerializedName("device_id") val deviceId: String
)

data class HeartbeatRequest(
    @SerializedName("stream_id") val streamId: String,
    @SerializedName("device_id") val deviceId: String,
    val state: String? = "STREAMING"
)

enum class StopReason {
    USER_CLOSED,
    SERVER_FORCED
}

data class SessionStopRequest(
    @SerializedName("stream_id") val streamId: String,
    @SerializedName("device_id") val deviceId: String,
    val reason: StopReason
)

data class SessionSwitchRequest(
    @SerializedName("from_id") val fromId: String,
    @SerializedName("to_id") val toId: String,
    @SerializedName("device_id") val deviceId: String
)

data class SessionOkResponse(
    val ok: Boolean
)

data class SessionSwitchResponse(
    val ok: Boolean,
    @SerializedName("hls_index_url") val hlsIndexUrl: String?
)
