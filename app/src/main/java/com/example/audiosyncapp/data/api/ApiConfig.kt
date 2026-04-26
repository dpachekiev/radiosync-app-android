package com.example.audiosyncapp.data.api

object ApiConfig {
    // Current environment configuration
    private const val IS_PRODUCTION = false

    // Flag for HTTP logging
    const val ENABLE_HTTP_LOGS = true

    const val BASE_URL_PROD = "https://test.cargomeet.com/"
    const val BASE_URL_DEV = "https://test.cargomeet.com/" // Adjust as needed
    
    val BASE_URL: String = if (IS_PRODUCTION) BASE_URL_PROD else BASE_URL_DEV

    // Fallback/Internal configs
    const val FALLBACK_SERVER_IP = "35.223.183.63"
    const val FALLBACK_SERVER_PORT = 8122
    val FALLBACK_URL = "http://$FALLBACK_SERVER_IP:$FALLBACK_SERVER_PORT/api/"

    // Timeouts in seconds
    const val CONNECT_TIMEOUT = 15L
    const val READ_TIMEOUT = 15L
    const val WRITE_TIMEOUT = 15L
}
