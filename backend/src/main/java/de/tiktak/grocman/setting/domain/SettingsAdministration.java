package de.tiktak.grocman.setting.domain;

import de.tiktak.grocman.common.error.ConflictException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.security.domain.AuthenticatedUser;
import de.tiktak.grocman.security.domain.CurrentUser;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.setting.persistence.SettingRepository;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reading and changing settings through the API (W23.1, W23.4, W23.5, API-BASE {@code /settings}).
 *
 * <ul>
 *   <li>Global settings: every signed-in user sees those readable by all, a user with {@code SETTINGS_ADMIN} or with
 *       the permission of a setting sees that setting too. Changing needs the setting's permission.</li>
 *   <li>Per-user settings: every user reads and changes only their own.</li>
 *   <li>A change of several settings runs in one transaction, all or nothing (Q-NF-3); invalid entries are field
 *       errors {@code settings[i].key} / {@code settings[i].value}.</li>
 *   <li>Optimistic locking per entry (API-C-6, Q-NF-2): each setting is its own row, which may not exist yet, so the
 *       client sends back the {@code version} it read, {@code null} when the setting has no row yet (it was never
 *       changed). Two clients changing different settings do not disturb each other; changing the same one, the
 *       second gets 409.</li>
 *   <li>A reset ({@code null}) keeps the row without value, so the version keeps counting: versions are never reused,
 *       and a client that read a version before a reset and a new change cannot overwrite the new value.</li>
 *   <li>Secrets (Q-SEC-9, W23.4) are never returned; an absent value leaves them unchanged, {@code null} deletes
 *       them. Every other setting is reset to its default by {@code null}.</li>
 * </ul>
 */
@Service
public class SettingsAdministration {

    private static final String ENTRY = "settings[%d].";
    private static final String KEY_FIELD = "key";
    private static final String VALUE_FIELD = "value";
    private static final String VERSION_FIELD = "version";

    private final SettingRepository repository;
    private final SettingRegistry registry;
    private final SettingsService settings;
    private final SecretCipher cipher;
    private final CurrentUser currentUser;

    public SettingsAdministration(SettingRepository repository, SettingRegistry registry, SettingsService settings,
            SecretCipher cipher, CurrentUser currentUser) {
        this.repository = repository;
        this.registry = registry;
        this.settings = settings;
        this.cipher = cipher;
        this.currentUser = currentUser;
    }

    /** The global settings the signed-in user may see, ordered by key. */
    @Transactional(readOnly = true)
    public List<SettingState> globalSettings() {
        AuthenticatedUser user = currentUser.require();
        List<SettingDefinition<?>> visible = registry.ofScope(SettingScope.GLOBAL).stream()
                .filter(definition -> canRead(user, definition)).toList();
        return states(visible, Setting.GLOBAL_OWNER, definition -> canChange(user, definition));
    }

    /**
     * Changes global settings, all or nothing.
     *
     * @throws ValidationException 400 for unknown or repeated keys and invalid values
     * @throws AccessDeniedException 403 when the user lacks the permission of one of the settings
     * @throws ConflictException 409 when a version does not match, with a field error {@code settings[i].version}
     *     per such entry; when another request changed one of them at the same moment, per entry this change writes
     */
    @Transactional
    public List<SettingState> changeGlobalSettings(List<SettingChange> changes) {
        AuthenticatedUser user = currentUser.require();
        List<SettingDefinition<?>> definitions = resolve(changes, SettingScope.GLOBAL);
        definitions.forEach(definition -> requireWritePermission(user, definition));
        apply(changes, definitions, Setting.GLOBAL_OWNER);
        return globalSettings();
    }

    /** The signed-in user's own settings, ordered by key. */
    @Transactional(readOnly = true)
    public List<SettingState> userSettings() {
        return states(registry.ofScope(SettingScope.USER), currentUser.require().id(), definition -> true);
    }

    /** Changes the signed-in user's own settings, all or nothing; errors as for global settings. */
    @Transactional
    public List<SettingState> changeUserSettings(List<SettingChange> changes) {
        long userId = currentUser.require().id();
        apply(changes, resolve(changes, SettingScope.USER), userId);
        return userSettings();
    }

    private static boolean canRead(AuthenticatedUser user, SettingDefinition<?> definition) {
        return definition.isReadableByAll() || user.permissions().contains(Permission.SETTINGS_ADMIN)
                || user.permissions().contains(definition.writePermission());
    }

    private static boolean canChange(AuthenticatedUser user, SettingDefinition<?> definition) {
        return user.permissions().contains(definition.writePermission());
    }

    private static void requireWritePermission(AuthenticatedUser user, SettingDefinition<?> definition) {
        if (!canChange(user, definition)) {
            throw new AccessDeniedException("Missing permission for setting " + definition.key());
        }
    }

