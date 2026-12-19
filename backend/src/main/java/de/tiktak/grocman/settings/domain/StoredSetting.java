package de.tiktak.grocman.settings.domain;

import org.jspecify.annotations.Nullable;

/**
 * A row of {@code setting} as read for the in-memory snapshot (a projection, not an entity: reading it after a commit
 * does not touch the persistence context). {@code toString} omits the value, which may be an encrypted secret.
 */
public record StoredSetting(String key, String value, SettingScope scope, @Nullable Long userId) {

    @Override
    public String toString() {
        return "StoredSetting[" + key + ", " + scope + ", user " + userId + "]";
    }
}
