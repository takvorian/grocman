package de.tiktak.grocman.core.session

/** Where the app is in the life of a session (A01.1, A01.2, A00.11); the shell shows the matching screen. */
sealed interface SessionState {
    /** Reading the stored session. */
    data object Starting : SessionState

    /** No session: the sign-in screen, with an optional [notice] why. */
    data class SignedOut(val notice: SignOutNotice? = null) : SessionState

    /** A session exists, but the token stays encrypted until the user unlocks (A00.11). */
    data object Locked : SessionState

    /** Signed in, but only the password change is open (W01.3). */
    data class PasswordChangeRequired(val user: UserProfile) : SessionState

    /** Signed in for the first time on this device: offer unlocking with a biometric (A01.1). */
    data class UnlockOffer(val user: UserProfile) : SessionState

    /** Signed in; [notice] tells about a limitation of this session. */
    data class SignedIn(val user: UserProfile, val notice: SessionNotice? = null) : SessionState
}

/** A limitation of the current session that the shell shows. */
enum class SessionNotice {
    /** H2 / Q-SEC-11: the keystore failed, the token is kept only in memory: signed out when the app ends, no unlocking. */
    TOKEN_NOT_STORED,
}

/** Why the sign-in screen is shown. */
sealed interface SignOutNotice {
    /** The user signed out and the token was revoked. */
    data object SignedOut : SignOutNotice

    /** Signed out on the device, but the server was unreachable: the token [tokenName] must be revoked on the web. */
    data class SignedOutOffline(val tokenName: String) : SignOutNotice

    /** Signed out while locked: the token [tokenName] is revoked at the next sign-in of this user here (H6). */
    data class SignedOutLocked(val tokenName: String) : SignOutNotice

    /** The server rejected the token: revoked or expired (A01.2). */
    data object SessionEnded : SignOutNotice

    /** The keystore key was invalidated: new fingerprint or device lock removed (A00.11). */
    data object KeyInvalidated : SignOutNotice
}

/** How a session ended, for the [SessionEndListener]s. */
enum class SessionEnd {
    /** The user signed out deliberately. */
    SIGNED_OUT,

    /** The token is lost (revoked, expired, key invalidated): local data that must survive is kept (A01.2). */
    TOKEN_LOST,
}

/**
 * Hook for features that keep data per session (A01.2): the outbox (A00.7) keeps its entries when the token is lost and
 * sends them after the next sign-in. Register an implementation with Hilt `@IntoSet`.
 */
fun interface SessionEndListener {
    suspend fun onSessionEnded(end: SessionEnd)
}
