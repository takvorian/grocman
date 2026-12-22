package de.tiktak.grocman.testing

import de.tiktak.grocman.core.i18n.TextRepository
import de.tiktak.grocman.core.network.ApiCaller
import de.tiktak.grocman.core.network.ApiClients
import de.tiktak.grocman.core.network.ServerAddress
import de.tiktak.grocman.core.network.SessionEvents
import de.tiktak.grocman.core.security.AppLock
import de.tiktak.grocman.core.security.LockDelay
import de.tiktak.grocman.core.security.TokenVault
import de.tiktak.grocman.core.session.AccountService
import de.tiktak.grocman.core.session.SessionEnd
import de.tiktak.grocman.core.session.SessionEndListener
import de.tiktak.grocman.core.session.SessionManager
import de.tiktak.grocman.core.session.SessionState
import de.tiktak.grocman.core.session.SignInService
import de.tiktak.grocman.core.storage.DeviceSettingsRepository
import de.tiktak.grocman.core.storage.OrphanedToken
import de.tiktak.grocman.core.storage.SessionStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first

/** Built-in texts of the tests: a few keys in English and German. */
val TEST_BUILT_IN_TEXTS = MapBuiltInTexts(
    mapOf(
        "en" to mapOf("android.unlock.prompt.title" to "Unlock GrocMan", "android.nav.start" to "Start"),
        "de" to mapOf("android.unlock.prompt.title" to "GrocMan entsperren", "android.nav.start" to "Start"),
    ),
)

/**
 * The whole session layer with fakes for every device function and a [FakeServer]: what SessionManager, the
 * repositories and the view models run against.
 */
class SessionFixture(
    val scope: CoroutineScope,
    val server: FakeServer = FakeServer(),
    previous: SessionFixture? = null,
) : AutoCloseable {
    val clock = FakeClock()
    val visibility = FakeAppVisibility()
    val keys: FakeKeyStoreGateway = previous?.keys ?: FakeKeyStoreGateway()
    val authenticator = FakeDeviceAuthenticator()
    val device = FakeDeviceInfo()
    val events = SessionEvents()
    val caller = ApiCaller(events)
    val settingsData: InMemoryDataStore = previous?.settingsData ?: InMemoryDataStore()
    val settings = DeviceSettingsRepository(settingsData)
    val sessionData: InMemoryDataStore = previous?.sessionData ?: InMemoryDataStore()
    val store = SessionStore(sessionData)
    val cache: InMemoryTextCacheDao = previous?.cache ?: InMemoryTextCacheDao()
    val endedSessions = mutableListOf<SessionEnd>()
    val appLock = AppLock(clock)
    var systemLanguage = "en"

    /** Runs on the HTTP client's thread right before a request gets the bearer token. */
    var beforeTokenIsRead: () -> Unit = {}

    private var sessionManager: SessionManager? = null
    val apis: ApiClients = ApiClients({ beforeTokenIsRead(); sessionManager?.bearerToken() }, { texts.language.value })
    val texts: TextRepository = TextRepository(cache, TEST_BUILT_IN_TEXTS, settings, apis, caller, { systemLanguage }, scope)
    val session: SessionManager

    init {
        session = SessionManager(
            settings = settings,
            store = store,
            vault = TokenVault(keys, authenticator),
            authenticator = authenticator,
            signInService = SignInService(apis, caller),
            account = AccountService(apis, caller),
            texts = texts,
            appLock = appLock,
            device = device,
            endListeners = setOf(SessionEndListener { endedSessions += it }),
            events = events,
            visibility = visibility,
            scope = scope,
        )
        sessionManager = session
    }

    val address: ServerAddress get() = server.address

    /** The app started again on the same device: same storage and keys, a new process. */
    fun restarted(scope: CoroutineScope = this.scope): SessionFixture = SessionFixture(scope, server, previous = this)

    /** Answers for a sign-in of the user [me]; `/me` and `PATCH /me` answer with it, the texts are empty. */
    fun prepareSignIn(me: String = ServerJson.me(), tokenId: Long = 42, token: String = "gms_secret") {
        server.on("POST", "/api/v1/auth/tokens", FakeServer.json(200, ServerJson.tokenSignIn(token, tokenId, me)))
        server.on("GET", "/api/v1/me", FakeServer.json(200, me), always = true)
        server.on("PATCH", "/api/v1/me", FakeServer.json(200, me), always = true)
        server.on("GET", "/api/v1/i18n/en", FakeServer.json(200, "{}", mapOf("ETag" to "\"en1\"")), always = true)
        server.on("GET", "/api/v1/i18n/de", FakeServer.json(200, "{}", mapOf("ETag" to "\"de1\"")), always = true)
    }

    suspend fun signedIn(me: String = ServerJson.me()) {
        prepareSignIn(me)
        session.start()
        session.signIn(address, "alex", "secret")
    }

    suspend fun awaitState(predicate: (SessionState) -> Boolean): SessionState =
        eventually { session.state.first(predicate) }

    /** Waits until the revocation of old tokens, which goes on behind the sign-in, has left exactly [tokens] (H6). */
    suspend fun awaitOrphanedTokens(tokens: Set<OrphanedToken>) =
        eventually { sessionData.data.first { store.orphanedTokens() == tokens } }

    /** Changes the lock delay and waits until the session manager has got it. */
    suspend fun setLockDelay(delay: LockDelay) {
        settings.setLockDelay(delay)
        settingsData.awaitDelivered()
    }

    /** The app goes to the background once the session manager knows the current settings; returns when it has decided. */
    suspend fun goToBackground() {
        settingsData.awaitDelivered()
        visibility.background()
        visibility.awaitHandled()
    }

    /** The app comes back once the session manager knows the current settings; returns when it has decided. */
    suspend fun returnToForeground() {
        settingsData.awaitDelivered()
        visibility.foreground()
        visibility.awaitHandled()
    }

    override fun close() {
        settingsData.releaseHolds()
        sessionData.releaseHolds()
        server.close()
    }
}
