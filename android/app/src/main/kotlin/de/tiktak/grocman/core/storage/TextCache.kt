package de.tiktak.grocman.core.storage

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

/**
 * The texts of one language as last loaded from the server (Q-I18N-3/4).
 *
 * @param server the server they came from (H7): texts of another server are never shown
 * @param entityTag the server's ETag, for the next conditional request
 * @param signedIn whether they were loaded signed in (all texts) or anonymously (only `android.login.*`, `common.app.*`)
 */
@Entity(tableName = "text_bundle")
data class TextBundleEntity(@PrimaryKey val language: String, val server: String, val entityTag: String?, val signedIn: Boolean)

/** One cached server text. */
@Entity(tableName = "cached_text", primaryKeys = ["language", "textKey"])
data class CachedTextEntity(val language: String, val textKey: String, val text: String)

@Dao
abstract class TextCacheDao {

    @Query("SELECT * FROM text_bundle WHERE language = :language")
    abstract suspend fun bundle(language: String): TextBundleEntity?

    @Query("SELECT * FROM cached_text WHERE language = :language")
    abstract fun texts(language: String): Flow<List<CachedTextEntity>>

    /** Replaces the cached texts of a language in one transaction. */
    @Transaction
    open suspend fun replace(bundle: TextBundleEntity, texts: Map<String, String>) {
        deleteTexts(bundle.language)
        insertBundle(bundle)
        insertTexts(texts.map { (key, text) -> CachedTextEntity(bundle.language, key, text) })
    }

    /** H7: another server's texts are dropped before texts of a new server are cached. */
    @Transaction
    open suspend fun clear() {
        deleteAllTexts()
        deleteAllBundles()
    }

    /**
     * H7: at sign-out the texts loaded signed in are dropped; the anonymous subset (`android.login.*`, `common.app.*`)
     * stays, and the next request loads it unconditionally.
     */
    @Transaction
    open suspend fun keepAnonymousTexts() {
        deleteSignedInTexts()
        markBundlesAnonymous()
    }

    @Query("DELETE FROM cached_text WHERE language = :language")
    protected abstract suspend fun deleteTexts(language: String)

    @Query("DELETE FROM cached_text")
    protected abstract suspend fun deleteAllTexts()

    @Query("DELETE FROM text_bundle")
    protected abstract suspend fun deleteAllBundles()

    @Query("DELETE FROM cached_text WHERE textKey NOT LIKE 'android.login.%' AND textKey NOT LIKE 'common.app.%'")
    protected abstract suspend fun deleteSignedInTexts()

    @Query("UPDATE text_bundle SET signedIn = 0, entityTag = NULL")
    protected abstract suspend fun markBundlesAnonymous()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    protected abstract suspend fun insertBundle(bundle: TextBundleEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    protected abstract suspend fun insertTexts(texts: List<CachedTextEntity>)
}
