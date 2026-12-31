package de.tiktak.grocman.setting.domain;

import de.tiktak.grocman.common.domain.CommittedSnapshot;
import de.tiktak.grocman.setting.persistence.SettingRepository;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Reads the stored settings that can be used (FM-SET). Stored values that no longer fit their definition, rows of keys
 * no module defines (any more) and secrets that do not decrypt (key changed, value altered) count as not set; each is
 * logged once at WARN, without its value.
 */
final class StoredSettingsReader {

    private static final Logger LOG = LoggerFactory.getLogger(StoredSettingsReader.class);

    private final SettingRepository repository;
    private final SettingRegistry registry;
    private final SecretCipher cipher;
    /** Problems already logged, so that each (key, user, stored value) is reported once per run. */
    private final Set<String> reportedProblems = ConcurrentHashMap.newKeySet();

    StoredSettingsReader(SettingRepository repository, SettingRegistry registry, SecretCipher cipher) {
        this.repository = repository;
        this.registry = registry;
        this.cipher = cipher;
    }

    /** One statement that reads a projection, as {@link CommittedSnapshot.Refresh#AFTER_COMMIT} demands. */
    SettingsSnapshot read() {
        Map<String, String> global = new HashMap<>();
        Map<Long, Map<String, String>> users = new HashMap<>();
        for (StoredSetting stored : repository.findAllStored(SettingsService.VIEW_PREFIX + "%")) {
            usableValue(stored).ifPresent(value -> {
                if (stored.userId() == null) {
                    global.put(stored.key(), value);
                } else {
                    users.computeIfAbsent(stored.userId(), id -> new HashMap<>()).put(stored.key(), value);
                }
            });
        }
        return new SettingsSnapshot(global, users);
    }

    /** The stored value if a definition of this scope exists and the value still fits it (decrypts, for secrets). */
    private Optional<String> usableValue(StoredSetting stored) {
        Optional<SettingDefinition<?>> definition = registry.find(stored.key())
                .filter(candidate -> candidate.scope() == stored.scope());
        if (definition.isEmpty()) {
            reportOnce("unknown " + stored.key(), "Ignoring stored setting {} ({}): no module defines it",
                    stored.key(), stored.scope());
            return Optional.empty();
        }
        if (!isUsable(definition.get(), stored.value())) {
            // Once per stored value (by its hash, never logged): a new unusable value is reported again.
            reportOnce("invalid " + stored.key() + " " + stored.userId() + " " + stored.value().hashCode(),
                    definition.get().isSecret()
                    ? "Secret setting {} (user {}) cannot be decrypted, GROCMAN_SECRET_KEY was changed or the value "
                            + "altered; it counts as not set"
                    : "Stored value of setting {} (user {}) no longer fits its definition; the default applies",
                    stored.key(), stored.userId());
            return Optional.empty();
        }
        return Optional.of(stored.value());
    }

    /** Whether a stored value fits its definition; secrets must decrypt. */
    boolean isUsable(SettingDefinition<?> definition, String storedValue) {
        if (definition.isSecret()) {
            return cipher.decrypt(storedValue, definition.key()).isPresent();
        }
        try {
            definition.codec().parse(storedValue);
            return true;
        } catch (RuntimeException invalid) {
            return false;
        }
    }

    private void reportOnce(String problem, String message, Object... args) {
        if (reportedProblems.add(problem)) {
            LOG.warn(message, args);
        }
    }
}
