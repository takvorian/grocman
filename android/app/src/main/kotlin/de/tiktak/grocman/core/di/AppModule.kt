package de.tiktak.grocman.core.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.room.Room
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.Multibinds
import de.tiktak.grocman.core.device.AppVisibility
import de.tiktak.grocman.core.device.DeviceInfo
import de.tiktak.grocman.core.device.MonotonicClock
import de.tiktak.grocman.core.i18n.BuiltInTexts
import de.tiktak.grocman.core.i18n.ResourceBuiltInTexts
import de.tiktak.grocman.core.i18n.TextRepository
import de.tiktak.grocman.core.network.ApiCaller
import de.tiktak.grocman.core.network.ApiClients
import de.tiktak.grocman.core.network.SessionEvents
import de.tiktak.grocman.core.security.AppLock
import de.tiktak.grocman.core.security.DeviceAuthenticator
import de.tiktak.grocman.core.security.KeyStoreGateway
import de.tiktak.grocman.core.security.TokenVault
import de.tiktak.grocman.core.session.AccountService
import de.tiktak.grocman.core.session.SessionEndListener
import de.tiktak.grocman.core.session.SessionManager
import de.tiktak.grocman.core.session.SignInService
import de.tiktak.grocman.core.storage.DeviceSettingsRepository
import de.tiktak.grocman.core.storage.GrocmanDatabase
import de.tiktak.grocman.core.storage.SessionStore
import de.tiktak.grocman.core.storage.TextCacheDao
import java.util.Locale
import javax.inject.Named
import javax.inject.Provider
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** The app's object graph: storage, network, texts, session. Device functions come from [DeviceModule]. */
@Module
@InstallIn(SingletonComponent::class)
object AppModule {
    private const val SETTINGS_STORE = "device_settings"
    private const val SESSION_STORE = "session"

    @Provides
    @Singleton
    @ApplicationScope
    fun applicationScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    @Provides
    @Singleton
    @Named(SETTINGS_STORE)
    fun settingsStore(@ApplicationContext context: Context): DataStore<Preferences> =
        PreferenceDataStoreFactory.create { context.preferencesDataStoreFile(SETTINGS_STORE) }

    @Provides
    @Singleton
    @Named(SESSION_STORE)
    fun sessionDataStore(@ApplicationContext context: Context): DataStore<Preferences> =
        PreferenceDataStoreFactory.create { context.preferencesDataStoreFile(SESSION_STORE) }

    @Provides
    @Singleton
    fun deviceSettings(@Named(SETTINGS_STORE) store: DataStore<Preferences>) = DeviceSettingsRepository(store)

    @Provides
    @Singleton
    fun sessionStore(@Named(SESSION_STORE) store: DataStore<Preferences>) = SessionStore(store)

    @Provides
    @Singleton
    fun database(@ApplicationContext context: Context): GrocmanDatabase =
        Room.databaseBuilder(context, GrocmanDatabase::class.java, GrocmanDatabase.NAME).build()

    @Provides
    fun textCache(database: GrocmanDatabase): TextCacheDao = database.textCache()

    /** Token and language are read lazily: the session and the texts themselves use the API clients. */
    @Provides
    @Singleton
    fun apiClients(session: Provider<SessionManager>, texts: Provider<TextRepository>) =
        ApiClients(tokens = { session.get().bearerToken() }, language = { texts.get().language.value })

    @Provides
    @Singleton
    fun builtInTexts(@ApplicationContext context: Context): BuiltInTexts = ResourceBuiltInTexts(context)

    @Provides
    @Singleton
    fun textRepository(
        cache: TextCacheDao,
        builtIn: BuiltInTexts,
        settings: DeviceSettingsRepository,
        apis: ApiClients,
        caller: ApiCaller,
        @ApplicationScope scope: CoroutineScope,
    ) = TextRepository(cache, builtIn, settings, apis, caller, { Locale.getDefault().language }, scope)

    @Provides
    @Singleton
    fun tokenVault(keys: KeyStoreGateway, authenticator: DeviceAuthenticator) = TokenVault(keys, authenticator)

    @Provides
    @Singleton
    fun appLock(clock: MonotonicClock) = AppLock(clock)

    @Provides
    fun signInService(apis: ApiClients, caller: ApiCaller) = SignInService(apis, caller)

    @Provides
    fun accountService(apis: ApiClients, caller: ApiCaller) = AccountService(apis, caller)

    @Provides
    @Singleton
    fun sessionManager(
        settings: DeviceSettingsRepository,
        store: SessionStore,
        vault: TokenVault,
        authenticator: DeviceAuthenticator,
        signIn: SignInService,
        account: AccountService,
        texts: TextRepository,
        appLock: AppLock,
        device: DeviceInfo,
        endListeners: Set<@JvmSuppressWildcards SessionEndListener>,
        events: SessionEvents,
        visibility: AppVisibility,
        @ApplicationScope scope: CoroutineScope,
    ) = SessionManager(settings, store, vault, authenticator, signIn, account, texts, appLock, device, endListeners, events, visibility, scope)
}

/** Declares the (still empty) set of [SessionEndListener]s; features add theirs with `@IntoSet` (A01.2). */
@Module
@InstallIn(SingletonComponent::class)
interface SessionEndListenersModule {
    @Multibinds
    fun sessionEndListeners(): Set<SessionEndListener>
}
