package de.tiktak.grocman.core.network

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/** What an API answer says about the session; the session manager reacts (A01.2, W01.3). */
enum class SessionEvent {
    /** 401 on an authenticated call: the token was revoked or has expired. */
    TOKEN_REJECTED,

    /** 403 `PASSWORD_CHANGE_REQUIRED`: only the password change is open. */
    PASSWORD_CHANGE_REQUIRED,
}

/** Channel from the API layer to the session manager. */
@Singleton
class SessionEvents @Inject constructor() {
    private val events = MutableSharedFlow<SessionEvent>(extraBufferCapacity = BUFFER, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    val flow: SharedFlow<SessionEvent> = events.asSharedFlow()

    fun emit(event: SessionEvent) {
        events.tryEmit(event)
    }

    private companion object {
        const val BUFFER = 8
    }
}
