package de.tiktak.grocman.core.storage

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import de.tiktak.grocman.core.network.ServerAddress
import de.tiktak.grocman.core.security.LockDelay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/** Reads and changes the [DeviceSettings] (DataStore). */
class DeviceSettingsRepository(private val store: DataStore<Preferences>) {

    val settings: Flow<DeviceSettings> = store.data.map(::toSettings)

    suspend fun current(): DeviceSettings = settings.first()

    suspend fun setServerAddress(address: ServerAddress) = store.edit { it[SERVER_ADDRESS] = address.value }

    suspend fun setLanguage(language: String) = store.edit { it[LANGUAGE] = language }

    suspend fun setColorScheme(choice: ColorSchemeChoice) = store.edit { it[COLOR_SCHEME] = choice.name }

    /** Set only if [onlyIf] holds when the change is made (it belongs to a session that may end meanwhile). */
    suspend fun setUnlockEnabled(enabled: Boolean, onlyIf: () -> Boolean = { true }): Boolean =
        store.editIf(onlyIf) { it[UNLOCK_ENABLED] = enabled }

    suspend fun setLockDelay(delay: LockDelay) = store.edit { it[LOCK_DELAY] = delay.name }

    private fun toSettings(preferences: Preferences) = DeviceSettings(
        serverAddress = preferences[SERVER_ADDRESS]?.let(ServerAddress::parse),
        language = preferences[LANGUAGE],
        colorScheme = enumOrDefault(preferences[COLOR_SCHEME], ColorSchemeChoice.SYSTEM),
        unlockEnabled = preferences[UNLOCK_ENABLED] ?: false,
        lockDelay = enumOrDefault(preferences[LOCK_DELAY], LockDelay.DEFAULT),
    )

    private inline fun <reified E : Enum<E>> enumOrDefault(name: String?, default: E): E =
        enumValues<E>().firstOrNull { it.name == name } ?: default

    private companion object {
        val SERVER_ADDRESS = stringPreferencesKey("serverAddress")
        val LANGUAGE = stringPreferencesKey("language")
        val COLOR_SCHEME = stringPreferencesKey("colorScheme")
        val UNLOCK_ENABLED = booleanPreferencesKey("unlockEnabled")
        val LOCK_DELAY = stringPreferencesKey("lockDelay")
    }
}
