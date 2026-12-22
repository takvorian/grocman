package de.tiktak.grocman.testing

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.preferencesOf
import de.tiktak.grocman.core.i18n.BuiltInTexts
import de.tiktak.grocman.core.storage.CachedTextEntity
import de.tiktak.grocman.core.storage.TextBundleEntity
import de.tiktak.grocman.core.storage.TextCacheDao
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * A preferences DataStore in memory. The file-based one cannot replace its file on a Windows JVM ("Unable to rename");
 * on Android and in the Robolectric tests of the app the real DataStore runs.
 *
 * A test can hold the next caller before it reads, before its change is made, or after the change is made but before
 * the caller goes on ([beforeRead], [beforeWrite], [afterWrite]), hold back what collectors get ([deliveryOpen]), and wait
 * until every collector has handled the current content ([awaitDelivered]).
 */
class InMemoryDataStore : DataStore<Preferences> {
    private val state = MutableStateFlow(emptyPreferences())
    private val mutex = Mutex()
    private val handled = ConcurrentHashMap<Any, Preferences>()

    val beforeRead = HoldPoint()
    val beforeWrite = HoldPoint()
    val afterWrite = HoldPoint()

    /** Closed: no collector gets anything new, as if its coroutine had not run yet. */
    val deliveryOpen = MutableStateFlow(true)

    override val data: Flow<Preferences> = flow {
        beforeRead.pass()
        val collector = Any()
        handled[collector] = NOTHING_YET
        try {
            state.collect { content ->
                deliveryOpen.first { it }
                emit(content)
                handled[collector] = content
            }
        } finally {
            handled.remove(collector)
        }
    }

    override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
        beforeWrite.pass()
        val updated = mutex.withLock { transform(state.value).also { state.value = it } }
        afterWrite.pass()
        return updated
    }

    fun releaseHolds() = listOf(beforeRead, beforeWrite, afterWrite).forEach(HoldPoint::releaseAll)

    /** Waits until every collector has handled the current content. */
    suspend fun awaitDelivered() = awaitCondition { handled.values.all { it == state.value } }

    private companion object {
        /** Differs from every content a test stores. */
        val NOTHING_YET: Preferences = preferencesOf(booleanPreferencesKey("nothing handled yet") to true)
    }
}

/** The text cache in memory (the Room DAO itself is tested in TextCacheDaoTest). */
class InMemoryTextCacheDao : TextCacheDao() {
    val bundles = mutableMapOf<String, TextBundleEntity>()
    private val texts = MutableStateFlow<List<CachedTextEntity>>(emptyList())

    private val replacements = MutableStateFlow(0)

    override suspend fun replace(bundle: TextBundleEntity, texts: Map<String, String>) {
        super.replace(bundle, texts)
        replacements.update { it + 1 }
    }

    /** Waits until texts have been stored completely: the load a sign-in starts is over and overwrites nothing later. */
    suspend fun awaitStored() = eventually { replacements.first { it > 0 } }

    override suspend fun bundle(language: String): TextBundleEntity? = bundles[language]

    override fun texts(language: String): Flow<List<CachedTextEntity>> = texts.map { all -> all.filter { it.language == language } }

    override suspend fun deleteTexts(language: String) {
        texts.value = texts.value.filterNot { it.language == language }
    }

    override suspend fun deleteAllTexts() {
        texts.value = emptyList()
    }

    override suspend fun deleteAllBundles() = bundles.clear()

    override suspend fun deleteSignedInTexts() {
        texts.value = texts.value.filter { it.textKey.startsWith("android.login.") || it.textKey.startsWith("common.app.") }
    }

    override suspend fun markBundlesAnonymous() {
        bundles.replaceAll { _, bundle -> bundle.copy(signedIn = false, entityTag = null) }
    }

    override suspend fun insertBundle(bundle: TextBundleEntity) {
        bundles[bundle.language] = bundle
    }

    override suspend fun insertTexts(texts: List<CachedTextEntity>) {
        this.texts.value = this.texts.value + texts
    }

    fun textsOf(language: String): Map<String, String> =
        texts.value.filter { it.language == language }.associate { it.textKey to it.text }
}

/** Built-in texts from maps: language → key → text. */
class MapBuiltInTexts(private val texts: Map<String, Map<String, String>>) : BuiltInTexts {
    override val languages: List<String> = texts.keys.sortedBy { it != "en" }

    override fun text(language: String, key: String): String? = texts[language]?.get(key)
}
