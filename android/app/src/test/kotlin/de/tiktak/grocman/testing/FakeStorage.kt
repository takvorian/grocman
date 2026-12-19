package de.tiktak.grocman.testing

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import de.tiktak.grocman.core.i18n.BuiltInTexts
import de.tiktak.grocman.core.storage.CachedTextEntity
import de.tiktak.grocman.core.storage.TextBundleEntity
import de.tiktak.grocman.core.storage.TextCacheDao
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * A preferences DataStore in memory. The file-based one cannot replace its file on a Windows JVM ("Unable to rename");
 * on Android and in the Robolectric tests of the app the real DataStore runs.
 */
class InMemoryDataStore : DataStore<Preferences> {
    private val state = MutableStateFlow(emptyPreferences())
    private val mutex = Mutex()

    override val data: Flow<Preferences> = state

    override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
        mutex.withLock { transform(state.value).also { state.value = it } }
}

/** The text cache in memory (the Room DAO itself is tested in TextCacheDaoTest). */
class InMemoryTextCacheDao : TextCacheDao() {
    val bundles = mutableMapOf<String, TextBundleEntity>()
    private val texts = MutableStateFlow<List<CachedTextEntity>>(emptyList())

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
