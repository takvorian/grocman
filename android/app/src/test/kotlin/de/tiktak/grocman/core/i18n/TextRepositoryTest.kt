@file:OptIn(ExperimentalCoroutinesApi::class)

package de.tiktak.grocman.core.i18n

import kotlinx.coroutines.ExperimentalCoroutinesApi
import de.tiktak.grocman.testing.eventually
import de.tiktak.grocman.core.network.ApiCaller
import de.tiktak.grocman.core.network.ApiClients
import de.tiktak.grocman.core.network.ApiError
import de.tiktak.grocman.core.network.ApiResult
import de.tiktak.grocman.core.network.SessionEvents
import de.tiktak.grocman.core.storage.DeviceSettingsRepository
import de.tiktak.grocman.core.storage.TextBundleEntity
import de.tiktak.grocman.testing.FakeServer
import de.tiktak.grocman.testing.InMemoryTextCacheDao
import de.tiktak.grocman.testing.ServerJson
import de.tiktak.grocman.testing.TEST_BUILT_IN_TEXTS
import de.tiktak.grocman.testing.InMemoryDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** A00.5 / Q-I18N-3 / Q-I18N-4: server texts cached on the device, conditional with the ETag, the language switch. */
class TextRepositoryTest {

    private val server = FakeServer()
    private val cache = InMemoryTextCacheDao()
    private val start = TextKey("android.nav.start")

    @After
    fun stop() = server.close()

    private fun TestScope.repository(scope: CoroutineScope = backgroundScope, systemLanguage: String = "en"): Pair<TextRepository, DeviceSettingsRepository> {
        val settings = DeviceSettingsRepository(InMemoryDataStore())
        val apis = ApiClients({ null }, { "en" })
        return TextRepository(cache, TEST_BUILT_IN_TEXTS, settings, apis, ApiCaller(SessionEvents()), { systemLanguage }, scope) to settings
    }

    @Test
    fun `A00_5 without a choice the system language is used if built in`() = runTest(UnconfinedTestDispatcher()) {
        assertEquals("de", repository(systemLanguage = "de").first.language.value)
        assertEquals("en", repository(systemLanguage = "ja").first.language.value)
    }

    @Test
    fun `A00_5 choosing a language changes the texts at once`() = runTest(UnconfinedTestDispatcher()) {
        val (texts, settings) = repository()
        cache.replace(TextBundleEntity("de", server.address.value, "\"d\"", true), mapOf("android.nav.start" to "Übersicht"))

        texts.choose("de")

        assertEquals("de", settings.current().language)
        assertEquals("Übersicht", eventually { texts.texts.first { it.language == "de" } }[start])
    }

    @Test
    fun `Q-I18N-4 server texts replace the cache and override the built-in ones`() = runTest(UnconfinedTestDispatcher()) {
        val (texts, _) = repository()
        server.on("GET", "/api/v1/i18n/en", FakeServer.json(200, ServerJson.texts("android.nav.start" to "Home"), mapOf("ETag" to "\"v1\"")))

        assertEquals(ApiResult.Success(Unit), texts.refresh(server.address, signedIn = true))

        assertEquals(TextBundleEntity("en", server.address.value, "\"v1\"", true), cache.bundle("en"))
        assertEquals("Home", eventually { texts.texts.first { it[start] == "Home" } }[start])
        val request = server.requests.single()
        assertNull(request.headers["If-None-Match"])
        assertEquals("android", request.url.queryParameter("scope"))
    }

    @Test
    fun `Q-I18N-3 the next request is conditional and 304 keeps the cache`() = runTest(UnconfinedTestDispatcher()) {
        val (texts, _) = repository()
        cache.replace(TextBundleEntity("en", server.address.value, "\"v1\"", true), mapOf("android.nav.start" to "Home"))
        server.on("GET", "/api/v1/i18n/en", MockResponse.Builder().code(304).build())

        texts.refresh(server.address, signedIn = true)

        assertEquals("\"v1\"", server.requests.single().headers["If-None-Match"])
        assertEquals(mapOf("android.nav.start" to "Home"), cache.textsOf("en"))
    }

    @Test
    fun `Q-I18N-4 the chosen language and English are both refreshed, a language unknown to the server is no error`() =
        runTest(UnconfinedTestDispatcher()) {
            val (texts, _) = repository()
            texts.choose("fr")
            eventually { texts.language.first { it == "fr" } }
            server.on("GET", "/api/v1/i18n/fr", FakeServer.problem(404, "NOT_FOUND"))
            server.on("GET", "/api/v1/i18n/en", FakeServer.json(200, "{}"))

            assertEquals(ApiResult.Success(Unit), texts.refresh(server.address, signedIn = false))
            assertEquals(setOf("/api/v1/i18n/fr", "/api/v1/i18n/en"), server.requests.map { it.url.encodedPath }.toSet())
            assertNull(cache.bundle("fr"))
        }

