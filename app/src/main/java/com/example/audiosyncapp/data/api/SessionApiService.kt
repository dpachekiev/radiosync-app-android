package com.example.audiosyncapp.data.api

import com.example.audiosyncapp.data.model.*
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST

interface SessionApiService {
    @POST(ApiEndpoints.SESSION_START)
    suspend fun start(@Body request: SessionStartRequest): Response<SessionOkResponse>

    @POST(ApiEndpoints.SESSION_STOP)
    suspend fun stop(@Body request: SessionStopRequest): Response<SessionOkResponse>

    @POST(ApiEndpoints.SESSION_HEARTBEAT)
    suspend fun heartbeat(@Body request: HeartbeatRequest): Response<SessionOkResponse>

    @POST(ApiEndpoints.SESSION_SWITCH)
    suspend fun switch(@Body request: SessionSwitchRequest): Response<SessionSwitchResponse>
}
