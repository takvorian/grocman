package de.tiktak.grocman.core.network

import java.util.concurrent.atomic.AtomicInteger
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

/**
 * A [SessionEvent] and the token of the request it answers (`null`: sent without one). An answer may arrive after its
 * session was locked or ended and another user signed in: it says something about that token only (A01.2).
 *
 * @param passwordChanges [SessionEvents.passwordChanges] when the request was sent
 */
class SessionReport(val event: SessionEvent, val token: String?, val passwordChanges: Int) {
    /** Never shows the token (Q-SEC-3). */
    override fun toString(): String = "SessionReport($event)"
}

/** Channel from the API layer to the session manager. */
@Singleton
class SessionEvents @Inject constructor() {
    private val events = MutableSharedFlow<SessionReport>(extraBufferCapacity = BUFFER, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    val flow: SharedFlow<SessionReport> = events.asSharedFlow()

    private val changes = AtomicInteger()

    /** Successful password changes so far: an answer to a request sent before the last one is out of date (W01.3). */
    val passwordChanges: Int get() = changes.get()

    fun passwordChanged() {
        changes.incrementAndGet()
    }

    fun emit(event: SessionEvent, token: String?, passwordChanges: Int = this.passwordChanges) {
        events.tryEmit(SessionReport(event, token, passwordChanges))
    }

    private companion object {
        const val BUFFER = 8
    }
}
