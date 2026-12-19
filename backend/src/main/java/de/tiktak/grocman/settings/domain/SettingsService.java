package de.tiktak.grocman.settings.domain;

import de.tiktak.grocman.settings.persistence.SettingRepository;
import java.time.DayOfWeek;
import java.time.ZoneId;
import java.util.Currency;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Typed read access to the settings for all modules (FM-SET, Q-NF-5): {@code timeZone()}, {@code currency()},
 * {@code weekStart()}, {@code value(definition)} and friends. Reads come from an in-memory snapshot of the table
 * {@code setting}, not from the database: reading a setting costs no query.
 *
 * <p>The snapshot is loaded at start (or at the first read, should a bean read a setting earlier) and replaced after
 * every committed change made through this module ({@link SettingsAdministration}); a rolled-back change leaves it as
 * it is. If the reload after a commit fails, the change stays committed and the failure is logged; the snapshot is
 * marked stale and every read retries the reload until it succeeds (meanwhile reads see the previous values).
 *
 * <p>The snapshot is per JVM: GrocMan runs as a single instance, a second instance would not see the changes of the
 * first until its restart.
 *
 * <p>Stored values that no longer fit their definition, rows of keys no module defines (any more) and secrets that do
 * not decrypt (key changed, value altered) count as not set; each is logged once at WARN, without its value.
 */
@Service
public class SettingsService {

    private static final Logger LOG = LoggerFactory.getLogger(SettingsService.class);
    /** Rows of the remembered view state are not settings. */
    static final String VIEW_PREFIX = SettingDefinition.VIEW_GROUP + ".";

    private final SettingRepository repository;
    private final SettingRegistry registry;
    private final SecretCipher cipher;
    /** Problems already logged, so that each (key, user, stored value) is reported once per run. */
    private final Set<String> reportedProblems = ConcurrentHashMap.newKeySet();
    private volatile SettingsSnapshot snapshot = SettingsSnapshot.EMPTY;
    /** Whether the snapshot misses committed changes: not loaded yet, or the last reload failed. */
    private volatile boolean stale = true;
    /** Whether a snapshot was ever loaded: before that a failing load cannot fall back to previous values. */
    private volatile boolean loaded;

    public SettingsService(SettingRepository repository, SettingRegistry registry, SecretCipher cipher) {
        this.repository = repository;
        this.registry = registry;
        this.cipher = cipher;
    }

    /** Q-NF-5: the household's time zone, default {@code Europe/Berlin}. */
    public ZoneId timeZone() {
        return value(GeneralSettings.TIME_ZONE);
    }

    /** Q-NF-5: the currency of prices, default {@code EUR}. */
    public Currency currency() {
        return value(GeneralSettings.CURRENCY);
    }

    /** First day of the week, default Saturday (O11, FM-MP-1). */
    public DayOfWeek weekStart() {
        return value(GeneralSettings.WEEK_START);
    }

    /** The user's colour scheme, or the installation's default when the user has not chosen one (Q-UX-6). */
    public ColorScheme colorScheme(long userId) {
        return userValue(GeneralSettings.USER_COLOR_SCHEME, userId)
                .orElseGet(() -> value(GeneralSettings.COLOR_SCHEME));
    }

    /** The value of a global, non-secret setting: the stored one or the default. */
    public <T> T value(SettingDefinition<T> definition) {
        requireScope(definition, SettingScope.GLOBAL);
        if (definition.isSecret()) {
            throw new IllegalArgumentException("Read secrets with secret(): " + definition.key());
        }
        T defaultValue = definition.defaultValue();
        return current().globalValue(definition.key()).map(definition.codec()::parse).orElse(defaultValue);
    }

    /** The value of a per-user setting: the user's own, else the default; empty when neither exists. */
    public <T> Optional<T> userValue(SettingDefinition<T> definition, long userId) {
        requireScope(definition, SettingScope.USER);
        return current().userValue(userId, definition.key()).map(definition.codec()::parse)
                .or(() -> Optional.ofNullable(definition.defaultValue()));
    }

    /** The plaintext of a secret setting (Q-SEC-9); empty when none is stored or it cannot be decrypted. */
    public Optional<String> secret(SettingDefinition<String> definition) {
        if (!definition.isSecret()) {
            throw new IllegalArgumentException("Not a secret: " + definition.key());
        }
        return current().globalValue(definition.key()).flatMap(stored -> cipher.decrypt(stored, definition.key()));
    }

    /** Loads the snapshot; called at start, after Liquibase. */
    public void loadAtStart() {
        reload();
    }

    /**
     * Replaces the snapshot after the current transaction commits (at once without transaction). Data access after
     * the commit still runs on the connection of the finished transaction, in auto-commit; the projection query does
     * not touch its persistence context. Reloads are serialised, so the last one sees every committed change.
     */
    void reloadAfterCommit() {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            reload();
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                reloadOrMarkStale();
            }
        });
    }

    /** After a commit: the change is committed whatever happens here, so a failure must not reach the caller. */
    private void reloadOrMarkStale() {
        stale = true;
        try {
            reload();
        } catch (RuntimeException failure) {
            LOG.error("Reloading the settings after a change failed; retrying at the next read", failure);
        }
    }

    /** The snapshot, reloaded first when it is stale; a failing retry keeps the previous one once one was loaded. */
    private SettingsSnapshot current() {
        if (stale) {
            try {
                reload();
            } catch (RuntimeException failure) {
                if (!loaded) {
                    throw failure;
                }
                LOG.warn("Reloading the settings failed again; using the previous values", failure);
            }
        }
        return snapshot;
    }

    synchronized void reload() {
        Map<String, String> global = new HashMap<>();
        Map<Long, Map<String, String>> users = new HashMap<>();
        for (StoredSetting stored : repository.findAllStored(VIEW_PREFIX + "%")) {
            usableValue(stored).ifPresent(value -> {
                if (stored.userId() == null) {
                    global.put(stored.key(), value);
                } else {
                    users.computeIfAbsent(stored.userId(), id -> new HashMap<>()).put(stored.key(), value);
                }
            });
        }
        snapshot = new SettingsSnapshot(global, users);
        loaded = true;
        stale = false;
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

    private static void requireScope(SettingDefinition<?> definition, SettingScope scope) {
        if (definition.scope() != scope) {
            throw new IllegalArgumentException(definition.key() + " is not a " + scope + " setting");
        }
    }

    /** Definitions of a scope (for the administration). */
    List<SettingDefinition<?>> definitions(SettingScope scope) {
        return registry.ofScope(scope);
    }
}
