package com.example.audiosyncapp.playback

import androidx.media3.common.Player
import androidx.media3.common.Timeline
import com.example.audiosyncapp.player.HlsExoEngine
import com.example.audiosyncapp.ui.main.AudioSource
import com.example.audiosyncapp.ui.playback.PlaybackUiMapper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Live playback: session coordination, relative window navigation ([LiveWindowNavigator]),
 * initial seek to default programme position when ready.
 */
class LivePlaybackController(
    private val sessionPort: PlaybackSessionPort,
    private val scope: CoroutineScope,
    private val config: Config = Config(),
) {

    data class Config(
        val stepMs: Long = LiveWindowNavigator.MARGIN_MS,
    )

    private val _uiState = MutableStateFlow(PlaybackUiState.initial(config.stepMs))
    val uiState: StateFlow<PlaybackUiState> = _uiState.asStateFlow()

    private var engine: HlsExoEngine? = null
    private var initialSeekToDefaultDone: Boolean = false
    private var debugTicker: Job? = null
    private var userVisibleError: String? = null

    private val playerListener =
        object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_READY || state == Player.STATE_BUFFERING) {
                    userVisibleError = null
                }
                emitUiState()
                val eng = engine ?: return
                if (state == Player.STATE_READY && !initialSeekToDefaultDone && eng.isCurrentMediaItemLive()) {
                    initialSeekToDefaultDone = true
                    val policy = LiveWindowNavigator.policyFrom(eng.liveTimelineInputs())
                    if (policy != null) {
                        eng.seekTo(policy.clampPosition(policy.defaultPositionMs))
                    }
                }
            }

            override fun onTimelineChanged(timeline: Timeline, reason: Int) {
                emitUiState()
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                val eng = engine ?: return
                emitUiState()
                debugTicker?.cancel()
                debugTicker = null
                if (isPlaying) {
                    debugTicker =
                        scope.launch {
                            while (isActive && eng.isPlaying()) {
                                delay(1000)
                                if (!eng.isPlaying()) break
                                if (!eng.isCurrentMediaItemLive()) continue
                                val snap = eng.timelineSnapshot()
                                _uiState.value = _uiState.value.copy(debugSnapshot = snap)
                            }
                        }
                } else {
                    if (!eng.playWhenReady() && eng.playbackState() != Player.STATE_BUFFERING) {
                        sessionPort.notifyPlaybackPausedByUser()
                    }
                }
            }

            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                userVisibleError = error.message ?: "playback error"
                emitUiState()
            }
        }

    fun attachEngine(hlsEngine: HlsExoEngine) {
        engine?.removeListener(playerListener)
        engine = hlsEngine
        hlsEngine.addListener(playerListener)
        emitUiState()
    }

    fun detachEngine() {
        debugTicker?.cancel()
        debugTicker = null
        engine?.removeListener(playerListener)
        engine = null
        userVisibleError = null
        initialSeekToDefaultDone = false
        _uiState.value = PlaybackUiState.initial(config.stepMs)
    }

    fun selectSource(source: AudioSource) {
        if (source.url.isEmpty()) return
        userVisibleError = null
        initialSeekToDefaultDone = false
        sessionPort.prepareAndPlay(source.url)
        sessionPort.notifyStreamSelected(source.id, source.metricsEligible)
        _uiState.value =
            _uiState.value.copy(
                selectedSourceUrl = source.url,
                selectedStreamId = source.id,
            )
        emitUiState()
    }

    fun syncSelectedSource(source: AudioSource) {
        _uiState.value =
            _uiState.value.copy(
                selectedSourceUrl = source.url,
                selectedStreamId = source.id,
            )
        emitUiState()
    }

    fun togglePlayPause(selectedItem: AudioSource?) {
        val eng = engine ?: return
        if (selectedItem == null) return
        val selectedUrl = _uiState.value.selectedSourceUrl
        if (eng.playbackState() == Player.STATE_IDLE || selectedUrl != selectedItem.url) {
            selectSource(selectedItem)
            return
        }
        if (eng.isPlaying()) {
            eng.pause()
        } else {
            userVisibleError = null
            eng.play()
            sessionPort.notifyStreamSelected(selectedItem.id, selectedItem.metricsEligible)
        }
        emitUiState()
    }

    /** `-` — alejar del live (posición más atrás en la ventana). */
    fun nudgeAwayFromLive() {
        val eng = engine ?: return
        val policy = LiveWindowNavigator.policyFrom(eng.liveTimelineInputs()) ?: return
        val cur = eng.currentPosition()
        val target = policy.clampPosition(cur - config.stepMs)
        eng.seekTo(target)
        emitUiState()
    }

    /** `+` — acercar al live (hasta [Timeline.Window.defaultPositionMs]). */
    fun nudgeTowardLive() {
        val eng = engine ?: return
        val policy = LiveWindowNavigator.policyFrom(eng.liveTimelineInputs()) ?: return
        val cur = eng.currentPosition()
        val target = policy.clampPosition(cur + config.stepMs)
        eng.seekTo(target)
        emitUiState()
    }

    fun seekToDefaultPosition() {
        val eng = engine ?: return
        val policy = LiveWindowNavigator.policyFrom(eng.liveTimelineInputs()) ?: return
        eng.seekTo(policy.clampPosition(policy.defaultPositionMs))
        emitUiState()
    }

    private fun computePhase(eng: HlsExoEngine): PlaybackPhase =
        when (eng.playbackState()) {
            Player.STATE_IDLE -> PlaybackPhase.Idle
            Player.STATE_BUFFERING -> PlaybackPhase.Buffering
            Player.STATE_READY ->
                if (eng.isPlaying()) PlaybackPhase.Playing else PlaybackPhase.Paused
            Player.STATE_ENDED -> PlaybackPhase.Idle
            else -> PlaybackPhase.Idle
        }

    private fun audiblePlayback(eng: HlsExoEngine, selectedUrl: String): Boolean {
        if (selectedUrl.isEmpty()) return false
        val state = eng.playbackState()
        return eng.isPlaying() ||
            state == Player.STATE_BUFFERING ||
            (eng.playWhenReady() && state != Player.STATE_IDLE)
    }

    private fun emitUiState() {
        val eng = engine
        if (eng == null) {
            _uiState.value = PlaybackUiState.initial(config.stepMs)
            return
        }

        val phase =
            if (userVisibleError != null) {
                PlaybackPhase.Error(userVisibleError!!)
            } else {
                computePhase(eng)
            }

        val statusLabel =
            when (phase) {
                is PlaybackPhase.Error ->
                    phase.message.ifBlank { PlaybackUiMapper.statusLabel(phase) }
                else -> PlaybackUiMapper.statusLabel(phase)
            }

        val selectedUrl = _uiState.value.selectedSourceUrl
        val streamId = _uiState.value.selectedStreamId
        val audible = audiblePlayback(eng, selectedUrl)
        val activeIconId = if (audible) streamId else ""

        val isLive = eng.isCurrentMediaItemLive()
        val inputs = eng.liveTimelineInputs()
        val policy = LiveWindowNavigator.policyFrom(inputs)
        val cp = eng.currentPosition()

        val minusEnabled = isLive && (policy?.let { LiveWindowNavigator.shouldEnableMinus(cp, it) } ?: false)
        val plusEnabled = isLive && (policy?.let { LiveWindowNavigator.shouldEnablePlus(cp, it) } ?: false)
        val liveEdgeEnabled = isLive && (policy?.let { LiveWindowNavigator.shouldEnableLiveJump(cp, it) } ?: false)

        _uiState.value =
            _uiState.value.copy(
                phase = phase,
                statusLabel = statusLabel,
                playButtonLabel = PlaybackUiMapper.playButtonLabel(eng.isPlaying()),
                delayStepMs = config.stepMs,
                activeStreamIdForIcon = activeIconId,
                isLive = isLive,
                minusEnabled = minusEnabled,
                plusEnabled = plusEnabled,
                liveEdgeButtonEnabled = liveEdgeEnabled,
            )
    }
}
