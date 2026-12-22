package de.tiktak.grocman.core.network

import app.cash.turbine.test
import de.tiktak.grocman.core.network.generated.models.TokenSignInRequest
import de.tiktak.grocman.testing.FakeServer
import de.tiktak.grocman.testing.ServerJson
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.SocketEffect
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * API-C-5 / A01.2: the API layer against a fake server: headers, problem details mapped to one error type, session
 * events, no connection.
 */
class ApiCallerTest {

    private val server = FakeServer()
    private var token: String? = "gms_secret"
    private val events = SessionEvents()
    private val caller = ApiCaller(events)
    private val apis = ApiClients({ token }, { "de" }).forServer(server.address)

    @After
    fun stop() = server.close()

    @Test
    fun `Q-SEC-3 sends the bearer token and the chosen language`() = runTest {
        server.on("GET", "/api/v1/me", FakeServer.json(200, ServerJson.me()))

        val result = caller.call { apis.auth.me() }

        assertEquals("Alex Example", result.valueOrNull()!!.displayName)
        val request = server.requests.single()
        assertEquals("Bearer gms_secret", request.headers["Authorization"])
        assertEquals("de", request.headers["Accept-Language"])
    }

    @Test
    fun `Q-SEC-3 without a session no Authorization header is sent`() = runTest {
        token = null
        server.on("GET", "/api/v1/me", FakeServer.problem(401, "UNAUTHENTICATED"))

        caller.call(authenticated = false) { apis.auth.me() }

        assertNull(server.requests.single().headers["Authorization"])
    }

    @Test
    fun `API-C-5 a problem detail becomes one typed error with field errors`() = runTest {
        server.on(
            "POST",
            "/api/v1/auth/tokens",
            FakeServer.problem(400, "VALIDATION_FAILED", "Invalid", errors = """[{"field":"username","code":"NOT_BLANK","message":"Required"}]"""),
        )

        val error = caller.call(authenticated = false) { apis.auth.issueToken(TokenSignInRequest("", "x", "Phone")) }.errorOrNull()

        assertEquals(
            ApiError.Problem(400, "VALIDATION_FAILED", "Invalid", listOf(FieldProblem("username", "NOT_BLANK", "Required"))),
            error,
        )
    }

    @Test
    fun `A01_1 lock-out carries the waiting time from Retry-After`() = runTest {
        server.on("POST", "/api/v1/auth/tokens", FakeServer.problem(429, "LOGIN_LOCKED", headers = mapOf("Retry-After" to " 120 ")))

        val error = caller.call(authenticated = false) { apis.auth.issueToken(TokenSignInRequest("a", "b", "c")) }.errorOrNull()

        assertEquals(120L, (error as ApiError.Problem).retryAfterSeconds)
        assertEquals("LOGIN_LOCKED", error.code)
    }

    @Test
    fun `API-C-5 an error body that is no problem detail keeps the status`() = runTest {
        server.on("GET", "/api/v1/me", MockResponse.Builder().code(500).body("<html>Oops</html>").build())

        assertEquals(ApiError.Problem(500, null, null), caller.call { apis.auth.me() }.errorOrNull())
    }

    @Test
    fun `H5 502 to 504 without problem details mean the server is not reachable at the moment, for every call`() = runTest {
        listOf(502, 503, 504).forEach { status ->
            server.on("GET", "/api/v1/me", MockResponse.Builder().code(status).body("<html>Bad gateway</html>").build())
            assertEquals(ApiError.ServerUnavailable(status), caller.call { apis.auth.me() }.errorOrNull())
        }
        // A problem detail of the server itself with such a status stays a problem.
        server.on("GET", "/api/v1/me", FakeServer.problem(503, "MAINTENANCE"))
        assertEquals("MAINTENANCE", (caller.call { apis.auth.me() }.errorOrNull() as ApiError.Problem).code)
    }

    @Test
    fun `A01_1 H5 an answer outside the contract is an invalid response that keeps its status`() = runTest {
        server.on("GET", "/api/v1/me", FakeServer.json(200, """{"hello":"world"}"""))

        assertEquals(ApiError.InvalidResponse(200), caller.call { apis.auth.me() }.errorOrNull())
    }

    @Test
    fun `API-C strict JSON a value of the wrong JSON type is rejected`() = runTest {
        server.on("GET", "/api/v1/me", FakeServer.json(200, ServerJson.me().replace("\"permissions\":[\"STOCK_READ\"]", "\"permissions\":\"STOCK_READ\"")))
        server.on("GET", "/api/v1/me", FakeServer.json(200, ServerJson.me().replace("\"displayName\":\"Alex Example\"", "\"displayName\":null")))

        assertEquals(ApiError.InvalidResponse(200), caller.call { apis.auth.me() }.errorOrNull())
        assertEquals(ApiError.InvalidResponse(200), caller.call { apis.auth.me() }.errorOrNull())
    }

