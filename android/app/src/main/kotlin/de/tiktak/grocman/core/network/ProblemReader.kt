package de.tiktak.grocman.core.network

import de.tiktak.grocman.core.network.generated.models.Problem
import kotlinx.serialization.SerializationException
import retrofit2.Response

/** Turns an error answer into [ApiError.Problem]; a body that is no problem detail keeps only the status. */
object ProblemReader {

    private const val RETRY_AFTER = "Retry-After"

    fun read(response: Response<*>): ApiError.Problem {
        val problem = response.errorBody()?.use { body -> parse(body.string()) }
        return ApiError.Problem(
            status = response.code(),
            code = problem?.code,
            detail = problem?.detail,
            fieldErrors = problem?.errors.orEmpty().map { FieldProblem(it.field, it.code, it.message) },
            retryAfterSeconds = response.headers()[RETRY_AFTER]?.trim()?.toLongOrNull(),
        )
    }

    private fun parse(body: String): Problem? = try {
        ApiJson.json.decodeFromString(Problem.serializer(), body)
    } catch (_: SerializationException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }
}
