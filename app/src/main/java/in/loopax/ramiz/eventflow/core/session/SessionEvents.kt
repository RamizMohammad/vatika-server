package `in`.loopax.ramiz.eventflow.core.session

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/** Things the network layer learns that the screens must react to (sign out, venue paused). */
sealed interface SessionEvent {
    /** The session is gone. [code] is the API error code, e.g. session_ended, code_ended, wrong_device. */
    data class SignedOut(val code: String) : SessionEvent

    /** The venue was paused by EventFlow. */
    data object VenuePaused : SessionEvent
}

class SessionEvents {
    private val _events = MutableSharedFlow<SessionEvent>(extraBufferCapacity = 8, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val events: SharedFlow<SessionEvent> = _events.asSharedFlow()

    fun emit(event: SessionEvent) {
        _events.tryEmit(event)
    }
}