    @Test
    fun `API-C an unknown permission of a newer server does not break the answer`() = runTest {
        server.on("GET", "/api/v1/me", FakeServer.json(200, ServerJson.me(permissions = listOf("STOCK_READ", "FUTURE_PERMISSION"))))

        assertEquals(2, caller.call { apis.auth.me() }.valueOrNull()!!.permissions.size)
    }

    @Test
    fun `API-C-5 an empty success body where content was expected is an invalid response`() = runTest {
        server.on("GET", "/api/v1/me", MockResponse.Builder().code(204).build())

        assertEquals(ApiError.InvalidResponse(204), caller.call { apis.auth.me() }.errorOrNull())
    }

    @Test
    fun `A00_7 no answer is no connection`() = runTest {
        val unreachable = ApiClients({ token }, { "de" }).forServer(server.address)
        server.close()

        assertEquals(ApiError.NoConnection, caller.call { unreachable.auth.me() }.errorOrNull())
    }

    @Test
    fun `A00_7 a connection closed by the server is no connection`() = runTest {
        server.on("GET", "/api/v1/me", MockResponse.Builder().onResponseStart(SocketEffect.ShutdownConnection).build())
        assertEquals(ApiError.NoConnection, caller.call { apis.auth.me() }.errorOrNull())
    }

    @Test
    fun `A01_2 a 401 on an authenticated call ends the session`() = runTest {
        server.on("GET", "/api/v1/me", FakeServer.problem(401, "UNAUTHENTICATED"))

        events.flow.test {
            caller.call { apis.auth.me() }
            val report = awaitItem()
            assertEquals(SessionEvent.TOKEN_REJECTED, report.event)
            assertEquals("gms_secret", report.token)
        }
    }

    @Test
    fun `A01_2 a 401 names the token the request was sent with, not the one in force when the answer arrives`() = runTest {
        server.on("GET", "/api/v1/me", FakeServer.problem(401, "UNAUTHENTICATED"))
        server.on("GET", "/api/v1/me", FakeServer.problem(401, "UNAUTHENTICATED"))

        events.flow.test {
            val answer = server.holdNext("GET", "/api/v1/me")
            val call = launch { caller.call { apis.auth.me() } }
            answer.awaitArrival()
            token = "gms_next"
            answer.release()
            call.join()
            assertEquals("gms_secret", awaitItem().token)
            token = null
            caller.call { apis.auth.me() }
            assertNull(awaitItem().token)
        }
    }

    @Test
    fun `A01_1 a 401 of the sign-in itself does not end a session`() = runTest {
        server.on("POST", "/api/v1/auth/tokens", FakeServer.problem(401, "INVALID_CREDENTIALS"))

        events.flow.test {
            caller.call(authenticated = false) { apis.auth.issueToken(TokenSignInRequest("a", "b", "c")) }
            expectNoEvents()
        }
    }

    @Test
    fun `W01_3 a pending password change is reported to the session`() = runTest {
        server.on("GET", "/api/v1/me/tokens", FakeServer.problem(403, "PASSWORD_CHANGE_REQUIRED"))

        events.flow.test {
            caller.call { apis.auth.listOwnTokens() }
            assertEquals(SessionEvent.PASSWORD_CHANGE_REQUIRED, awaitItem().event)
        }
    }

    @Test
    fun `other 403 answers are no session event`() = runTest {
        server.on("GET", "/api/v1/me/tokens", FakeServer.problem(403, "FORBIDDEN"))

        events.flow.test {
            caller.call { apis.auth.listOwnTokens() }
            expectNoEvents()
        }
    }

    @Test
    fun `callWithoutContent maps 204 to Unit`() = runTest {
        server.on("DELETE", "/api/v1/me/tokens/42", FakeServer.noContent())

        assertEquals(Unit, caller.callWithoutContent { apis.auth.revokeOwnToken(42) }.valueOrNull())
    }

    @Test
    fun `Q-I18N-3 conditional texts request accepts 304`() = runTest {
        server.on("GET", "/api/v1/i18n/de", MockResponse.Builder().code(304).build())

        val result = caller.callForResponse(accepted = { it == 200 || it == 304 }) { apis.texts.texts("de", "android", "\"abc\"") }

        assertEquals(304, result.valueOrNull()!!.code())
        val request = server.requests.single()
        assertEquals("\"abc\"", request.headers["If-None-Match"])
        assertEquals("android", request.url.queryParameter("scope"))
    }

    @Test
    fun `ApiResult map keeps failures`() {
        val failure: ApiResult<Int> = ApiResult.Failure(ApiError.NoConnection)
        assertEquals(failure, failure.map { it + 1 })
        assertEquals(ApiResult.Success(2), ApiResult.Success(1).map { it + 1 })
        assertNull(failure.valueOrNull())
        assertNull(ApiResult.Success(1).errorOrNull())
    }

    @Test
    fun `instants are ISO-8601 strings and invalid ones fail`() {
        val instant = java.time.Instant.parse("2026-12-18T10:15:30.123456Z")
        val serializer = InstantSerializer
        val text = ApiJson.json.encodeToString(serializer, instant)
        assertEquals("\"2026-12-18T10:15:30.123456Z\"", text)
        assertEquals(instant, ApiJson.json.decodeFromString(serializer, text))
        assertTrue(runCatching { ApiJson.json.decodeFromString(serializer, "\"yesterday\"") }.exceptionOrNull() is kotlinx.serialization.SerializationException)
    }

