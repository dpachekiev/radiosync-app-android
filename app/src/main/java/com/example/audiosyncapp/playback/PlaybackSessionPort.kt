package com.example.audiosyncapp.playback

/**
 * Abstraction over foreground playback service intents (metrics + prepare).
 */
interface PlaybackSessionPort {
    fun prepareAndPlay(url: String)
    fun notifyStreamSelected(streamId: String, shouldSendSessionMetrics: Boolean)
    fun notifyPlaybackPausedByUser()
}
