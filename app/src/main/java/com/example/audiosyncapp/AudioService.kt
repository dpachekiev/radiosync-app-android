package com.example.audiosyncapp

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Binder
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.media3.common.Player
import androidx.media3.session.MediaSession
import com.example.audiosyncapp.data.api.RetrofitClient
import com.example.audiosyncapp.data.local.TokenManager
import com.example.audiosyncapp.data.repository.SessionRepository
import com.example.audiosyncapp.player.HlsExoEngine
import com.example.audiosyncapp.ui.playback.PlaybackUiMapper
import com.example.audiosyncapp.session.SessionManager
import com.radiosync.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

private const val ACTION_PREPARE_PLAY = "com.example.audiosyncapp.action.PREPARE_PLAY"
private const val ACTION_CHANGE_STREAM = "com.example.audiosyncapp.action.CHANGE_STREAM"
private const val ACTION_STOP_SESSION = "com.example.audiosyncapp.action.STOP_SESSION"
private const val EXTRA_URL = "extra_url"
private const val EXTRA_TO_STREAM_ID = "extra_to_stream_id"
private const val EXTRA_SHOULD_TRACK_METRICS = "extra_should_track_metrics"

/**
 * Servicio en primer plano con la única instancia de reproducción HLS ([HlsExoEngine])
 * y OkHttp autenticado vía [RetrofitClient.createPlayerHttpDataSourceFactory].
 */
class AudioService : android.app.Service() {

    private val serviceJob = SupervisorJob()
    private val serviceScope = CoroutineScope(serviceJob + Dispatchers.IO)

    private lateinit var tokenManager: TokenManager
    private lateinit var hlsExoEngine: HlsExoEngine
    private lateinit var sessionRepository: SessionRepository
    private lateinit var sessionManager: SessionManager

    private var mediaSession: MediaSession? = null

    private val notificationPlayerListener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            updatePlaybackNotification()
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            updatePlaybackNotification()
        }
    }

    override fun onCreate() {
        super.onCreate()
        tokenManager = TokenManager(applicationContext)
        val dataSourceFactory = RetrofitClient.createPlayerHttpDataSourceFactory(tokenManager)
        hlsExoEngine = HlsExoEngine(this, dataSourceFactory)
        mediaSession = MediaSession.Builder(this, hlsExoEngine.asPlayer()).build()

        hlsExoEngine.addListener(notificationPlayerListener)

        val sessionService = RetrofitClient.createSessionService(tokenManager)
        val deviceId = Settings.Secure.getString(contentResolver, Settings.Secure.ANDROID_ID) ?: "unknown_device"
        sessionRepository = SessionRepository(sessionService, deviceId)
        sessionManager = SessionManager(sessionRepository, serviceScope)

        createNotificationChannel()
    }

    override fun onBind(intent: Intent?): IBinder = PlaybackBinder()

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PREPARE_PLAY -> {
                val url = intent.getStringExtra(EXTRA_URL)
                if (!url.isNullOrBlank()) {
                    startForegroundWithPlaybackNotification()
                    hlsExoEngine.prepareAndPlay(url)
                }
            }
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
        hlsExoEngine.removeListener(notificationPlayerListener)
        serviceJob.cancel()
        runBlocking { sessionManager.dispose() }
        mediaSession?.release()
        mediaSession = null
        hlsExoEngine.release()
        super.onDestroy()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel_playback_name),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = getString(R.string.notification_channel_playback_description)
                setShowBadge(false)
            }
            (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(channel)
        }
    }

    private fun startForegroundWithPlaybackNotification() {
        val notification = buildPlaybackNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
            )
        } else {
            @Suppress("DEPRECATION")
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun updatePlaybackNotification() {
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIFICATION_ID, buildPlaybackNotification())
    }

    private fun buildPlaybackNotification(): Notification {
        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val title = getString(R.string.app_name)
        val phase =
            PlaybackUiMapper.phaseFromPlayerState(
                hlsExoEngine.playbackState(),
                hlsExoEngine.isPlaying(),
            )
        val text = PlaybackUiMapper.notificationContentText(phase)

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_small)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(openApp)
            .setOngoing(hlsExoEngine.isPlaying() || hlsExoEngine.playbackState() == Player.STATE_BUFFERING)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .build()
    }

    inner class PlaybackBinder : Binder() {
        fun getHlsExoEngine(): HlsExoEngine = this@AudioService.hlsExoEngine
    }

    companion object {
        private const val TAG = "AudioSync:Service"
        private const val CHANNEL_ID = "radiosync_playback"
        private const val NOTIFICATION_ID = 42

        fun prepareAndPlayForeground(context: Context, url: String) {
            ContextCompat.startForegroundService(
                context,
                Intent(context, AudioService::class.java).apply {
                    action = ACTION_PREPARE_PLAY
                    putExtra(EXTRA_URL, url)
                },
            )
        }

        fun changeStream(context: Context, streamId: String, shouldSendSessionMetrics: Boolean) {
            val intent = Intent(context, AudioService::class.java).apply {
                action = ACTION_CHANGE_STREAM
                putExtra(EXTRA_TO_STREAM_ID, streamId)
                putExtra(EXTRA_SHOULD_TRACK_METRICS, shouldSendSessionMetrics)
            }
            try {
                ContextCompat.startForegroundService(context, intent)
            } catch (e: Exception) {
                Log.e(TAG, "changeStream startForegroundService failed, fallback startService", e)
                context.startService(intent)
            }
        }

        fun stopSession(context: Context) {
            val intent = Intent(context, AudioService::class.java).apply {
                action = ACTION_STOP_SESSION
            }
            try {
                context.startService(intent)
            } catch (e: Exception) {
                Log.e(TAG, "stopSession", e)
            }
        }
    }
}
