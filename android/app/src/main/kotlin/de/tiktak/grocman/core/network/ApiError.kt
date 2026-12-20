package de.tiktak.grocman.core.network

/** Why an API call failed: the one error type every feature handles (API-C-5). */
sealed interface ApiError {

    /**
     * The server answered with an error status, normally as RFC 9457 problem details. [code] is the stable error code
     * (`ErrorCodes` of the backend), [detail] the server's text in the requested language, [retryAfterSeconds] the
     * `Retry-After` header (429 `LOGIN_LOCKED`).
     */
    data class Problem(
        val status: Int,
        val code: String?,
        val detail: String?,
        val fieldErrors: List<FieldProblem> = emptyList(),
        val retryAfterSeconds: Long? = null,
    ) : ApiError

    /** No answer: no network, server down, wrong host, timeout (A00.7: the caller shows "no connection"). */
    data object NoConnection : ApiError

    /**
     * H5: a reverse proxy answered 502, 503 or 504 without problem details: the server behind it is down or
     * restarting, so it is not reachable at the moment (for every call, not only at sign-in).
     */
    data class ServerUnavailable(val status: Int, val retryAfterSeconds: Long? = null) : ApiError {
        companion object {
            val STATUSES = 502..504
        }
    }

    /** The server answered, but not in the form of the contract (another server at that address, or a defect). */
    data class InvalidResponse(val status: Int) : ApiError
}

/** One invalid field of a `VALIDATION_FAILED` problem. */
data class FieldProblem(val field: String, val code: String, val message: String)

/** Stable error codes of the backend that the app reacts to. */
object ErrorCodes {
    const val UNAUTHENTICATED = "UNAUTHENTICATED"
    const val INVALID_CREDENTIALS = "INVALID_CREDENTIALS"
    const val LOGIN_LOCKED = "LOGIN_LOCKED"
    const val PASSWORD_CHANGE_REQUIRED = "PASSWORD_CHANGE_REQUIRED"
    const val VALIDATION_FAILED = "VALIDATION_FAILED"
    const val CONCURRENT_MODIFICATION = "CONCURRENT_MODIFICATION"
}
