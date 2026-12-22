package de.tiktak.grocman.core.network

import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response

/**
 * Adds `Authorization: Bearer <token>` when a session exists and `Accept-Language` of the chosen language. Nothing of
 * a request or answer is ever logged: they carry tokens and passwords.
 */
class HeaderInterceptor(private val tokens: BearerTokenSource, private val language: LanguageSource) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request().newBuilder().header(ACCEPT_LANGUAGE, language.languageTag())
        tokens.bearerToken()?.let { request.header(AUTHORIZATION, BEARER + it) }
        return chain.proceed(request.build())
    }

    companion object {
        private const val ACCEPT_LANGUAGE = "Accept-Language"
        private const val AUTHORIZATION = "Authorization"
        private const val BEARER = "Bearer "

        /** The bearer token [request] was sent with; `null` when it had none. */
        fun bearerTokenOf(request: Request): String? = request.header(AUTHORIZATION)?.removePrefix(BEARER)
    }
}
