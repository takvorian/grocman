package de.tiktak.grocman.core.network

import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.serialization.SerializationException
import retrofit2.Response

/**
 * Runs one API call and maps every outcome to an [ApiResult] (API-C-5): problem details, no connection, an answer
 * outside the contract. A 401 on an authenticated call and a 403 `PASSWORD_CHANGE_REQUIRED` are also reported to the
 * session (A01.2, W01.3). Never retries: a repeated call could have side effects (A00.7 comes with the outbox).
 */
@Singleton
class ApiCaller @Inject constructor(private val sessionEvents: SessionEvents) {

    /** A call whose answer has a body. */
    suspend fun <T : Any> call(authenticated: Boolean = true, request: suspend () -> Response<T>): ApiResult<T> =
        when (val result = execute(authenticated, request, ::isSuccess)) {
            is ApiResult.Failure -> result
            is ApiResult.Success -> result.value.body()?.let { ApiResult.Success(it) }
                ?: ApiResult.Failure(ApiError.InvalidResponse(result.value.code()))
        }

    /** A call answered with `204 No Content`. */
    suspend fun callWithoutContent(authenticated: Boolean = true, request: suspend () -> Response<Unit>): ApiResult<Unit> =
        execute(authenticated, request, ::isSuccess).map { }

    /** A call whose answer the caller reads itself, e.g. `304 Not Modified`; [accepted] says which statuses are no error. */
    suspend fun <T : Any> callForResponse(
        authenticated: Boolean = true,
        accepted: (Int) -> Boolean,
        request: suspend () -> Response<T>,
    ): ApiResult<Response<T>> = execute(authenticated, request, accepted)

    private suspend fun <T : Any> execute(
        authenticated: Boolean,
        request: suspend () -> Response<T>,
        accepted: (Int) -> Boolean,
    ): ApiResult<Response<T>> {
        val passwordChanges = sessionEvents.passwordChanges
        val response = try {
            request()
        } catch (_: IOException) {
            return ApiResult.Failure(ApiError.NoConnection)
        } catch (violation: ContractViolation) {
            return ApiResult.Failure(ApiError.InvalidResponse(violation.status))
        } catch (_: SerializationException) {
            return ApiResult.Failure(ApiError.InvalidResponse(UNKNOWN_STATUS))
        } catch (_: IllegalArgumentException) {
            return ApiResult.Failure(ApiError.InvalidResponse(UNKNOWN_STATUS))
        }
        return if (accepted(response.code())) ApiResult.Success(response) else failure(response, authenticated, passwordChanges)
    }

    private fun failure(response: Response<*>, authenticated: Boolean, passwordChanges: Int): ApiResult<Nothing> {
        val problem = ProblemReader.read(response)
        val sentToken = HeaderInterceptor.bearerTokenOf(response.raw().request)
        when {
            authenticated && problem.status == HTTP_UNAUTHORIZED -> sessionEvents.emit(SessionEvent.TOKEN_REJECTED, sentToken)
            problem.status == HTTP_FORBIDDEN && problem.code == ErrorCodes.PASSWORD_CHANGE_REQUIRED ->
                sessionEvents.emit(SessionEvent.PASSWORD_CHANGE_REQUIRED, sentToken, passwordChanges)
        }
        return ApiResult.Failure(classified(problem))
    }

    /** H5: the one place that tells a proxy's "server down" from an answer of the server. */
    private fun classified(problem: ApiError.Problem): ApiError =
        if (problem.code == null && problem.status in ApiError.ServerUnavailable.STATUSES) {
            ApiError.ServerUnavailable(problem.status, problem.retryAfterSeconds)
        } else {
            problem
        }

    private fun isSuccess(status: Int): Boolean = status in SUCCESS

    companion object {
        const val HTTP_UNAUTHORIZED = 401
        const val HTTP_FORBIDDEN = 403
        const val HTTP_NOT_FOUND = 404
        const val HTTP_NOT_MODIFIED = 304
        const val HTTP_TOO_MANY_REQUESTS = 429
        private val SUCCESS = 200..299
        private const val UNKNOWN_STATUS = 0
    }
}
