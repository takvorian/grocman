package de.tiktak.grocman.core.network

/** The bearer token of the current session, `null` before sign-in and while the app is locked (Q-SEC-11). */
fun interface BearerTokenSource {
    fun bearerToken(): String?
}

/** The language the user chose, sent as `Accept-Language` so that server texts match the app (API-C-5). */
fun interface LanguageSource {
    fun languageTag(): String
}