    @Test
    fun `H5 API-C-5 a problem without instance or title still yields its code, incomplete field errors are skipped`() = runTest {
        val body = """{"code":"LOGIN_LOCKED","detail":7,"errors":[{"field":"username","code":"NOT_BLANK"},{"code":"X"},"junk"]}"""
        server.on("GET", "/api/v1/me", FakeServer.json(429, body))

        assertEquals(
            ApiError.Problem(429, "LOGIN_LOCKED", null, listOf(FieldProblem("username", "NOT_BLANK", ""))),
            caller.call { apis.auth.me() }.errorOrNull(),
        )
    }

    @Test
    fun `H5 a JSON body that is no object keeps only the status`() = runTest {
        server.on("GET", "/api/v1/me", FakeServer.json(500, "[1,2]"))

        assertEquals(ApiError.Problem(500, null, null), caller.call { apis.auth.me() }.errorOrNull())
    }

    @Test
    fun `H5 Q-SEC-3 a redirect to another host never carries the bearer token`() = runTest {
        FakeServer().use { other ->
            other.on("GET", "/elsewhere", FakeServer.json(200, ServerJson.me()))
            val target = other.address.baseUrl.replace("localhost", "127.0.0.1") + "elsewhere"
            server.on("GET", "/api/v1/me", MockResponse.Builder().code(302).addHeader("Location", target).build())

            caller.call { apis.auth.me() }

            assertEquals("Bearer gms_secret", server.requests.single().headers["Authorization"])
            assertNull(other.requests.single().headers["Authorization"])
        }
    }

    @Test
    fun `H5 Retry-After as HTTP date counts from the answer's Date`() = runTest {
        val headers = mapOf("Date" to "Sat, 19 Dec 2026 10:00:00 GMT", "Retry-After" to "Sat, 19 Dec 2026 10:02:00 GMT")
        server.on("POST", "/api/v1/auth/tokens", FakeServer.problem(429, "LOGIN_LOCKED", headers = headers))

        val error = caller.call(authenticated = false) { apis.auth.issueToken(TokenSignInRequest("a", "b", "c")) }.errorOrNull()

        assertEquals(120L, (error as ApiError.Problem).retryAfterSeconds)
    }

    @Test
    fun `N5 a negative Retry-After counts as absent`() = runTest {
        server.on("POST", "/api/v1/auth/tokens", FakeServer.problem(429, "LOGIN_LOCKED", headers = mapOf("Retry-After" to "-5")))

        val error = caller.call(authenticated = false) { apis.auth.issueToken(TokenSignInRequest("a", "b", "c")) }.errorOrNull()

        assertNull((error as ApiError.Problem).retryAfterSeconds)
    }

    @Test
    fun `N5 a problem body larger than the limit keeps only the status also without a declared length`() = runTest {
        val padding = "x".repeat(ProblemReader.MAX_BODY_BYTES.toInt())
        val body = """{"type":"about:blank","status":400,"code":"VALIDATION_FAILED","detail":"$padding"}"""
        server.on(
            "POST",
            "/api/v1/auth/tokens",
            MockResponse.Builder().code(400).addHeader("Content-Type", "application/problem+json").chunkedBody(body, CHUNK_BYTES).build(),
        )

        assertEquals(ApiError.Problem(400, null, null), caller.call(authenticated = false) { apis.auth.issueToken(TokenSignInRequest("a", "b", "c")) }.errorOrNull())
    }

    @Test
    fun `N5 a problem body larger than the limit keeps only the status`() = runTest {
        val padding = "x".repeat(ProblemReader.MAX_BODY_BYTES.toInt())
        server.on("POST", "/api/v1/auth/tokens", FakeServer.problem(400, "VALIDATION_FAILED", detail = padding))
        server.on("POST", "/api/v1/auth/tokens", FakeServer.problem(400, "VALIDATION_FAILED", detail = "short"))

        assertEquals(ApiError.Problem(400, null, null), caller.call(authenticated = false) { apis.auth.issueToken(TokenSignInRequest("a", "b", "c")) }.errorOrNull())
        assertEquals("short", (caller.call(authenticated = false) { apis.auth.issueToken(TokenSignInRequest("a", "b", "c")) }.errorOrNull() as ApiError.Problem).detail)
    }

    @Test
    fun `H5 Retry-After that is neither seconds nor a date is ignored`() = runTest {
        server.on("POST", "/api/v1/auth/tokens", FakeServer.problem(429, "LOGIN_LOCKED", headers = mapOf("Retry-After" to "soon")))

        val error = caller.call(authenticated = false) { apis.auth.issueToken(TokenSignInRequest("a", "b", "c")) }.errorOrNull()

        assertNull((error as ApiError.Problem).retryAfterSeconds)
    }

    private companion object {
        const val CHUNK_BYTES = 4096
    }
}
