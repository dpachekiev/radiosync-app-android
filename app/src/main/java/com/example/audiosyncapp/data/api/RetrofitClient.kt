package com.example.audiosyncapp.data.api

import com.example.audiosyncapp.data.local.TokenManager
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.net.Inet4Address
import java.net.InetAddress
import java.util.concurrent.TimeUnit

object RetrofitClient {
    private val BASE_URL = ApiConfig.BASE_URL

    private fun createLoggingInterceptor(): HttpLoggingInterceptor {
        return HttpLoggingInterceptor().apply {
            level = if (ApiConfig.ENABLE_HTTP_LOGS) {
                HttpLoggingInterceptor.Level.BODY
            } else {
                HttpLoggingInterceptor.Level.NONE
            }
        }
    }

    private fun createBaseHttpClientBuilder(): OkHttpClient.Builder {
        return OkHttpClient.Builder()
            // Prefer IPv4 to avoid UnknownHostException issues in some networks/emulators
            .dns(object : Dns {
                override fun lookup(hostname: String): List<InetAddress> {
                    return Dns.SYSTEM.lookup(hostname).sortedBy { it !is Inet4Address }
                }
            })
            .addInterceptor(createLoggingInterceptor())
            .connectTimeout(ApiConfig.CONNECT_TIMEOUT, TimeUnit.SECONDS)
            .readTimeout(ApiConfig.READ_TIMEOUT, TimeUnit.SECONDS)
            .writeTimeout(ApiConfig.WRITE_TIMEOUT, TimeUnit.SECONDS)
    }

    fun createAuthService(): AuthApiService {
        val client = createBaseHttpClientBuilder().build()

        return Retrofit.Builder()
            .baseUrl(BASE_URL)
            .client(client)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(AuthApiService::class.java)
    }

    fun createAuthenticatedService(tokenManager: TokenManager): AuthApiService {
        val authService = createAuthService()
        
        val client = createBaseHttpClientBuilder()
            .addInterceptor { chain ->
                val original = chain.request()
                val token = tokenManager.getAccessToken()
                val request = if (token != null) {
                    original.newBuilder()
                        .header("Authorization", "Bearer $token")
                        .build()
                } else {
                    original
                }
                chain.proceed(request)
            }
            .authenticator(TokenAuthenticator(tokenManager, authService))
            .build()

        return Retrofit.Builder()
            .baseUrl(BASE_URL)
            .client(client)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(AuthApiService::class.java)
    }

    fun createSessionService(tokenManager: TokenManager): SessionApiService {
        val authService = createAuthService()
        
        val client = createBaseHttpClientBuilder()
            .addInterceptor { chain ->
                val original = chain.request()
                val token = tokenManager.getAccessToken()
                val request = if (token != null) {
                    original.newBuilder()
                        .header("Authorization", "Bearer $token")
                        .build()
                } else {
                    original
                }
                chain.proceed(request)
            }
            .authenticator(TokenAuthenticator(tokenManager, authService))
            .build()

        return Retrofit.Builder()
            .baseUrl(BASE_URL)
            .client(client)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(SessionApiService::class.java)
    }
}
