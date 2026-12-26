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
 * user. The token itself is never stored in plain text, the password never at all. Tokens that could not be revoked
 * (A00.11: key invalidated; sign-out without connection) are kept, bound to server and user, until that user signs in
 * on that server again (H6).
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

    /** Stores a new session; unconditionally, because a session begins only once it is stored: nothing can end it earlier. */
    suspend fun save(session: StoredSession) = store.edit { preferences ->
        writeToken(preferences, session.token)
        preferences[TOKEN_ID] = session.tokenId
        preferences[TOKEN_NAME] = session.tokenName
        session.user?.let { preferences[USER] = ApiJson.json.encodeToString(UserProfile.serializer(), it) }
    }

    /**
     * Replaces the sealing of the stored token. Like every change of a session in force it is made only if [onlyIf]
     * holds when its turn comes, inside the store's transaction: a change that waited while its session ended is
     * dropped, so it can neither follow [clear] nor reach the next session. Returns whether it was made.
     */
    suspend fun saveToken(token: SealedToken, onlyIf: () -> Boolean): Boolean = store.editIf(onlyIf) { writeToken(it, token) }

    /** Replaces the last known user; [onlyIf] as in [saveToken]. */
    suspend fun saveUser(user: UserProfile, onlyIf: () -> Boolean): Boolean =
        store.editIf(onlyIf) { it[USER] = ApiJson.json.encodeToString(UserProfile.serializer(), user) }

    /**
     * Forgets the session; [orphan] is remembered for a later revocation when the token could not be revoked. At most
     * [MAX_ORPHANED_TOKENS] are kept, the newest (N6): an older one is forgotten by the device and stays valid on the
     * server until it is revoked in the web or expires there.
     */
    suspend fun clear(orphan: OrphanedToken? = null) = store.edit { preferences ->
        val orphans = withOrphan(preferences, orphan)
        preferences.clear()
        if (orphans.isNotEmpty()) {
            preferences[ORPHANED_TOKENS] = orphans
        }
    }

    /**
     * H2 / H6: a token that lives only in memory (it could not be stored) is remembered for revocation at once; the
     * entry is dropped after a successful sign-out, otherwise the next sign-in of that user on that server revokes it.
     */
    suspend fun rememberOrphanedToken(orphan: OrphanedToken) = store.edit { preferences ->
        preferences[ORPHANED_TOKENS] = withOrphan(preferences, orphan)
    }

    private fun withOrphan(preferences: MutablePreferences, orphan: OrphanedToken?): Set<String> =
        (preferences[ORPHANED_TOKENS].orEmpty().toList() + listOfNotNull(orphan?.encoded()))
            .distinct()
            .takeLast(MAX_ORPHANED_TOKENS)
            .toSet()

    suspend fun orphanedTokens(): Set<OrphanedToken> =
        store.data.first()[ORPHANED_TOKENS].orEmpty().mapNotNull(OrphanedToken::decode).toSet()

    suspend fun forgetOrphanedTokens(done: Set<OrphanedToken>) = store.edit { preferences ->
        val remaining = preferences[ORPHANED_TOKENS].orEmpty() - done.map(OrphanedToken::encoded).toSet()
        if (remaining.isEmpty()) preferences.remove(ORPHANED_TOKENS) else preferences[ORPHANED_TOKENS] = remaining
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
        val ORPHANED_TOKENS = stringSetPreferencesKey("orphanedTokens")
        val BASE64: Base64.Encoder = Base64.getEncoder()
        val BASE64_DECODER: Base64.Decoder = Base64.getDecoder()
    }
}

/** A stored session: encrypted token, its id and name on the server, the last known user. */
class StoredSession(val token: SealedToken, val tokenId: Long, val tokenName: String, val user: UserProfile?)

/** N6: tokens of other users or servers remembered for revocation; the newest stay. */
const val MAX_ORPHANED_TOKENS = 20

/**
 * A token that still exists on the server but no longer on the device (H6): revoked only when user [userId] signs in
 * on [server] again, because only that session may delete it (a 404 for another user or server proves nothing).
 */
data class OrphanedToken(val server: String, val userId: Long, val tokenId: Long) {
    fun encoded(): String = "$tokenId$SEPARATOR$userId$SEPARATOR$server"

    companion object {
        private const val SEPARATOR = ' '
        private const val PARTS = 3

        fun decode(encoded: String): OrphanedToken? {
            val parts = encoded.split(SEPARATOR, limit = PARTS)
            val tokenId = parts.getOrNull(0)?.toLongOrNull() ?: return null
            val userId = parts.getOrNull(1)?.toLongOrNull() ?: return null
            val server = parts.getOrNull(2)?.takeIf { it.isNotEmpty() } ?: return null
            return OrphanedToken(server, userId, tokenId)
        }
    }
}
