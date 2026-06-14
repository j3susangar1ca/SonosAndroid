package com.example.domain.fsm

import android.util.Log
import com.example.domain.model.Track
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.LinkedList
import java.util.Queue

sealed class JukeboxState {
    object StateIdle : JukeboxState()
    data class StatePlaying(val track: Track, val progressSeconds: Int = 0, val volume: Int = 50) : JukeboxState()
    data class StatePaused(val track: Track, val progressSeconds: Int = 0, val volume: Int = 50) : JukeboxState()
    data class StateTransitioning(val currentTrack: Track?, val nextTarget: JukeboxState) : JukeboxState()
}

sealed class JukeboxEvent {
    data class EventAdd(val track: Track) : JukeboxEvent()
    data class EventPlayNow(val track: Track) : JukeboxEvent()
    data class EventPlayFromQueue(val index: Int) : JukeboxEvent()
    object EventPlay : JukeboxEvent()
    object EventPause : JukeboxEvent()
    object EventResume : JukeboxEvent()
    object EventSkip : JukeboxEvent()
    object EventAckOk : JukeboxEvent()
    object EventAckFail : JukeboxEvent()
    object EventEOF : JukeboxEvent()
    object EventClear : JukeboxEvent()
    data class EventSetVolume(val volume: Int) : JukeboxEvent()
    data class EventRemoveFromQueue(val index: Int) : JukeboxEvent()
}

