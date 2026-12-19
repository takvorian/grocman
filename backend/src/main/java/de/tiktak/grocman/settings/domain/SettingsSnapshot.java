package de.tiktak.grocman.settings.domain;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Immutable copy of the valid stored setting values (canonical strings; secrets in their encrypted form), global and
 * per user. Settings without a value are absent.
 */
record SettingsSnapshot(Map<String, String> global, Map<Long, Map<String, String>> users) {

    static final SettingsSnapshot EMPTY = new SettingsSnapshot(Map.of(), Map.of());

    SettingsSnapshot {
        global = Map.copyOf(global);
        Map<Long, Map<String, String>> copy = new HashMap<>();
        users.forEach((userId, values) -> copy.put(userId, Map.copyOf(values)));
        users = Map.copyOf(copy);
    }

    Optional<String> globalValue(String key) {
        return Optional.ofNullable(global.get(key));
    }

    Optional<String> userValue(long userId, String key) {
        return Optional.ofNullable(users.getOrDefault(userId, Map.of()).get(key));
    }

    @Override
    public String toString() {
        return "SettingsSnapshot[" + global.size() + " global, " + users.size() + " users]";
    }
}
