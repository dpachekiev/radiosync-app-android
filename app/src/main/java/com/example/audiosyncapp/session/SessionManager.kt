package com.example.audiosyncapp.session

import android.util.Log
import com.example.audiosyncapp.data.repository.SessionRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Orquestacion de sesiones de escucha para metricas ([start]/[heartbeat]/[stop]).
 * Cambio de emisora: **stop** de la sesion actual + **start** en el stream destino (alinea event_id en backend).
 * La reproduccion HLS debe continuar incluso cuando las llamadas fallan.
 *
 * Estado de servidor [SessionRepository.currentStreamId] complementa internamente [metricsSessionAlive].
 */
class SessionManager(
    private val sessionRepository: SessionRepository,
    private val scope: CoroutineScope,
    private val heartbeatIntervalMs: Long = 45_000L
) {

    private val mutex = Mutex()
    private var heartbeatJob: Job? = null
    private var metricsSessionAlive: Boolean = false

    data class SessionState(
        val currentStreamId: String?,
        val isActive: Boolean
    )

    suspend fun snapshot(): SessionState = mutex.withLock {
        val id = sessionRepository.currentStreamId.value
        SessionState(
            currentStreamId = id,
            isActive = metricsSessionAlive && id != null
        )
    }

    suspend fun onPlaybackStreamSelected(streamId: String, shouldTrackMetricas: Boolean) = mutex.withLock {
        if (!shouldTrackMetricas) {
            ceaseMetricsLocked()
            return@withLock
        }
        val currentId = sessionRepository.currentStreamId.value
        when {
            currentId == null -> startMetricsSessionLocked(streamId)
            currentId == streamId -> ensureHeartbeatLocked()
            else -> switchMetricsSessionLocked(currentId, streamId)
        }
    }

    suspend fun onPlaybackEndedByUser() = mutex.withLock {
        stopHeartbeatLocked()
        metricsSessionAlive = false
        sessionRepository.stop().onFailure { Log.d(TAG, "stop (opcional): ${it.message}") }
    }

    suspend fun dispose() = mutex.withLock {
        ceaseMetricsLocked()
    }

    private suspend fun ceaseMetricsLocked() {
        stopHeartbeatLocked()
        metricsSessionAlive = false
        sessionRepository.stop().onFailure { Log.d(TAG, "stop al salir metricas: ${it.message}") }
    }

    private suspend fun switchMetricsSessionLocked(fromId: String, toId: String) {
        sessionRepository.stop()
            .onFailure { Log.d(TAG, "stop antes de cambiar emisora: ${it.message}") }

        sessionRepository.start(toId)
            .onSuccess {
                metricsSessionAlive = true
                Log.d(TAG, "stop+start OK $fromId → $toId")
                restartHeartbeatLocked()
            }
            .onFailure { error ->
                val code = (error as? SessionRepository.HttpCodeException)?.code
                Log.w(TAG, "start tras cambio falló: $code ${error.message}")
                metricsSessionAlive = false
                stopHeartbeatLocked()
                when (code) {
                    409 -> startMetricsSessionLocked(toId)
                    403 -> ceaseMetricsLocked()
                    else -> Unit
                }
            }
    }

    private suspend fun startMetricsSessionLocked(streamId: String) {
        sessionRepository.start(streamId)
            .onSuccess {
                metricsSessionAlive = true
                Log.d(TAG, "start OK stream=$streamId")
                restartHeartbeatLocked()
            }
            .onFailure { error ->
                val code = (error as? SessionRepository.HttpCodeException)?.code
                Log.w(TAG, "start failed: $code ${error.message}")
                metricsSessionAlive = false
                stopHeartbeatLocked()
            }
    }

    private suspend fun ensureHeartbeatLocked() {
        if (metricsSessionAlive) restartHeartbeatLocked()
    }

    private fun restartHeartbeatLocked() {
        stopHeartbeatLocked()
        heartbeatJob = scope.launch {
            while (true) {
                delay(heartbeatIntervalMs)
                val shouldSend = mutex.withLock {
                    metricsSessionAlive && sessionRepository.currentStreamId.value != null
                }
                if (!shouldSend) break

                sessionRepository.heartbeat().onFailure { failure ->
                    val code = (failure as? SessionRepository.HttpCodeException)?.code
                    Log.w(TAG, "heartbeat failed: $code ${failure.message}")
                    when (code) {
                        403 -> scope.launch { mutex.withLock { ceaseMetricsLocked() } }
                        else -> Unit
                    }
                }
            }
        }
    }

    private fun stopHeartbeatLocked() {
        heartbeatJob?.cancel()
        heartbeatJob = null
    }

    companion object {
        private const val TAG = "SessionMgr"
    }
}