class JukeboxFsmEngine(
    val ringBuffer: CircularRingBuffer<Track>,
    private val onLogTransaction: (String) -> Unit
) {
    private val _state = MutableStateFlow<JukeboxState>(JukeboxState.StateIdle)
    val state: StateFlow<JukeboxState> = _state.asStateFlow()

    // Deferred command FIFO collection for StateTransitioning safety
    private val deferredCmds: Queue<JukeboxEvent> = LinkedList()

    @Synchronized
    fun processEvent(event: JukeboxEvent) {
        val currentState = _state.value
        Log.d("JukeboxFsm", "Processing event: $event in state: $currentState")

        // 1. Intercept user-initiated playback actions when transitioning
        if (currentState is JukeboxState.StateTransitioning && isPlaybackEvent(event)) {
            deferredCmds.offer(event)
            onLogTransaction("deferred_${getEventName(event)}")
            Log.d("JukeboxFsm", "Playback event deferred inside StateTransitioning queue: $event")
            return
        }

        // 2. Normal execution
        executeEvent(event)
    }

    private fun isPlaybackEvent(event: JukeboxEvent): Boolean {
        return event is JukeboxEvent.EventPlayNow ||
                event is JukeboxEvent.EventPlayFromQueue ||
                event is JukeboxEvent.EventPlay ||
                event is JukeboxEvent.EventPause ||
                event is JukeboxEvent.EventResume ||
                event is JukeboxEvent.EventSkip
    }

    private fun executeEvent(event: JukeboxEvent) {
        val currentState = _state.value
        when (event) {
            is JukeboxEvent.EventAdd -> {
                ringBuffer.enqueue(event.track)
                onLogTransaction("append_${event.track.id}")
                if (currentState is JukeboxState.StateIdle) {
                    // Auto-start play if idle
                    val nextTrack = ringBuffer.dequeue()
                    if (nextTrack != null) {
                        _state.value = JukeboxState.StateTransitioning(
                            currentTrack = null,
                            nextTarget = JukeboxState.StatePlaying(nextTrack, 0, 50)
                        )
                    }
                }
            }

            is JukeboxEvent.EventPlayNow -> {
                val currentTrack = getCurrentTrack(currentState)
                _state.value = JukeboxState.StateTransitioning(
                    currentTrack = currentTrack,
                    nextTarget = JukeboxState.StatePlaying(event.track, 0, getCurrentVolume(currentState))
                )
                onLogTransaction("playnow_${event.track.id}")
            }

            is JukeboxEvent.EventPlayFromQueue -> {
                val track = ringBuffer.removeAt(event.index)
                if (track != null) {
                    val currentTrack = getCurrentTrack(currentState)
                    _state.value = JukeboxState.StateTransitioning(
                        currentTrack = currentTrack,
                        nextTarget = JukeboxState.StatePlaying(track, 0, getCurrentVolume(currentState))
                    )
                    onLogTransaction("playfromqueue_${track.id}")
                }
            }

            is JukeboxEvent.EventPlay -> {
                val curr = getCurrentTrack(currentState)
                if (curr != null) {
                    _state.value = JukeboxState.StatePlaying(curr, getProgress(currentState), getCurrentVolume(currentState))
                    onLogTransaction("play_${curr.id}")
                } else {
                    val nextTrack = ringBuffer.dequeue()
                    if (nextTrack != null) {
                        _state.value = JukeboxState.StatePlaying(nextTrack, 0, getCurrentVolume(currentState))
                        onLogTransaction("play_${nextTrack.id}")
                    }
                }
            }

            is JukeboxEvent.EventPause -> {
                when (currentState) {
                    is JukeboxState.StatePlaying -> {
                        _state.value = JukeboxState.StateTransitioning(
                            currentTrack = currentState.track,
                            nextTarget = JukeboxState.StatePaused(
                                currentState.track,
                                currentState.progressSeconds,
                                currentState.volume
                            )
                        )
                        onLogTransaction("pause_${currentState.track.id}")
                    }
                    else -> {}
                }
            }

            is JukeboxEvent.EventResume -> {
                when (currentState) {
                    is JukeboxState.StatePaused -> {
                        _state.value = JukeboxState.StateTransitioning(
                            currentTrack = currentState.track,
                            nextTarget = JukeboxState.StatePlaying(
                                currentState.track,
                                currentState.progressSeconds,
                                currentState.volume
                            )
                        )
                        onLogTransaction("resume_${currentState.track.id}")
                    }
                    else -> {}
                }
            }

            is JukeboxEvent.EventSkip -> {
                val nextTrack = ringBuffer.dequeue()
                val currentTrack = getCurrentTrack(currentState)
                if (nextTrack != null) {
                    _state.value = JukeboxState.StateTransitioning(
                        currentTrack = currentTrack,
                        nextTarget = JukeboxState.StatePlaying(nextTrack, 0, getCurrentVolume(currentState))
                    )
                    onLogTransaction("skip_to_${nextTrack.id}")
                } else {
                    _state.value = JukeboxState.StateTransitioning(
                        currentTrack = currentTrack,
                        nextTarget = JukeboxState.StateIdle
                    )
                    onLogTransaction("skip_to_idle")
                }
            }

            is JukeboxEvent.EventAckOk -> {
                if (currentState is JukeboxState.StateTransitioning) {
                    Log.d("JukeboxFsm", "Transition success! Setting state to ${currentState.nextTarget}")
                    _state.value = currentState.nextTarget
                    onLogTransaction("ack_ok")
                    flushDeferredCommands()
                }
            }

            is JukeboxEvent.EventAckFail -> {
                if (currentState is JukeboxState.StateTransitioning) {
                    Log.d("JukeboxFsm", "Transition fail! Returning to StateIdle or state recover")
                    _state.value = JukeboxState.StateIdle
                    onLogTransaction("ack_fail")
                    flushDeferredCommands()
                }
            }

            is JukeboxEvent.EventEOF -> {
                val currentTrack = getCurrentTrack(currentState)
                val nextTrack = ringBuffer.dequeue()
                if (nextTrack != null) {
                    _state.value = JukeboxState.StateTransitioning(
                        currentTrack = currentTrack,
                        nextTarget = JukeboxState.StatePlaying(nextTrack, 0, getCurrentVolume(currentState))
                    )
                } else {
                    _state.value = JukeboxState.StateIdle
                }
                onLogTransaction("eof")
            }

            is JukeboxEvent.EventClear -> {
                ringBuffer.clear()
                _state.value = JukeboxState.StateIdle
                onLogTransaction("clear")
            }

            is JukeboxEvent.EventSetVolume -> {
                val current = _state.value
                when (current) {
                    is JukeboxState.StatePlaying -> {
                        _state.value = current.copy(volume = event.volume)
                    }
                    is JukeboxState.StatePaused -> {
                        _state.value = current.copy(volume = event.volume)
                    }
                    is JukeboxState.StateTransitioning -> {
                        val next = current.nextTarget
                        if (next is JukeboxState.StatePlaying) {
                            _state.value = current.copy(nextTarget = next.copy(volume = event.volume))
                        } else if (next is JukeboxState.StatePaused) {
                            _state.value = current.copy(nextTarget = next.copy(volume = event.volume))
                        }
                    }
                    else -> {}
                }
                onLogTransaction("volume_${event.volume}")
            }

            is JukeboxEvent.EventRemoveFromQueue -> {
                val removed = ringBuffer.removeAt(event.index)
                if (removed != null) {
                    onLogTransaction("dequeue_${removed.id}")
                }
            }
        }
    }

    private fun flushDeferredCommands() {
        while (deferredCmds.isNotEmpty()) {
            val cmd = deferredCmds.poll()
            Log.d("JukeboxFsm", "Flushing deferred command: $cmd")
            executeEvent(cmd)
        }
    }

    // Progress tick controller helper
    @Synchronized
    fun tickProgress() {
        val current = _state.value
        if (current is JukeboxState.StatePlaying) {
            val newProg = current.progressSeconds + 1
            if (newProg >= current.track.durationSeconds) {
                processEvent(JukeboxEvent.EventEOF)
            } else {
                _state.value = current.copy(progressSeconds = newProg)
            }
        }
    }

    private fun getCurrentTrack(state: JukeboxState): Track? {
        return when (state) {
            is JukeboxState.StatePlaying -> state.track
            is JukeboxState.StatePaused -> state.track
            is JukeboxState.StateTransitioning -> state.currentTrack
            is JukeboxState.StateIdle -> null
        }
    }

    private fun getProgress(state: JukeboxState): Int {
        return when (state) {
            is JukeboxState.StatePlaying -> state.progressSeconds
            is JukeboxState.StatePaused -> state.progressSeconds
            else -> 0
        }
    }

    private fun getCurrentVolume(state: JukeboxState): Int {
        return when (state) {
            is JukeboxState.StatePlaying -> state.volume
            is JukeboxState.StatePaused -> state.volume
            is JukeboxState.StateTransitioning -> getCurrentVolume(state.nextTarget)
            is JukeboxState.StateIdle -> 50
        }
    }

    private fun getEventName(event: JukeboxEvent): String {
        return when (event) {
            is JukeboxEvent.EventAdd -> "add"
            is JukeboxEvent.EventPlayNow -> "playnow"
            is JukeboxEvent.EventPlayFromQueue -> "playfromqueue"
            is JukeboxEvent.EventPlay -> "play"
            is JukeboxEvent.EventPause -> "pause"
            is JukeboxEvent.EventResume -> "resume"
            is JukeboxEvent.EventSkip -> "skip"
            is JukeboxEvent.EventAckOk -> "ackok"
            is JukeboxEvent.EventAckFail -> "ackfail"
            is JukeboxEvent.EventEOF -> "eof"
            is JukeboxEvent.EventClear -> "clear"
            is JukeboxEvent.EventSetVolume -> "volume"
            is JukeboxEvent.EventRemoveFromQueue -> "remove"
        }
    }
}
