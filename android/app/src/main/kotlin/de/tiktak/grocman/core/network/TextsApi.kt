package de.tiktak.grocman.core.network

import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Path
import retrofit2.http.Query

/**
 * `GET /i18n/{locale}` with `If-None-Match` (Q-I18N-3). Hand-written because the contract hides the header, so the
 * generated `I18nApi.texts` cannot make a conditional request.
 */
interface TextsApi {
    @GET("api/v1/i18n/{locale}")
    suspend fun texts(
        @Path("locale") locale: String,
        @Query("scope") scope: String,
        @Header("If-None-Match") entityTag: String?,
    ): Response<Map<String, String>>
}
