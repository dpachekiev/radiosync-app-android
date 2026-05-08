package com.example.audiosyncapp.playback

sealed interface PlaybackPhase {
    data object Idle : PlaybackPhase
    data object Buffering : PlaybackPhase
    data object Playing : PlaybackPhase
    data object Paused : PlaybackPhase
    data class Error(val message: String) : PlaybackPhase
}

data class PlaybackUiState(
    val phase: PlaybackPhase,
    val statusLabel: String,
    val playButtonLabel: String,
    /** Step size for +/- nudges (informational). */
    val delayStepMs: Long,
    val selectedSourceUrl: String,
    val selectedStreamId: String,
    /** Stream id when playback is audible (spinner icon). */
    val activeStreamIdForIcon: String,
    val isLive: Boolean,
    val minusEnabled: Boolean,
    val plusEnabled: Boolean,
    val liveEdgeButtonEnabled: Boolean,
    val debugSnapshot: LiveTimelineSnapshot?,
) {
    companion object {
        fun initial(delayStepMs: Long = LiveWindowNavigator.MARGIN_MS) = PlaybackUiState(
            phase = PlaybackPhase.Idle,
            statusLabel = "Detenido",
            playButtonLabel = "PLAY",
            delayStepMs = delayStepMs,
            selectedSourceUrl = "",
            selectedStreamId = "",
            activeStreamIdForIcon = "",
            isLive = false,
            minusEnabled = false,
            plusEnabled = false,
            liveEdgeButtonEnabled = false,
            debugSnapshot = null,
        )
    }
}
