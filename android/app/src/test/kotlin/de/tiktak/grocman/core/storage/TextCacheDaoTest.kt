package de.tiktak.grocman.core.storage

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

/** Q-I18N-4: the text cache in the app's Room database. */
@RunWith(AndroidJUnit4::class)
class TextCacheDaoTest {

    private val database = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), GrocmanDatabase::class.java)
        .allowMainThreadQueries()
        .build()
    private val dao = database.textCache()

    @After
    fun close() = database.close()

    @Test
    fun `Q-I18N-4 replacing the texts of a language removes the old ones and keeps other languages`() = runTest {
        assertNull(dao.bundle("de"))
        dao.replace(TextBundleEntity("de", SERVER, "\"1\"", false), mapOf("android.a.b" to "eins", "android.a.c" to "zwei"))
        dao.replace(TextBundleEntity("en", SERVER, "\"e\"", true), mapOf("android.a.b" to "one"))

        dao.replace(TextBundleEntity("de", SERVER, "\"2\"", true), mapOf("android.a.b" to "neu"))

        assertEquals(TextBundleEntity("de", SERVER, "\"2\"", true), dao.bundle("de"))
        assertEquals(listOf(CachedTextEntity("de", "android.a.b", "neu")), dao.texts("de").first())
        assertEquals(listOf(CachedTextEntity("en", "android.a.b", "one")), dao.texts("en").first())
    }

    @Test
    fun `H7 clearing drops every server text, keeping the anonymous ones drops the signed-in texts`() = runTest {
        dao.replace(TextBundleEntity("en", SERVER, "\"e\"", true), mapOf("android.nav.start" to "Home", "android.login.intro" to "Hi", "common.app.x" to "X"))

        dao.keepAnonymousTexts()

        assertEquals(setOf("android.login.intro", "common.app.x"), dao.texts("en").first().map { it.textKey }.toSet())
        assertEquals(TextBundleEntity("en", SERVER, null, false), dao.bundle("en"))
        dao.clear()
        assertNull(dao.bundle("en"))
        assertEquals(emptyList<CachedTextEntity>(), dao.texts("en").first())
    }

    private companion object {
        const val SERVER = "https://grocman.example.org"
    }
}