    @Test
    fun `Q-I18N-3 anonymous texts never replace the texts loaded signed in`() = runTest(UnconfinedTestDispatcher()) {
        val (texts, _) = repository()
        cache.replace(TextBundleEntity("en", server.address.value, "\"all\"", true), mapOf("android.nav.start" to "Home"))

        texts.refresh(server.address, signedIn = false)

        assertEquals(0, server.requests.size)
    }

    @Test
    fun `Q-I18N-3 signed in, texts loaded anonymously are fetched again without ETag`() = runTest(UnconfinedTestDispatcher()) {
        val (texts, _) = repository()
        cache.replace(TextBundleEntity("en", server.address.value, "\"login\"", false), mapOf("android.login.title" to "Sign in"))
        server.on("GET", "/api/v1/i18n/en", FakeServer.json(200, ServerJson.texts("android.nav.start" to "Home")))

        texts.refresh(server.address, signedIn = true)

        assertNull(server.requests.single().headers["If-None-Match"])
        assertEquals(TextBundleEntity("en", server.address.value, null, true), cache.bundle("en"))
    }

    @Test
    fun `A00_7 a failed refresh reports the error and keeps the cache`() = runTest(UnconfinedTestDispatcher()) {
        val (texts, _) = repository()
        cache.replace(TextBundleEntity("en", server.address.value, "\"v1\"", true), mapOf("android.nav.start" to "Home"))
        val address = server.address
        server.close()

        assertEquals(ApiResult.Failure(ApiError.NoConnection), texts.refresh(address, signedIn = true))
        assertEquals(mapOf("android.nav.start" to "Home"), cache.textsOf("en"))
    }

    @Test
    fun `A00_5 selectable languages are the built-in ones plus the active ones of the server`() = runTest(UnconfinedTestDispatcher()) {
        val (texts, _) = repository()
        val page = ServerJson.languages("en" to "English", "de" to "Deutsch", "fr" to "Français")
            .replace("""{"code":"fr","name":"Français","active":true""", """{"code":"fr","name":"Français","active":false""")
        server.on("GET", "/api/v1/i18n/languages", FakeServer.json(200, page.replace("]", """,{"code":"it","name":"Italiano","active":true,"defaultLanguage":false,"shipped":false}]""")))

        assertEquals(listOf("de", "en"), texts.selectableLanguages(null).map { it.code })
        assertEquals(listOf("de", "en", "it"), texts.selectableLanguages(server.address).map { it.code })
        assertEquals("500", server.requests.single().url.queryParameter("size"))
        val address = server.address
        server.close()
        assertEquals(listOf("de", "en"), texts.selectableLanguages(address).map { it.code })
    }

    @Test
    fun `H7 texts cached from another server are dropped, never shown and not sent as ETag`() = runTest(UnconfinedTestDispatcher()) {
        cache.replace(TextBundleEntity("en", "https://other.example.org", "\"old\"", true), mapOf("android.nav.start" to "Elsewhere"))
        server.on("GET", "/api/v1/i18n/en", FakeServer.json(200, ServerJson.texts("android.login.intro" to "Hello"), mapOf("ETag" to "\"n\"")))
        val (texts, _) = repository()

        texts.refresh(server.address, signedIn = false)

        assertNull(server.requests.single().headers["If-None-Match"])
        assertEquals(mapOf("android.login.intro" to "Hello"), cache.textsOf("en"))
        assertEquals(TextBundleEntity("en", server.address.value, "\"n\"", false), cache.bundle("en"))
    }

    @Test
    fun `H7 after sign-out only the anonymous texts stay`() = runTest(UnconfinedTestDispatcher()) {
        cache.replace(
            TextBundleEntity("en", server.address.value, "\"all\"", true),
            mapOf("android.nav.start" to "Home", "android.login.intro" to "Hello", "common.app.name" to "GrocMan"),
        )
        val (texts, _) = repository()

        texts.forgetSignedInTexts()

        assertEquals(mapOf("android.login.intro" to "Hello", "common.app.name" to "GrocMan"), cache.textsOf("en"))
        assertEquals(TextBundleEntity("en", server.address.value, null, false), cache.bundle("en"))
    }
}
