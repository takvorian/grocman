package de.tiktak.grocman.setting.domain;

import de.tiktak.grocman.security.domain.Permission;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

/**
 * One setting a module declares (FM-SET): key {@code <group>.<name>} in camelCase, value type, default, scope, whether
 * it is a secret, who may change it and whether every signed-in user may read it. A module declares its settings as
 * constants and exposes each as a Spring bean (in its {@code *Config}); the settings module collects the beans and knows
 * no setting of another module. Read values with {@link SettingsService}.
 *
 * <pre>{@code
 * public static final SettingDefinition<Long> EXPIRY_LEAD_DAYS =
 *         SettingDefinition.global("stock.expiryLeadDays", SettingCodecs.integer(0, 365), 3L).readableByAll();
 * }</pre>
 *
 * @param <T> the typed value
 */
public final class SettingDefinition<T> {

    /** Longest key; the column {@code setting.setting_key} also holds view keys ({@code view.<key>}). */
    public static final int KEY_MAX_LENGTH = 100;
    /** Group reserved for the remembered view state of {@link ViewStateService}. */
    static final String VIEW_GROUP = "view";
    private static final Pattern KEY = Pattern.compile("[a-z][a-zA-Z0-9]*\\.[a-z][a-zA-Z0-9]*");

    private final String key;
    private final SettingCodec<T> codec;
    private final @Nullable T defaultValue;
    private final SettingScope scope;
    private final @Nullable Permission writePermission;
    private final boolean readableByAll;
    /** Keys of the settings that say where a secret is sent; empty for every other setting. */
    private final List<String> destinationKeys;

    private SettingDefinition(String key, SettingCodec<T> codec, @Nullable T defaultValue, SettingScope scope,
            @Nullable Permission writePermission, boolean readableByAll, List<String> destinationKeys) {
        if (!KEY.matcher(key).matches() || key.length() > KEY_MAX_LENGTH || key.startsWith(VIEW_GROUP + ".")) {
            throw new IllegalArgumentException("Setting key must be <group>.<name> in camelCase: " + key);
        }
        this.key = key;
        this.codec = Objects.requireNonNull(codec);
        this.defaultValue = defaultValue;
        this.scope = scope;
        this.writePermission = writePermission;
        this.readableByAll = readableByAll;
        this.destinationKeys = destinationKeys;
        requireFittingDefault();
    }

    /** A default may come from the environment: one that breaks the rules of the setting stops the start. */
    private void requireFittingDefault() {
        if (defaultValue == null) {
            return;
        }
        try {
            codec.parse(codec.format(defaultValue));
        } catch (InvalidSettingValueException invalid) {
            throw new IllegalArgumentException("The default of setting " + key + " is not valid: " + invalid.code(),
                    invalid);
        }
    }

    /**
     * A global setting with a default; only users with {@code SETTINGS_ADMIN} may read and change it until
     * {@link #readableByAll()} or {@link #changeableWith(Permission)} says otherwise.
     */
    public static <T> SettingDefinition<T> global(String key, SettingCodec<T> codec, T defaultValue) {
        return new SettingDefinition<>(key, codec, Objects.requireNonNull(defaultValue), SettingScope.GLOBAL,
                Permission.SETTINGS_ADMIN, false, List.of());
    }

    /** A setting of each user, read and changed by that user only; {@code defaultValue} {@code null} = unset. */
    public static <T> SettingDefinition<T> perUser(String key, SettingCodec<T> codec, @Nullable T defaultValue) {
        return new SettingDefinition<>(key, codec, defaultValue, SettingScope.USER, null, false, List.of());
    }

    /**
     * A global secret (Q-SEC-9): stored encrypted, never returned by the API, changeable with {@code SETTINGS_ADMIN};
     * no default. Read it with {@link SettingsService#secret(SettingDefinition)}.
     */
    public static SettingDefinition<String> secret(String key, int maxLength) {
        return new SettingDefinition<>(key, SettingCodecs.secret(maxLength), null, SettingScope.GLOBAL,
                Permission.SETTINGS_ADMIN, false, List.of());
    }

    /** Every signed-in user may read this global setting (clients need it, e.g. time zone, currency). */
    public SettingDefinition<T> readableByAll() {
        requireGlobal();
        if (isSecret()) {
            throw new IllegalStateException("A secret is never readable by all: " + key);
        }
        return new SettingDefinition<>(key, codec, defaultValue, scope, writePermission, true, destinationKeys);
    }

    /** Changing this global setting needs {@code permission} instead of {@code SETTINGS_ADMIN}. */
    public SettingDefinition<T> changeableWith(Permission permission) {
        requireGlobal();
        return new SettingDefinition<>(key, codec, defaultValue, scope, Objects.requireNonNull(permission),
                readableByAll, destinationKeys);
    }

    /**
     * Q-SEC-9: a stored secret goes only to the server it was entered for. While it is stored, the settings that name
     * the server change only together with the secret (entered again or deleted), else 400
     * {@code STORED_SECRET_BOUND} on them. Otherwise whoever may change the address, but never sees the secret, could
     * have it sent to a server of their own. A change of these settings also raises the version of the secret (its row
     * is created if there is none), so that a secret entered for the server of before is answered with 409.
     */
    public SettingDefinition<T> sentTo(SettingDefinition<?>... destinations) {
        if (!isSecret()) {
            throw new IllegalStateException("Not a secret: " + key);
        }
        return new SettingDefinition<>(key, codec, defaultValue, scope, writePermission, readableByAll,
                Stream.<SettingDefinition<?>>of(destinations).map(SettingDefinition::key).toList());
    }

    private void requireGlobal() {
        if (scope != SettingScope.GLOBAL) {
            throw new IllegalStateException("Only global settings have permissions: " + key);
        }
    }

    public String key() {
        return key;
    }

    public SettingCodec<T> codec() {
        return codec;
    }

    public SettingType type() {
        return codec.type();
    }

    public @Nullable T defaultValue() {
        return defaultValue;
    }

    /** The canonical string of the default, {@code null} when there is none. */
    @Nullable String defaultCanonical() {
        return defaultValue == null ? null : codec.format(defaultValue);
    }

    /** The settings {@link #sentTo} named. */
    List<String> destinationKeys() {
        return destinationKeys;
    }

    public SettingScope scope() {
        return scope;
    }

    public boolean isSecret() {
        return codec.type() == SettingType.SECRET;
    }

    /** Permission needed to change a global setting; {@code null} for per-user settings (the user's own). */
    public @Nullable Permission writePermission() {
        return writePermission;
    }

    public boolean isReadableByAll() {
        return readableByAll;
    }

    @Override
    public String toString() {
        return "SettingDefinition[" + key + ", " + codec.type() + ", " + scope + "]";
    }
}
