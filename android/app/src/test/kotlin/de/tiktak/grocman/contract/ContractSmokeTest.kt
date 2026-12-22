package de.tiktak.grocman.contract

import de.tiktak.grocman.core.network.ApiCaller
import de.tiktak.grocman.core.network.ApiClients
import de.tiktak.grocman.core.network.ApiError
import de.tiktak.grocman.core.network.ApiResult
import de.tiktak.grocman.core.network.ServerAddress
import de.tiktak.grocman.core.network.SessionEvent
import de.tiktak.grocman.core.network.SessionEvents
import de.tiktak.grocman.core.network.errorOrNull
import de.tiktak.grocman.core.network.valueOrNull
import de.tiktak.grocman.core.session.AccountService
import de.tiktak.grocman.core.session.SignInResult
import de.tiktak.grocman.core.session.SignInService
import java.util.UUID
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * The app's real API layer against a running backend (not part of `check`):
 * `./gradlew :app:contractSmokeTest -PgrocmanServer=http://localhost:18600`, backend started with the profile `dev`
 * (administrator `admin` / `development`, password change pending). Changes the administrator's password of that
 * in-memory database; never run it against a real installation.
 */
class ContractSmokeTest {

    private val server = System.getProperty("grocman.server").orEmpty()
    private var token: String? = null
    private var language = "en"
    private val events = SessionEvents()
    private val caller = ApiCaller(events)
    private val apis = ApiClients({ token }, { language })

    @Test
    fun `contract of the app's API layer`() = runTest {
        assumeTrue("Set -PgrocmanServer to run the contract smoke test", server.isNotBlank())
        val address = requireNotNull(ServerAddress.parse(server))
        val signIn = SignInService(apis, caller)
        val account = AccountService(apis, caller)
        val received = mutableListOf<SessionEvent>()
        val collector = launch { events.flow.collect { received += it.event } }

        step("wrong credentials: 401 INVALID_CREDENTIALS, mapped without naming the wrong part") {
            assertEquals(SignInResult.InvalidCredentials, signIn.signIn(address, "nobody-${UUID.randomUUID()}", "wrong", "Smoke test"))
        }

        val issued = step("token sign-in POST /auth/tokens") {
            val result = signIn.signIn(address, "admin", "development", "Smoke test device") as SignInResult.Success
            assertTrue(result.response.token.startsWith("gms_"))
            assertTrue(result.response.user.mustChangePassword)
            result.response
        }
        token = issued.token

        step("pending password change: GET /me works, GET /me/tokens is 403 PASSWORD_CHANGE_REQUIRED") {
            assertTrue(account.me(address).valueOrNull()!!.mustChangePassword)
            val blocked = caller.call { apis.forServer(address).auth.listOwnTokens() }.errorOrNull() as ApiError.Problem
            assertEquals(403, blocked.status)
            assertEquals("PASSWORD_CHANGE_REQUIRED", blocked.code)
        }

        step("PUT /me/password with the token") {
            val wrong = account.changePassword(address, "not the password", "Smoke-${UUID.randomUUID()}").errorOrNull() as ApiError.Problem
            assertEquals(400, wrong.status)
            assertTrue(wrong.fieldErrors.isNotEmpty())
            assertEquals(ApiResult.Success(Unit), account.changePassword(address, "development", "Smoke-${UUID.randomUUID()}"))
        }

        val user = step("GET /me after the change") {
            val me = account.me(address).valueOrNull()!!
            assertTrue(!me.mustChangePassword)
            assertTrue(me.permissions.isNotEmpty())
            me
        }

        step("PATCH /me language de and back") {
            val german = account.updateLanguage(address, user, "de") { true }.valueOrNull()!!
            assertEquals("de", german.language)
            assertEquals("en", account.updateLanguage(address, user, "en") { true }.valueOrNull()!!.language)
        }

        listOf("en", "de").forEach { locale ->
            step("texts $locale: 200 with ETag, then 304 for the conditional request") {
                language = locale
                val first = caller.callForResponse(accepted = { it == 200 || it == 304 }) {
                    apis.forServer(address).texts.texts(locale, "android", null)
                }.valueOrNull()!!
                assertEquals(200, first.code())
                val entityTag = requireNotNull(first.headers()["ETag"]) { "No ETag" }
                val texts = first.body()!!
                assertTrue(texts.keys.any { it.startsWith("android.nav.") })
                assertTrue(texts.keys.any { it.startsWith("common.") })
                assertTrue(texts.keys.none { it.startsWith("web.") || it.startsWith("server.") })
                val second = caller.callForResponse(accepted = { it == 200 || it == 304 }) {
                    apis.forServer(address).texts.texts(locale, "android", entityTag)
                }.valueOrNull()!!
                assertEquals(304, second.code())
            }
        }

        step("anonymous texts: only android.login.* and common.app.*") {
            val saved = token
            token = null
            val anonymous = caller.call(authenticated = false) { apis.forServer(address).texts.texts("en", "android", null) }.valueOrNull()!!
            assertTrue(anonymous.isNotEmpty())
            assertTrue(anonymous.keys.joinToString(), anonymous.keys.all { it.startsWith("android.login.") || it.startsWith("common.app.") })
            // The shipped app name (common.app.name) is the title of the sign-in screen and the launcher label.
            assertTrue("common.app.name" in anonymous.keys)
            token = saved
        }

        step("languages GET /i18n/languages with size 500") {
            val languages = caller.call(authenticated = false) { apis.forServer(address).i18n.languages(page = 0, size = 500, sort = null) }
            assertTrue(languages.valueOrNull()!!.content.any { it.code == "en" })
        }

        step("own token list GET /me/tokens marks this token as current") {
            val tokens = caller.call { apis.forServer(address).auth.listOwnTokens() }.valueOrNull()!!
            val own = tokens.content.single { it.id == issued.accessToken.id }
            assertTrue(own.current)
            assertEquals("Smoke test device", own.name)
        }

        step("sign-out DELETE /me/tokens/{id}, then the token is rejected with 401") {
            assertEquals(ApiResult.Success(Unit), account.revokeToken(address, issued.accessToken.id))
            val rejected = account.me(address).errorOrNull() as ApiError.Problem
            assertEquals(401, rejected.status)
            assertEquals("UNAUTHENTICATED", rejected.code)
        }

        testScheduler.runCurrent()
        collector.cancel()
        step("session events: 403 PASSWORD_CHANGE_REQUIRED and the final 401") {
            assertEquals(listOf(SessionEvent.PASSWORD_CHANGE_REQUIRED, SessionEvent.TOKEN_REJECTED), received)
        }
    }

    private inline fun <T> step(name: String, block: () -> T): T {
        val result = block()
        println("OK  $name")
        return result
    }
}
