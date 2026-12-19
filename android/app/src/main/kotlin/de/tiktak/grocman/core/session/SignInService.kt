package de.tiktak.grocman.core.session

import de.tiktak.grocman.core.network.ApiCaller
import de.tiktak.grocman.core.network.ApiClients
import de.tiktak.grocman.core.network.ApiError
import de.tiktak.grocman.core.network.ApiResult
import de.tiktak.grocman.core.network.ErrorCodes
import de.tiktak.grocman.core.network.ServerAddress
import de.tiktak.grocman.core.network.generated.models.TokenSignInRequest
import de.tiktak.grocman.core.network.generated.models.TokenSignInResponse

/** Outcome of the app's sign-in (A01.1). */
sealed interface SignInResult {
    class Success(val response: TokenSignInResponse) : SignInResult {
        /** Never shows the token (H8): the generated response prints every property. */
        override fun toString(): String = "Success(tokenId=${response.accessToken.id})"
    }

    /** Wrong user name or password, or an inactive user: the answer never says which (W01.2). */
    data object InvalidCredentials : SignInResult

    /** 429 `LOGIN_LOCKED` after five failures (Q-SEC-4); [retryAfterSeconds] from `Retry-After`. */
    data class LockedOut(val retryAfterSeconds: Long?) : SignInResult

    /** No answer from the address. */
    data object Unreachable : SignInResult

    /** Something answers, but not a GrocMan server (404, HTML, …). */
    data object NotGrocman : SignInResult

    /** Any other error, with the HTTP status when there was an answer. */
    data class Failed(val status: Int?) : SignInResult
}

/** `POST /auth/tokens` with the device name (Q-SEC-3), mapped to [SignInResult]. */
class SignInService(private val apis: ApiClients, private val caller: ApiCaller) {

    suspend fun signIn(address: ServerAddress, username: String, password: String, deviceName: String): SignInResult {
        val request = TokenSignInRequest(deviceName = deviceName, password = password, username = username)
        return when (val result = caller.call(authenticated = false) { apis.forServer(address).auth.issueToken(request) }) {
            is ApiResult.Success -> SignInResult.Success(result.value)
            is ApiResult.Failure -> failure(result.error)
        }
    }

    private fun failure(error: ApiError): SignInResult = when (error) {
        ApiError.NoConnection -> SignInResult.Unreachable
        is ApiError.InvalidResponse -> SignInResult.NotGrocman
        is ApiError.Problem -> when {
            error.code == ErrorCodes.INVALID_CREDENTIALS -> SignInResult.InvalidCredentials
            error.code == ErrorCodes.LOGIN_LOCKED -> SignInResult.LockedOut(error.retryAfterSeconds)
            // H5: a reverse proxy answers 502-504 without a problem detail while the server is down or restarting.
            error.code == null && error.status in PROXY_UNAVAILABLE -> SignInResult.Unreachable
            error.code == null && (error.status in SUCCESS || error.status == ApiCaller.HTTP_NOT_FOUND) -> SignInResult.NotGrocman
            else -> SignInResult.Failed(error.status)
        }
    }

    private companion object {
        val PROXY_UNAVAILABLE = 502..504
        val SUCCESS = 200..299
    }
}
