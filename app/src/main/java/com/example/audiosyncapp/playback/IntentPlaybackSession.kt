package com.example.audiosyncapp.playback

import android.content.Context
import com.example.audiosyncapp.AudioService

class IntentPlaybackSession(
    context: Context,
) : PlaybackSessionPort {

    private val appContext = context.applicationContext

    override fun prepareAndPlay(url: String) {
        AudioService.prepareAndPlayForeground(appContext, url)
    }

    override fun notifyStreamSelected(streamId: String, shouldSendSessionMetrics: Boolean) {
        AudioService.changeStream(appContext, streamId, shouldSendSessionMetrics)
    }

    override fun notifyPlaybackPausedByUser() {
        AudioService.stopSession(appContext)
    }
}
