package com.example.audiosyncapp

import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.example.audiosyncapp.data.api.RetrofitClient
import com.example.audiosyncapp.data.local.TokenManager
import com.example.audiosyncapp.data.repository.SessionRepository
import com.example.audiosyncapp.session.SessionManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

class AudioService : MediaSessionService() {
    companion object {
        private const val TAG = "AudioSync:Service"
        private const val ACTION_CHANGE_STREAM = "com.example.audiosyncapp.action.CHANGE_STREAM"
        private const val ACTION_STOP_SESSION = "com.example.audiosyncapp.action.STOP_SESSION"
        private const val EXTRA_TO_STREAM_ID = "extra_to_stream_id"
        private const val EXTRA_SHOULD_TRACK_METRICS = "extra_should_track_metrics"

        fun changeStream(context: Context, streamId: String, shouldSendSessionMetrics: Boolean) {
            val intent = Intent(context, AudioService::class.java).apply {
                action = ACTION_CHANGE_STREAM
                putExtra(EXTRA_TO_STREAM_ID, streamId)
                putExtra(EXTRA_SHOULD_TRACK_METRICS, shouldSendSessionMetrics)
            }
            try {
                // En Android 8.0/8.1+ startForegroundService REQUIERE llamar a startForeground() en < 5s.
                // Como este servicio solo se usa para métricas y se lanza desde la UI abierta,
                // usaremos startService estándar que funciona mientras la app esté en foreground.
                context.startService(intent)
            } catch (e: Exception) {
                Log.e(TAG, "Error starting service for changeStream", e)
            }
        }

        fun stopSession(context: Context) {
            val intent = Intent(context, AudioService::class.java).apply {
                action = ACTION_STOP_SESSION
            }
            try {
                context.startService(intent)
            } catch (e: Exception) {
                Log.e(TAG, "Error starting service for stopSession", e)
            }
        }
    }

    private val serviceJob = SupervisorJob()
    private val serviceScope = CoroutineScope(serviceJob + Dispatchers.IO)
    private lateinit var sessionRepository: SessionRepository
    private lateinit var sessionManager: SessionManager

    private var mediaSession: MediaSession? = null
    private lateinit var player: ExoPlayer

    override fun onCreate() {
        super.onCreate()

        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(50000, 60000, 5000, 1500)
            .setBackBuffer(30000, true)
            .build()

        player = ExoPlayer.Builder(this)
            .setLoadControl(loadControl)
            .build()

        mediaSession = MediaSession.Builder(this, player).build()

        val tokenManager = TokenManager(this)
        val sessionService = RetrofitClient.createSessionService(tokenManager)
        val deviceId = Settings.Secure.getString(contentResolver, Settings.Secure.ANDROID_ID) ?: "unknown_device"
        sessionRepository = SessionRepository(sessionService, deviceId)
        sessionManager = SessionManager(sessionRepository, serviceScope)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Super es importante en MediaSessionService
        super.onStartCommand(intent, flags, startId)

        when (intent?.action) {
            ACTION_CHANGE_STREAM -> {
                val toStreamId = intent.getStringExtra(EXTRA_TO_STREAM_ID)
                if (!toStreamId.isNullOrBlank()) {
                    val shouldTrackMetrics = intent.getBooleanExtra(EXTRA_SHOULD_TRACK_METRICS, false)
                    serviceScope.launch {
                        sessionManager.onPlaybackStreamSelected(toStreamId, shouldTrackMetrics)
                    }
                }
            }
            ACTION_STOP_SESSION -> serviceScope.launch { sessionManager.onPlaybackEndedByUser() }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        runBlocking { sessionManager.dispose() }
        mediaSession?.run {
            player.release()
            release()
            mediaSession = null
        }
        super.onDestroy()
    }
}