    /** The definition of every entry; unknown and repeated keys are field errors. */
    private List<SettingDefinition<?>> resolve(List<SettingChange> changes, SettingScope scope) {
        List<FieldViolation> violations = new ArrayList<>();
        List<SettingDefinition<?>> definitions = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (int index = 0; index < changes.size(); index++) {
            String key = changes.get(index).key();
            Optional<SettingDefinition<?>> definition = registry.find(key)
                    .filter(candidate -> candidate.scope() == scope);
            if (definition.isEmpty()) {
                violations.add(new FieldViolation(field(index, KEY_FIELD), ErrorCodes.FIELD_SETTING_UNKNOWN));
            } else if (!seen.add(key)) {
                violations.add(new FieldViolation(field(index, KEY_FIELD), ErrorCodes.FIELD_SETTING_DUPLICATE));
            }
            definition.ifPresent(definitions::add);
        }
        if (!violations.isEmpty()) {
            throw new ValidationException(violations);
        }
        return definitions;
    }

    private void apply(List<SettingChange> changes, List<SettingDefinition<?>> definitions, long owner) {
        List<NewValue> newValues = validate(changes, definitions);
        if (newValues.isEmpty()) {
            return;
        }
        List<String> keys = newValues.stream().map(newValue -> newValue.definition().key()).toList();
        Map<String, Setting> rows = byKey(repository.findByOwnerIdAndSettingKeyIn(owner, keys));
        List<FieldViolation> conflicts = conflicts(newValues, newValue -> !SettingRows.versionMatches(
                rows.get(newValue.definition().key()), newValue.version()));
        if (!conflicts.isEmpty()) {
            throw ConflictException.onFields(ErrorCodes.CONCURRENT_MODIFICATION, conflicts);
        }
        Set<String> changed = newValues.stream()
                .filter(newValue -> changesEffectiveValue(newValue, rows.get(newValue.definition().key())))
                .map(newValue -> newValue.definition().key()).collect(Collectors.toSet());
        Map<SettingDefinition<?>, Optional<Setting>> ledElsewhere = secretsSentTo(changed);
        requireEnteredAgain(ledElsewhere, newValues, changed);
        List<NewValue> written = newValues.stream()
                .filter(newValue -> write(newValue, rows.get(newValue.definition().key()), owner)).toList();
        written.forEach(newValue -> ledElsewhere.remove(newValue.definition()));
        SettingRows.write(repository, () -> ledElsewhere.forEach(this::raiseVersion),
                conflicts(written, newValue -> true));
        settings.reloadAfterCommit();
    }

    /** The secrets sent to a server that a change of the settings {@code changed} names anew, with their rows. */
    private Map<SettingDefinition<?>, Optional<Setting>> secretsSentTo(Set<String> changed) {
        List<SettingDefinition<?>> secrets = registry.ofScope(SettingScope.GLOBAL).stream()
                .filter(definition -> !Collections.disjoint(definition.destinationKeys(), changed)).toList();
        Map<SettingDefinition<?>, Optional<Setting>> found = new LinkedHashMap<>();
        if (!secrets.isEmpty()) {
            Map<String, Setting> rows = rows(Setting.GLOBAL_OWNER, secrets);
            secrets.forEach(secret -> found.put(secret, Optional.ofNullable(rows.get(secret.key()))));
        }
        return found;
    }

    /** Q-SEC-9: refuses to lead a stored secret to another server ({@link SettingDefinition#sentTo}). */
    private void requireEnteredAgain(Map<SettingDefinition<?>, Optional<Setting>> secrets, List<NewValue> newValues,
            Set<String> changed) {
        Set<SettingDefinition<?>> entered = newValues.stream().map(NewValue::definition).collect(Collectors.toSet());
        Set<String> bound = secrets.entrySet().stream().filter(secret -> !entered.contains(secret.getKey()))
                .filter(secret -> storedValue(secret.getKey(), secret.getValue().orElse(null)).isPresent())
                .flatMap(secret -> secret.getKey().destinationKeys().stream()).filter(changed::contains)
                .collect(Collectors.toSet());
        List<FieldViolation> violations = newValues.stream()
                .filter(newValue -> bound.contains(newValue.definition().key()))
                .map(newValue -> new FieldViolation(field(newValue.index(), VALUE_FIELD),
                        ErrorCodes.FIELD_STORED_SECRET_BOUND))
                .toList();
        if (!violations.isEmpty()) {
            throw new ValidationException(violations);
        }
    }

    /**
     * Q-SEC-9: whoever stores the secret at the same moment, or has read it before the server changed, must not store
     * it for the new server without knowing: both requests write the row of the secret, so that they meet there.
     */
    private void raiseVersion(SettingDefinition<?> secret, Optional<Setting> row) {
        row.ifPresentOrElse(repository::raiseVersion,
                () -> repository.save(Setting.global(secret.key(), null)));
    }

