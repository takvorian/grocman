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
        dao.replace(TextBundleEntity("de", "\"1\"", false), mapOf("android.a.b" to "eins", "android.a.c" to "zwei"))
        dao.replace(TextBundleEntity("en", "\"e\"", true), mapOf("android.a.b" to "one"))

        dao.replace(TextBundleEntity("de", "\"2\"", true), mapOf("android.a.b" to "neu"))

        assertEquals(TextBundleEntity("de", "\"2\"", true), dao.bundle("de"))
        assertEquals(listOf(CachedTextEntity("de", "android.a.b", "neu")), dao.texts("de").first())
        assertEquals(listOf(CachedTextEntity("en", "android.a.b", "one")), dao.texts("en").first())
    }
}
