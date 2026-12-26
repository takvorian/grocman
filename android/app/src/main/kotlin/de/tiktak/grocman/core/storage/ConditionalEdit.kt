package de.tiktak.grocman.core.storage

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit

/**
 * Makes [change] only if [condition] holds at the moment the change is made, that is inside the store's transaction
 * after all changes queued before it; returns whether it was made. Checking before the call would not be enough: the
 * caller may wait for its turn.
 */
internal suspend fun DataStore<Preferences>.editIf(condition: () -> Boolean, change: (MutablePreferences) -> Unit): Boolean {
    var made = false
    edit { preferences ->
        made = condition()
        if (made) {
            change(preferences)
        }
    }
    return made
}
