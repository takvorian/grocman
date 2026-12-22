package de.tiktak.grocman.testing

import de.tiktak.grocman.core.network.ServerAddress
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.Headers

/**
 * A GrocMan server for tests: answers by method and path, records every request. Answers are set per route with
 * [on]; unknown routes answer 404 with a problem detail like the real server.
 */
class FakeServer : AutoCloseable {
    private val server = MockWebServer()
    private val routes = mutableMapOf<String, ArrayDeque<MockResponse>>()
    private val sticky = mutableMapOf<String, MockResponse>()
    private val holds = ConcurrentHashMap<String, Hold>()
    val requests = ConcurrentLinkedQueue<RecordedRequest>()

    init {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                requests += request
                val route = "${request.method} ${request.url.encodedPath}"
                val response = synchronized(routes) { routes[route]?.removeFirstOrNull() ?: sticky[route] } ?: notFound()
                holds.remove(route)?.blockCaller()
                return response
            }
        }
        server.start()
    }

    val address: ServerAddress get() = requireNotNull(ServerAddress.parse(server.url("/").toString()))

    /** Queues [response] for one request; with [always] it answers every request after the queued ones. */
    fun on(method: String, path: String, response: MockResponse, always: Boolean = false) {
        val route = "$method $path"
        synchronized(routes) {
            if (always) sticky[route] = response else routes.getOrPut(route) { ArrayDeque() }.addLast(response)
        }
    }

    /** Holds the next answer of this route, as it is set when the request arrives, until the test releases it. */
    fun holdNext(method: String, path: String): Hold = Hold().also { holds["$method $path"] = it }

    fun requestsTo(method: String, path: String): List<RecordedRequest> =
        requests.filter { it.method == method && it.url.encodedPath == path }

    override fun close() = server.close()

    companion object {
        fun json(status: Int, body: String, headers: Map<String, String> = emptyMap()): MockResponse =
            MockResponse.Builder().code(status).headers(Headers.headersOf(*headerArray(headers + ("Content-Type" to "application/json"))))
                .body(body).build()

        fun problem(status: Int, code: String, detail: String = "detail of $code", headers: Map<String, String> = emptyMap(), errors: String = "[]") =
            MockResponse.Builder().code(status)
                .headers(Headers.headersOf(*headerArray(headers + ("Content-Type" to "application/problem+json"))))
                .body("""{"type":"about:blank","status":$status,"code":"$code","detail":"$detail","instance":"/x","errors":$errors}""")
                .build()

        fun noContent(): MockResponse = MockResponse.Builder().code(204).build()

        fun notFound() = problem(404, "NOT_FOUND")

        private fun headerArray(headers: Map<String, String>) = headers.flatMap { listOf(it.key, it.value) }.toTypedArray()
    }
}

/** JSON as the real server sends it. */
object ServerJson {
    /** The languages the backend ships texts in (`LanguageResponse.shipped`). */
    private val SHIPPED_LANGUAGES = setOf("en", "de")

    fun me(
        id: Long = 7,
        displayName: String = "Alex Example",
        username: String = "alex",
        permissions: List<String> = listOf("STOCK_READ"),
        mustChangePassword: Boolean = false,
        language: String? = null,
        version: Long = 3,
    ): String {
        val languageJson = language?.let { ""","language":"$it"""" }.orEmpty()
        val permissionsJson = permissions.joinToString(",") { "\"$it\"" }
        return """{"id":$id,"version":$version,"username":"$username","displayName":"$displayName","roles":[{"id":1,"name":"Household"}],""" +
            """"permissions":[$permissionsJson],"mustChangePassword":$mustChangePassword,"colorScheme":"SYSTEM"$languageJson}"""
    }

    fun tokenSignIn(token: String = "gms_secret", tokenId: Long = 42, me: String = me()): String =
        """{"token":"$token","accessToken":{"id":$tokenId,"name":"Example Phone 1","createdAt":"2026-12-18T10:15:30.123456Z","current":false},"user":$me}"""

    fun languages(vararg languages: Pair<String, String>): String {
        val content = languages.joinToString(",") { (code, name) ->
            """{"code":"$code","name":"$name","active":true,"defaultLanguage":${code == "en"},"shipped":${code in SHIPPED_LANGUAGES}}"""
        }
        return """{"content":[$content],"page":0,"size":500,"totalElements":${languages.size}}"""
    }

    fun texts(vararg texts: Pair<String, String>): String =
        texts.joinToString(",", "{", "}") { (key, text) -> "\"$key\":\"$text\"" }
}