    private boolean changesEffectiveValue(NewValue newValue, @Nullable Setting row) {
        String byDefault = newValue.definition().defaultCanonical();
        String current = storedValue(newValue.definition(), row)
                .map(stored -> canonical(newValue.definition(), stored)).orElse(byDefault);
        return !Objects.equals(current, newValue.canonical() == null ? byDefault : newValue.canonical());
    }

    /** A value stored before its definition got one canonical form is the same value in that form. */
    private static <T> String canonical(SettingDefinition<T> definition, String stored) {
        return definition.isSecret() ? stored : definition.codec().format(definition.codec().parse(stored));
    }

    /** The stored value if there is one that still fits its definition. */
    private Optional<String> storedValue(SettingDefinition<?> definition, @Nullable Setting row) {
        return Optional.ofNullable(row).map(Setting::getSettingValue)
                .filter(value -> settings.isUsable(definition, value));
    }

    /** The entries {@code affected} selects, as conflicts of their version. */
    private static List<FieldViolation> conflicts(List<NewValue> newValues, Predicate<NewValue> affected) {
        return newValues.stream().filter(affected)
                .map(newValue -> new FieldViolation(field(newValue.index(), VERSION_FIELD),
                        ErrorCodes.FIELD_CONCURRENT_MODIFICATION))
                .toList();
    }

    /** Canonical new values (absent secrets skipped); all invalid values at once as field errors. */
    private static List<NewValue> validate(List<SettingChange> changes, List<SettingDefinition<?>> definitions) {
        List<FieldViolation> violations = new ArrayList<>();
        List<NewValue> newValues = new ArrayList<>();
        for (int index = 0; index < changes.size(); index++) {
            SettingChange change = changes.get(index);
            SettingDefinition<?> definition = definitions.get(index);
            if (!change.valuePresent()) {
                if (!definition.isSecret()) {
                    violations.add(new FieldViolation(field(index, VALUE_FIELD), ErrorCodes.FIELD_REQUIRED));
                }
                continue;
            }
            try {
                String canonical = change.value() == null ? null : definition.codec().canonicalize(change.value());
                newValues.add(new NewValue(index, definition, canonical, change.version()));
            } catch (InvalidSettingValueException invalid) {
                violations.add(new FieldViolation(field(index, VALUE_FIELD), invalid.code(), invalid.args()));
            }
        }
        if (!violations.isEmpty()) {
            throw new ValidationException(violations);
        }
        return newValues;
    }

    /** @return whether there is something to write: the stored value changes or is the first one */
    private boolean write(NewValue newValue, @Nullable Setting row, long owner) {
        String key = newValue.definition().key();
        String stored = newValue.canonical() != null && newValue.definition().isSecret()
                ? cipher.encrypt(newValue.canonical(), key) : newValue.canonical();
        if (Objects.equals(stored, row == null ? null : row.getSettingValue())) {
            return false;
        }
        if (row != null) {
            row.changeValue(stored);
        } else {
            repository.save(owner == Setting.GLOBAL_OWNER ? Setting.global(key, stored)
                    : Setting.ofUser(key, owner, stored));
        }
        return true;
    }

    private List<SettingState> states(List<SettingDefinition<?>> definitions, long owner,
            Predicate<SettingDefinition<?>> changeable) {
        Map<String, Setting> rows = rows(owner, definitions);
        return definitions.stream()
                .map(definition -> state(definition, rows.get(definition.key()), changeable.test(definition)))
                .toList();
    }

    private Map<String, Setting> rows(long owner, List<SettingDefinition<?>> definitions) {
        return byKey(repository.findByOwnerIdAndSettingKeyIn(owner, keys(definitions)));
    }

    private static List<String> keys(List<SettingDefinition<?>> definitions) {
        return definitions.stream().map(SettingDefinition::key).toList();
    }

    private static Map<String, Setting> byKey(List<Setting> rows) {
        return rows.stream().collect(Collectors.toMap(Setting::getSettingKey, Function.identity()));
    }

    private SettingState state(SettingDefinition<?> definition, @Nullable Setting row, boolean changeable) {
        SettingCodec<?> codec = definition.codec();
        Optional<String> storedValue = storedValue(definition, row);
        Object value = definition.isSecret() ? null : storedValue.map(codec::toApi).orElse(null);
        String defaultCanonical = definition.defaultCanonical();
        return new SettingState(definition.key(), definition.type(), value,
                defaultCanonical == null ? null : codec.toApi(defaultCanonical), codec.allowedValues(),
                codec.enumName(), definition.isSecret(), storedValue.isPresent(),
                row == null ? null : row.getVersion(), changeable, definition.destinationKeys());
    }

    private static String field(int index, String name) {
        return ENTRY.formatted(index) + name;
    }

    /** A validated change of entry {@code index}: canonical value, {@code null} to reset. Never printed with value. */
    private record NewValue(int index, SettingDefinition<?> definition, @Nullable String canonical,
            @Nullable Long version) {

        @Override
        public String toString() {
            return "NewValue[" + definition.key() + "]";
        }
    }
}
