package com.example.audiosyncapp.data.model

import com.google.gson.annotations.JsonAdapter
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
    @JsonAdapter(StringOrNumberAsStringDeserializer::class)
    val id: String,
    val name: String,
    val url: String? = null,
    @SerializedName("playlist_url") val playlistUrl: String? = null,
    val active: Boolean? = true,
    /** Estado plano opcional desde la API (`POR_COMENZAR`, `EN_VIVO`, etc.). */
    @SerializedName("event_estado") val eventEstado: String? = null,
    /** Objeto evento tipico anidado. */
    val event: StreamEventPayload? = null,
    @SerializedName("event_status") val eventStatus: String? = null,
)

/** Raw de estado de evento; null si el backend no envio ningun campo. */
fun AudioSourceResponse.rawEventEstadoOrNull(): String? {
    val r = event?.estado?.trim()?.takeIf { it.isNotEmpty() }
        ?: eventEstado?.trim()?.takeIf { it.isNotEmpty() }
        ?: eventStatus?.trim()?.takeIf { it.isNotEmpty() }
    return r
}

fun AudioSourceResponse.resolvedBroadcastEstadoOrNull(): BroadcastEventEstado? {
    val raw = rawEventEstadoOrNull() ?: return null
    return BroadcastEventEstado.fromRaw(raw)
}

fun AudioSourceResponse.resolvedBroadcastEstado(): BroadcastEventEstado =
    resolvedBroadcastEstadoOrNull() ?: BroadcastEventEstado.OTHER

/**
 * Metricas de sesion: si el servidor no envia estado (null), fallback optimista = enviar.
 * Si envia un valor que no es POR_COMENZAR/EN_VIVO, no medir.
 */
fun AudioSourceResponse.shouldSendSessionMetrics(): Boolean {
    val estado = resolvedBroadcastEstadoOrNull()
    return when (estado) {
        null -> true
        BroadcastEventEstado.POR_COMENZAR,
        BroadcastEventEstado.EN_VIVO -> true
        BroadcastEventEstado.OTHER -> false
    }
}

data class AuthResponse(
    @SerializedName("access_token") val accessToken: String,
    @SerializedName("refresh_token") val refreshToken: String,
    @SerializedName(value = "streams", alternate = ["sources"])
    val streams: List<AudioSourceResponse>? = null
)

/**
 * GET [api/mobile/sourcesAvailable]: el backend puede omitir tokens o usar `sources` en lugar de `streams`.
 */
data class SourcesAvailableResponse(
    @SerializedName(value = "streams", alternate = ["sources"])
    val streams: List<AudioSourceResponse>? = null,
    @SerializedName("access_token") val accessToken: String? = null,
    @SerializedName("refresh_token") val refreshToken: String? = null,
)

data class RefreshRequest(
    @SerializedName("refresh_token") val refreshToken: String,
    @SerializedName("device_id") val deviceId: String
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
