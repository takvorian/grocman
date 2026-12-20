package de.tiktak.grocman.core.i18n

import de.tiktak.grocman.core.network.ApiCaller
import de.tiktak.grocman.core.network.ApiClients
import de.tiktak.grocman.core.network.ApiResult
import de.tiktak.grocman.core.network.ServerAddress
import de.tiktak.grocman.core.network.generated.models.LanguageResponse
import de.tiktak.grocman.core.network.map
import de.tiktak.grocman.core.storage.DeviceSettingsRepository
import de.tiktak.grocman.core.storage.TextBundleEntity
import de.tiktak.grocman.core.storage.TextCacheDao
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/**
 * The texts of the app (A00.5, Q-I18N-3/4): server texts cached on the device (conditional request with the ETag),
 * built-in texts as fallback, the language chosen on the device. [texts] changes as soon as the language or the
 * cached server texts change.
 */
class TextRepository(
    private val cache: TextCacheDao,
    private val builtIn: BuiltInTexts,
    private val settings: DeviceSettingsRepository,
    private val apis: ApiClients,
    private val caller: ApiCaller,
    private val systemLanguage: () -> String,
    scope: CoroutineScope,
) {

    /** The language in use: the chosen one, else the system language if built in, else English. */
    val language: StateFlow<String> = settings.settings
        .map { effectiveLanguage(it.language) }
        .distinctUntilChanged()
        .stateIn(scope, SharingStarted.Eagerly, effectiveLanguage(null))

    @OptIn(ExperimentalCoroutinesApi::class)
    val texts: StateFlow<Texts> = language
        .flatMapLatest { chosen ->
            combine(cache.texts(chosen), cache.texts(Texts.ENGLISH)) { server, english ->
                Texts(chosen, server.associate { it.textKey to it.text }, english.associate { it.textKey to it.text }, builtIn)
            }
        }
        .stateIn(scope, SharingStarted.Eagerly, Texts(language.value, emptyMap(), emptyMap(), builtIn))

    /** Chooses the language on this device; the texts change at once (A00.5). */
    suspend fun choose(language: String) = settings.setLanguage(language)

    /**
     * Loads the server texts of the language in use and of English, each only if they changed (`If-None-Match`).
     * Anonymous callers get only the sign-in texts; they never replace texts loaded signed in.
     */
    suspend fun refresh(address: ServerAddress, signedIn: Boolean): ApiResult<Unit> {
        // The stored choice, not [language]: that follows a new choice only once its collector ran.
        val chosen = effectiveLanguage(settings.current().language)
        val results = listOf(chosen, Texts.ENGLISH).distinct().map { refresh(address, it, signedIn) }
        return results.firstOrNull { it is ApiResult.Failure } ?: ApiResult.Success(Unit)
    }

    /** H7: after sign-out only the anonymous texts stay cached. */
    suspend fun forgetSignedInTexts() = cache.keepAnonymousTexts()

    /** The languages to choose from: built-in ones plus the active languages of the server, if it is reachable. */
    suspend fun selectableLanguages(address: ServerAddress?): List<Language> {
        val server = address?.let { serverLanguages(it) } ?: ApiResult.Success(emptyList())
        val sortLanguage = effectiveLanguage(settings.current().language)
        return Languages.merge(builtIn.languages, (server as? ApiResult.Success)?.value.orEmpty(), sortLanguage)
    }

    private suspend fun serverLanguages(address: ServerAddress): ApiResult<List<Language>> =
        caller.call(authenticated = false) {
            apis.forServer(address).i18n.languages(page = 0, size = MAX_PAGE_SIZE, sort = null)
        }.map { page -> page.content.filter(LanguageResponse::active).map { Language(it.code, it.name) } }

    private suspend fun refresh(address: ServerAddress, language: String, signedIn: Boolean): ApiResult<Unit> {
        val stored = cache.bundle(language)
        if (stored != null && stored.server != address.value) {
            cache.clear()
        }
        val cached = stored?.takeIf { it.server == address.value }
        if (!signedIn && cached?.signedIn == true) {
            return ApiResult.Success(Unit)
        }
        val entityTag = cached?.takeIf { it.signedIn == signedIn }?.entityTag
        val result = caller.callForResponse(authenticated = signedIn, accepted = ::isTextAnswer) {
            apis.forServer(address).texts.texts(language, SCOPE, entityTag)
        }
        if (result is ApiResult.Success && result.value.code() == HTTP_OK) {
            val body = result.value.body().orEmpty()
            cache.replace(TextBundleEntity(language, address.value, result.value.headers()[ETAG], signedIn), body)
        }
        return result.map { }
    }

    private fun isTextAnswer(status: Int) = status == HTTP_OK || status == ApiCaller.HTTP_NOT_MODIFIED ||
        status == ApiCaller.HTTP_NOT_FOUND

    private fun effectiveLanguage(chosen: String?) = Languages.effective(chosen, systemLanguage(), builtIn.languages)

    private companion object {
        const val SCOPE = "android"
        const val ETAG = "ETag"
        const val HTTP_OK = 200
        const val MAX_PAGE_SIZE = 500
    }
}
