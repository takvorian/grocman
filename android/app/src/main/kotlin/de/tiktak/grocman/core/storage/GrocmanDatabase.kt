package de.tiktak.grocman.core.storage

import androidx.room.Database
import androidx.room.RoomDatabase

/**
 * The app's local database (Room). Holds caches now and, with later milestones, the outbox (A00.7). Schema changes
 * need a new version and a migration; the exported schemas in `app/schemas` are committed.
 */
@Database(entities = [TextBundleEntity::class, CachedTextEntity::class], version = 1, exportSchema = true)
abstract class GrocmanDatabase : RoomDatabase() {
    abstract fun textCache(): TextCacheDao

    companion object {
        const val NAME = "grocman.db"
    }
}
