package com.example.audiosyncapp.data.api

import com.radiosync.BuildConfig

object ApiConfig {
    // Build-time configuration (set in Gradle build types)
    const val ENABLE_HTTP_LOGS = BuildConfig.ENABLE_HTTP_LOGS
    const val BASE_URL = BuildConfig.API_BASE_URL

    // Fallback/Internal configs
    const val FALLBACK_SERVER_IP = "35.223.183.63"
    const val FALLBACK_SERVER_PORT = 8122
    val FALLBACK_URL = "http://$FALLBACK_SERVER_IP:$FALLBACK_SERVER_PORT/api/"

    // Timeouts in seconds
    const val CONNECT_TIMEOUT = 15L
    const val READ_TIMEOUT = 15L
    const val WRITE_TIMEOUT = 15L
}
