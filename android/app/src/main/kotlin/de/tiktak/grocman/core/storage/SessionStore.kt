package de.tiktak.grocman.core.storage

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import de.tiktak.grocman.core.network.ApiJson
import de.tiktak.grocman.core.security.KeyProtection
import de.tiktak.grocman.core.security.SealedToken
import de.tiktak.grocman.core.session.UserProfile
import java.util.Base64
import kotlinx.coroutines.flow.first
import kotlinx.serialization.SerializationException

/**
 * What the device keeps of a session (A01.1): the encrypted token, its id and name on the server and the last known
 * user. The token itself is never stored in plain text, the password never at all. Token ids whose token is lost
 * (A00.11: key invalidated) are kept until they can be revoked with the next sign-in.
 */
class SessionStore(private val store: DataStore<Preferences>) {

    /** The stored session, or `null` when the device is signed out. */
    suspend fun load(): StoredSession? {
        val preferences = store.data.first()
        val sealed = sealedToken(preferences) ?: return null
        return StoredSession(
            token = sealed,
            tokenId = preferences[TOKEN_ID] ?: return null,
            tokenName = preferences[TOKEN_NAME].orEmpty(),
            user = preferences[USER]?.let(::decodeUser),
        )
    }

    suspend fun save(session: StoredSession) = store.edit { preferences ->
        writeToken(preferences, session.token)
        preferences[TOKEN_ID] = session.tokenId
        preferences[TOKEN_NAME] = session.tokenName
        session.user?.let { preferences[USER] = ApiJson.json.encodeToString(UserProfile.serializer(), it) }
    }

    suspend fun saveToken(token: SealedToken) = store.edit { writeToken(it, token) }

    suspend fun saveUser(user: UserProfile) =
        store.edit { it[USER] = ApiJson.json.encodeToString(UserProfile.serializer(), user) }

    /** Forgets the session; [orphanedTokenId] is remembered for revocation when the token itself is lost. */
    suspend fun clear(orphanedTokenId: Long? = null) = store.edit { preferences ->
        val orphans = preferences[ORPHANED_TOKEN_IDS].orEmpty() + listOfNotNull(orphanedTokenId?.toString())
        preferences.clear()
        if (orphans.isNotEmpty()) {
            preferences[ORPHANED_TOKEN_IDS] = orphans
        }
    }

    suspend fun orphanedTokenIds(): Set<Long> =
        store.data.first()[ORPHANED_TOKEN_IDS].orEmpty().mapNotNull(String::toLongOrNull).toSet()

    suspend fun forgetOrphanedTokenIds(ids: Set<Long>) = store.edit { preferences ->
        val remaining = preferences[ORPHANED_TOKEN_IDS].orEmpty() - ids.map(Long::toString).toSet()
        if (remaining.isEmpty()) preferences.remove(ORPHANED_TOKEN_IDS) else preferences[ORPHANED_TOKEN_IDS] = remaining
    }

    private fun writeToken(preferences: MutablePreferences, token: SealedToken) {
        preferences[PROTECTION] = token.protection.name
        preferences[IV] = BASE64.encodeToString(token.iv)
        preferences[CIPHERTEXT] = BASE64.encodeToString(token.ciphertext)
    }

    private fun sealedToken(preferences: Preferences): SealedToken? {
        val protection = KeyProtection.entries.firstOrNull { it.name == preferences[PROTECTION] } ?: return null
        val iv = preferences[IV] ?: return null
        val ciphertext = preferences[CIPHERTEXT] ?: return null
        return SealedToken(protection, BASE64_DECODER.decode(iv), BASE64_DECODER.decode(ciphertext))
    }

    private fun decodeUser(json: String): UserProfile? = try {
        ApiJson.json.decodeFromString(UserProfile.serializer(), json)
    } catch (_: SerializationException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

    private companion object {
        val PROTECTION = stringPreferencesKey("tokenProtection")
        val IV = stringPreferencesKey("tokenIv")
        val CIPHERTEXT = stringPreferencesKey("tokenCiphertext")
        val TOKEN_ID = longPreferencesKey("tokenId")
        val TOKEN_NAME = stringPreferencesKey("tokenName")
        val USER = stringPreferencesKey("user")
        val ORPHANED_TOKEN_IDS = stringSetPreferencesKey("orphanedTokenIds")
        val BASE64: Base64.Encoder = Base64.getEncoder()
        val BASE64_DECODER: Base64.Decoder = Base64.getDecoder()
    }
}

/** A stored session: encrypted token, its id and name on the server, the last known user. */
class StoredSession(val token: SealedToken, val tokenId: Long, val tokenName: String, val user: UserProfile?)
