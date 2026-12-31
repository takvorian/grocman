package de.tiktak.grocman.setting.domain;

import de.tiktak.grocman.common.domain.CommittedSnapshot;
import de.tiktak.grocman.setting.persistence.SettingRepository;
import java.time.DayOfWeek;
import java.time.ZoneId;
import java.util.Currency;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;

/**
 * Typed read access to the settings for all modules (FM-SET, Q-NF-5): {@code timeZone()}, {@code currency()},
 * {@code weekStart()}, {@code value(definition)} and friends. Reads come from an in-memory snapshot of the table
 * {@code setting}, not from the database: reading a setting costs no query.
 *
 * <p>The snapshot is a {@link CommittedSnapshot}: loaded at start (or at the first read, should a bean read a setting
 * earlier) and replaced after every committed change made through this module ({@link SettingsAdministration}); a
 * rolled-back change leaves it as it is. Should the reload after a commit fail, the change stays committed and the
 * following reads see to the reload. A transaction that reads settings while the snapshot is outdated keeps what it
 * sees itself until it ends, and never decides for others.
 *
 * <p>Stored values that cannot be used count as not set ({@link StoredSettingsReader}).
 */
@Service
public class SettingsService {

    /** Rows of the remembered view state are not settings. */
    static final String VIEW_PREFIX = SettingDefinition.VIEW_GROUP + ".";

    private final SettingRegistry registry;
    private final SecretCipher cipher;
    private final StoredSettingsReader stored;
    private final CommittedSnapshot<SettingsSnapshot> snapshot;

    public SettingsService(SettingRepository repository, SettingRegistry registry, SecretCipher cipher) {
        this.registry = registry;
        this.cipher = cipher;
        this.stored = new StoredSettingsReader(repository, registry, cipher);
        // loaded after a commit too: most settings are read inside transactions
        this.snapshot = new CommittedSnapshot<>("settings", CommittedSnapshot.Refresh.AFTER_COMMIT, stored::read);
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
        return snapshot.get().globalValue(definition.key()).map(definition.codec()::parse).orElse(defaultValue);
    }

    /** The value of a per-user setting: the user's own, else the default; empty when neither exists. */
    public <T> Optional<T> userValue(SettingDefinition<T> definition, long userId) {
        requireScope(definition, SettingScope.USER);
        return snapshot.get().userValue(userId, definition.key()).map(definition.codec()::parse)
                .or(() -> Optional.ofNullable(definition.defaultValue()));
    }

    /** The plaintext of a secret setting (Q-SEC-9); empty when none is stored or it cannot be decrypted. */
    public Optional<String> secret(SettingDefinition<String> definition) {
        if (!definition.isSecret()) {
            throw new IllegalArgumentException("Not a secret: " + definition.key());
        }
        return snapshot.get().globalValue(definition.key()).flatMap(value -> cipher.decrypt(value, definition.key()));
    }

    /** Loads the snapshot; called at start, after Liquibase, and outside any transaction. */
    public void loadAtStart() {
        snapshot.load();
    }

    /** The current transaction changes settings: they apply for everybody from its commit on. */
    void changed() {
        snapshot.changed();
    }

    /** Whether a stored value fits its definition; secrets must decrypt. */
    boolean isUsable(SettingDefinition<?> definition, String storedValue) {
        return stored.isUsable(definition, storedValue);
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
