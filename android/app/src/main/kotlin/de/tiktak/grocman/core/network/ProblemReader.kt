package de.tiktak.grocman.core.network

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import retrofit2.Response

/**
 * Turns an error answer into [ApiError.Problem]. The body is read leniently by hand (H5): only `code`, `detail` and
 * `errors[{field, code, message}]` matter and every property is optional, so a problem detail without `instance` or
 * `title` (a proxy, an older or newer server) still yields its code. A body that is no problem detail keeps only the
 * status.
 */
object ProblemReader {

    private const val RETRY_AFTER = "Retry-After"
    private const val DATE = "Date"
    private const val MILLIS_PER_SECOND = 1000L
    private const val CODE = "code"
    private const val DETAIL = "detail"
    private const val ERRORS = "errors"
    private const val FIELD = "field"
    private const val MESSAGE = "message"

    fun read(response: Response<*>): ApiError.Problem {
        val problem = response.errorBody()?.use { body -> parse(body.string()) }
        return ApiError.Problem(
            status = response.code(),
            code = problem?.string(CODE),
            detail = problem?.string(DETAIL),
            fieldErrors = problem?.let(::fieldErrors).orEmpty(),
            retryAfterSeconds = retryAfterSeconds(response),
        )
    }

    /**
     * `Retry-After` in seconds or as HTTP date (H5); a date counts from the answer's `Date`, else from when the answer
     * arrived, so that the device clock does not matter.
     */
    private fun retryAfterSeconds(response: Response<*>): Long? {
        val headers = response.headers()
        val value = headers[RETRY_AFTER]?.trim() ?: return null
        value.toLongOrNull()?.let { return it }
        val until = headers.getDate(RETRY_AFTER) ?: return null
        val now = headers.getDate(DATE)?.time ?: response.raw().receivedResponseAtMillis
        return ((until.time - now + MILLIS_PER_SECOND - 1) / MILLIS_PER_SECOND).coerceAtLeast(0)
    }

    private fun fieldErrors(problem: JsonObject): List<FieldProblem> =
        (problem[ERRORS] as? JsonArray).orEmpty().mapNotNull { element ->
            val error = element as? JsonObject ?: return@mapNotNull null
            val field = error.string(FIELD) ?: return@mapNotNull null
            val code = error.string(CODE) ?: return@mapNotNull null
            FieldProblem(field, code, error.string(MESSAGE).orEmpty())
        }

    private fun JsonObject.string(name: String): String? = (this[name] as? JsonPrimitive)?.takeIf { it.isString }?.content

    private fun parse(body: String): JsonObject? = try {
        Json.parseToJsonElement(body) as? JsonObject
    } catch (_: SerializationException) {
        null
    }
}
