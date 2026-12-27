package de.tiktak.grocman.setting.domain;

import de.tiktak.grocman.common.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import org.jspecify.annotations.Nullable;

/**
 * A stored setting value (FM-SET, table {@code setting}): only settings that were ever changed have a row. The value is
 * the canonical string of its {@link SettingCodec}; for secrets the encrypted form ({@link SecretCipher}); {@code null}
 * after a reset (the default applies). The row stays, so that its version keeps counting: a client holding the version
 * of before the reset never matches again (API-C-6, Q-NF-2). Rows disappear only with their user. Rows of the
 * group {@code view.} hold the remembered view state of {@link ViewStateService}.
 *
 * <p>{@code key} and {@code value} are reserved words, hence {@code setting_key} and {@code setting_value}.
 * {@code owner_id} is {@code 0} for global rows and the user id otherwise: the unique constraint
 * ({@code setting_key}, {@code owner_id}) thereby also covers global rows, whose {@code user_id} is {@code null} (unique
 * constraints treat nulls as distinct on H2, MariaDB and PostgreSQL).
 */
@Entity
public class Setting extends BaseEntity {

    /** {@code owner_id} of global rows. */
    static final long GLOBAL_OWNER = 0L;
    /** Length of {@code setting_value}: room for the longest text or view state and for encrypted secrets. */
    static final int VALUE_MAX_LENGTH = 4000;

    @Column(nullable = false, updatable = false, length = SettingDefinition.KEY_MAX_LENGTH)
    private String settingKey;

    @Column(length = VALUE_MAX_LENGTH)
    private @Nullable String settingValue;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private SettingScope scope;

    @Column(updatable = false)
    private @Nullable Long userId;

    @Column(nullable = false, updatable = false)
    private long ownerId;

    protected Setting() {
        // JPA
    }

    private Setting(String settingKey, SettingScope scope, @Nullable Long userId,
            @Nullable String settingValue) {
        this.settingKey = settingKey;
        this.scope = scope;
        this.userId = userId;
        this.ownerId = userId == null ? GLOBAL_OWNER : userId;
        this.settingValue = settingValue;
    }

    static Setting global(String key, @Nullable String value) {
        return new Setting(key, SettingScope.GLOBAL, null, value);
    }

    static Setting ofUser(String key, long userId, String value) {
        return new Setting(key, SettingScope.USER, userId, value);
    }

    public String getSettingKey() {
        return settingKey;
    }

    /** The stored value; {@code null} when the setting was reset to its default (or the view forgotten). */
    public @Nullable String getSettingValue() {
        return settingValue;
    }

    void changeValue(@Nullable String value) {
        this.settingValue = value;
    }

    public SettingScope getScope() {
        return scope;
    }

    public @Nullable Long getUserId() {
        return userId;
    }

    public long getOwnerId() {
        return ownerId;
    }
}
