package de.tiktak.grocman.core.network

import de.tiktak.grocman.core.network.generated.apis.AuthApi
import de.tiktak.grocman.core.network.generated.apis.I18nApi
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

/** The interfaces of one server. */
class ServerApis(val auth: AuthApi, val i18n: I18nApi, val texts: TextsApi)

/**
 * Builds the API interfaces for a server address (the one the user typed or the stored one). One HTTP client for all,
 * with bearer token and language from the session; interfaces are kept per address.
 */
class ApiClients(tokens: BearerTokenSource, language: LanguageSource) {

    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .addInterceptor(HeaderInterceptor(tokens, language))
        .addInterceptor(AnswerStatus.interceptor)
        // H5: never follow a redirect between https and http; OkHttp drops the Authorization header on a redirect to
        // another host or port, so the bearer token never leaves the server the user entered.
        .followSslRedirects(false)
        .connectTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .readTimeout(READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .callTimeout(CALL_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .build()

    private val apis = ConcurrentHashMap<ServerAddress, ServerApis>()

    fun forServer(address: ServerAddress): ServerApis = apis.getOrPut(address) { create(address) }

    private fun create(address: ServerAddress): ServerApis {
        val retrofit = Retrofit.Builder()
            .baseUrl(address.baseUrl)
            .client(httpClient)
            .addConverterFactory(AnswerStatus.converterFactory(ApiJson.json.asConverterFactory(JSON.toMediaType())))
            .build()
        return ServerApis(
            auth = retrofit.create(AuthApi::class.java),
            i18n = retrofit.create(I18nApi::class.java),
            texts = retrofit.create(TextsApi::class.java),
        )
    }

    private companion object {
        const val JSON = "application/json"
        const val CONNECT_TIMEOUT_SECONDS = 10L
        const val READ_TIMEOUT_SECONDS = 20L
        const val CALL_TIMEOUT_SECONDS = 30L
    }
}
