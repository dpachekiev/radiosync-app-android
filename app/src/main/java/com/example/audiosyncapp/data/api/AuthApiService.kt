package com.example.audiosyncapp.data.api

import com.example.audiosyncapp.data.model.*
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST

interface AuthApiService {
    @POST(ApiEndpoints.REGISTER)
    suspend fun register(@Body request: RegisterRequest): Response<RegisterResponse>

    @POST(ApiEndpoints.VERIFY_OTP)
    suspend fun verifyOtp(@Body request: VerifyOtpRequest): Response<AuthResponse>

    @POST(ApiEndpoints.REFRESH_TOKEN)
    suspend fun refreshToken(@Body request: RefreshRequest): Response<AuthResponse>

    @POST(ApiEndpoints.LOGOUT)
    suspend fun logout(): Response<Unit>

    @GET(ApiEndpoints.SOURCES_AVAILABLE)
    suspend fun getSourcesAvailable(): Response<SourcesAvailableResponse>
}
