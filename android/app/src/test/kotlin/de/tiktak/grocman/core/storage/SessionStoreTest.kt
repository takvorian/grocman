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
import de.tiktak.grocman.testing.eventually
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

        store.save(StoredSession(token, 42, "Example Phone 1", user)) { true }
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
        store.save(StoredSession(token, 42, "Phone", null)) { true }

        store.saveToken(SealedToken(KeyProtection.USER_AUTHENTICATION, byteArrayOf(4), byteArrayOf(5))) { true }
        store.saveUser(user.copy(displayName = "Alex Example")) { true }

        val loaded = store.load()!!
        assertEquals(KeyProtection.USER_AUTHENTICATION, loaded.token.protection)
        assertEquals("Alex Example", loaded.user!!.displayName)
    }

    @Test
    fun `A01_2 A01_6 a change of a session that ended while it waited for its turn is dropped`() = runTest(UnconfinedTestDispatcher()) {
        val data = InMemoryDataStore()
        val store = SessionStore(data)
        store.save(StoredSession(token, 42, "Phone", user)) { true }
        var inForce = true
        val waiting = data.beforeWrite.holdNext()
        var saved: Boolean? = null
        val saving = launch { saved = store.saveUser(user.copy(displayName = "Late")) { inForce } }
        waiting.awaitArrival()
        inForce = false
        store.clear()

        waiting.release()
        eventually { saving.join() }

        assertEquals(false, saved)
        assertFalse(store.saveToken(token) { inForce })
        assertFalse(store.save(StoredSession(token, 42, "Phone", user)) { inForce })
        assertTrue(data.data.first().asMap().isEmpty())
    }

    @Test
    fun `A00_11 H6 clearing keeps lost tokens bound to server and user for a later revocation`() = runTest(UnconfinedTestDispatcher()) {
        val store = SessionStore(InMemoryDataStore())
        val first = OrphanedToken("https://grocman.example.org", 7, 42)
        val second = OrphanedToken("http://192.0.2.10:8080/grocman", 8, 43)
        store.save(StoredSession(token, 42, "Phone", user)) { true }

        store.clear(first)
        store.save(StoredSession(token, 43, "Phone", user)) { true }
        store.clear(second)
        store.clear()

        assertNull(store.load())
        assertEquals(setOf(first, second), store.orphanedTokens())
        store.forgetOrphanedTokens(setOf(first))
        assertEquals(setOf(second), store.orphanedTokens())
        store.forgetOrphanedTokens(setOf(second))
        assertTrue(store.orphanedTokens().isEmpty())
    }

    @Test
    fun `N6 only the newest lost tokens are remembered`() = runTest(UnconfinedTestDispatcher()) {
        val store = SessionStore(InMemoryDataStore())
        val orphans = (1L..MAX_ORPHANED_TOKENS + 5L).map { OrphanedToken("https://grocman.example.org", 7, it) }

        orphans.forEach { store.clear(it) }

        assertEquals(orphans.takeLast(MAX_ORPHANED_TOKENS).toSet(), store.orphanedTokens())
    }

    @Test
    fun `H6 an orphan entry that cannot be read is ignored`() {
        assertNull(OrphanedToken.decode("42"))
        assertNull(OrphanedToken.decode("x 7 https://grocman.example.org"))
        assertNull(OrphanedToken.decode("42 x https://grocman.example.org"))
        assertNull(OrphanedToken.decode("42 7 "))
        assertEquals(OrphanedToken("https://grocman.example.org", 7, 42), OrphanedToken.decode("42 7 https://grocman.example.org"))
    }

    @Test
    fun `an unreadable stored user or a partial token is no session`() = runTest(UnconfinedTestDispatcher()) {
        val data = InMemoryDataStore()
        val store = SessionStore(data)
        store.save(StoredSession(token, 42, "Phone", user)) { true }
        data.edit { it[stringPreferencesKey("user")] = "{not json" }
        assertNull(store.load()!!.user)

        data.edit { it[stringPreferencesKey("user")] = """{"id":"x"}""" }
        assertNull(store.load()!!.user)

        data.edit { it.remove(stringPreferencesKey("tokenCiphertext")) }
        assertNull(store.load())
        assertTrue(data.data.first().asMap().keys.none { it.name.contains("password", ignoreCase = true) })
    }
}
