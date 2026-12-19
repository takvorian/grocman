@file:OptIn(ExperimentalCoroutinesApi::class)

package de.tiktak.grocman.core.storage

import kotlinx.coroutines.ExperimentalCoroutinesApi
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import de.tiktak.grocman.core.security.KeyProtection
import de.tiktak.grocman.core.security.Permission
import de.tiktak.grocman.core.security.SealedToken
import de.tiktak.grocman.core.session.UserProfile
import de.tiktak.grocman.testing.InMemoryDataStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A01.1 / Q-SEC-11: the session on the device: sealed token, its id and name, the user; never the password. */
class SessionStoreTest {

    private val user = UserProfile(7, "alex", "Alex", "de", 3, setOf(Permission.STOCK_READ), mustChangePassword = false)
    private val token = SealedToken(KeyProtection.DEVICE, byteArrayOf(1, 2, 3), byteArrayOf(9, 8, 7, 6))

    @Test
    fun `A01_1 a saved session is loaded again`() = runTest(UnconfinedTestDispatcher()) {
        val store = SessionStore(InMemoryDataStore())
        assertNull(store.load())

        store.save(StoredSession(token, 42, "Example Phone 1", user))
        val loaded = store.load()!!

        assertEquals(KeyProtection.DEVICE, loaded.token.protection)
        assertArrayEquals(token.iv, loaded.token.iv)
        assertArrayEquals(token.ciphertext, loaded.token.ciphertext)
        assertEquals(42L, loaded.tokenId)
        assertEquals("Example Phone 1", loaded.tokenName)
        assertEquals(user, loaded.user)
    }

    @Test
    fun `Q-SEC-11 a new sealing and a new user replace the old ones`() = runTest(UnconfinedTestDispatcher()) {
        val store = SessionStore(InMemoryDataStore())
        store.save(StoredSession(token, 42, "Phone", null))

        store.saveToken(SealedToken(KeyProtection.USER_AUTHENTICATION, byteArrayOf(4), byteArrayOf(5)))
        store.saveUser(user.copy(displayName = "Alex Example"))

        val loaded = store.load()!!
        assertEquals(KeyProtection.USER_AUTHENTICATION, loaded.token.protection)
        assertEquals("Alex Example", loaded.user!!.displayName)
    }

    @Test
    fun `A00_11 clearing keeps the ids of lost tokens for a later revocation`() = runTest(UnconfinedTestDispatcher()) {
        val store = SessionStore(InMemoryDataStore())
        store.save(StoredSession(token, 42, "Phone", user))

        store.clear(orphanedTokenId = 42)
        store.save(StoredSession(token, 43, "Phone", user))
        store.clear(orphanedTokenId = 43)
        store.clear()

        assertNull(store.load())
        assertEquals(setOf(42L, 43L), store.orphanedTokenIds())
        store.forgetOrphanedTokenIds(setOf(42))
        assertEquals(setOf(43L), store.orphanedTokenIds())
        store.forgetOrphanedTokenIds(setOf(43))
        assertTrue(store.orphanedTokenIds().isEmpty())
    }

    @Test
    fun `an unreadable stored user or a partial token is no session`() = runTest(UnconfinedTestDispatcher()) {
        val data = InMemoryDataStore()
        val store = SessionStore(data)
        store.save(StoredSession(token, 42, "Phone", user))
        data.edit { it[stringPreferencesKey("user")] = "{not json" }
        assertNull(store.load()!!.user)

        data.edit { it[stringPreferencesKey("user")] = """{"id":"x"}""" }
        assertNull(store.load()!!.user)

        data.edit { it.remove(stringPreferencesKey("tokenCiphertext")) }
        assertNull(store.load())
        assertTrue(data.data.first().asMap().keys.none { it.name.contains("password", ignoreCase = true) })
    }
}
