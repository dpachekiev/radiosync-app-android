package com.example.audiosyncapp.data.api

object ApiEndpoints {
    // Auth
    const val REGISTER = "api/mobile/auth/register"
    const val VERIFY_OTP = "api/mobile/auth/verify_otp"
    const val REFRESH_TOKEN = "api/mobile/auth/refresh"
    const val LOGOUT = "api/mobile/auth/logout"

    // Audio / Streams
    const val SOURCES = "api/sources"
    const val STREAMS = "api/mobile/streams"
    const val SOURCES_AVAILABLE = "api/mobile/sourcesAvailable"
    
    fun getStreamIndex(streamId: String) = "api/mobile/streams/$streamId/index.m3u8"
    fun getStreamMedia(streamId: String, filename: String) = "api/mobile/streams/$streamId/$filename"

    // Profile & Metrics
    const val PROFILE = "api/mobile/profile"
    const val METRICS = "api/mobile/metrics"
}
