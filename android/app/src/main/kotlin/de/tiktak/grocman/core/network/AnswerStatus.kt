package de.tiktak.grocman.core.network

import java.lang.reflect.Type
import kotlinx.serialization.SerializationException
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.asResponseBody
import retrofit2.Converter
import retrofit2.Retrofit

/** An answer whose body breaks the contract; [status] is its HTTP status (H5). */
class ContractViolation(val status: Int, cause: Throwable) : RuntimeException(cause)

/**
 * Keeps the HTTP status of an answer for the body converter, which otherwise sees only the body (H5): the interceptor
 * tags the body's media type with the status, the converter reports a body that breaks the contract as
 * [ContractViolation] with that status.
 */
object AnswerStatus {
    private const val PARAMETER = "grocman-status"
    private const val UNKNOWN = 0
    private const val FALLBACK_TYPE = "application/octet-stream"

    val interceptor = Interceptor { chain ->
        val response = chain.proceed(chain.request())
        val body = response.body
        val type = "${body.contentType() ?: FALLBACK_TYPE}; $PARAMETER=${response.code}".toMediaType()
        response.newBuilder().body(body.source().asResponseBody(type, body.contentLength())).build()
    }

    fun statusOf(body: ResponseBody): Int = body.contentType()?.parameter(PARAMETER)?.toIntOrNull() ?: UNKNOWN

    /** Wraps [delegate]: conversion failures of answers become [ContractViolation]. */
    fun converterFactory(delegate: Converter.Factory): Converter.Factory = object : Converter.Factory() {
        override fun responseBodyConverter(type: Type, annotations: Array<out Annotation>, retrofit: Retrofit): Converter<ResponseBody, *>? {
            val inner = delegate.responseBodyConverter(type, annotations, retrofit) ?: return null
            return Converter<ResponseBody, Any?> { body ->
                try {
                    inner.convert(body)
                } catch (invalid: SerializationException) {
                    throw ContractViolation(statusOf(body), invalid)
                } catch (invalid: IllegalArgumentException) {
                    throw ContractViolation(statusOf(body), invalid)
                }
            }
        }

        override fun requestBodyConverter(
            type: Type,
            parameterAnnotations: Array<out Annotation>,
            methodAnnotations: Array<out Annotation>,
            retrofit: Retrofit,
        ): Converter<*, RequestBody>? = delegate.requestBodyConverter(type, parameterAnnotations, methodAnnotations, retrofit)
    }
}
