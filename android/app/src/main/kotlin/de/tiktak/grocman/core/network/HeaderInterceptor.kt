package de.tiktak.grocman.core.network

import okhttp3.Interceptor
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

    private companion object {
        const val ACCEPT_LANGUAGE = "Accept-Language"
        const val AUTHORIZATION = "Authorization"
        const val BEARER = "Bearer "
    }
}
