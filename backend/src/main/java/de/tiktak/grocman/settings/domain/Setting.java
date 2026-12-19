package de.tiktak.grocman.settings.domain;

import de.tiktak.grocman.common.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import org.jspecify.annotations.Nullable;

/**
 * A stored setting value (FM-SET, table {@code setting}): only settings that were changed have a row. The value is the
 * canonical string of its {@link SettingCodec}; for secrets the encrypted form ({@link SecretCipher}). Rows of the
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

    @Column(nullable = false, length = VALUE_MAX_LENGTH)
    private String settingValue;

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

    private Setting(String settingKey, SettingScope scope, @Nullable Long userId, String settingValue) {
        this.settingKey = settingKey;
        this.scope = scope;
        this.userId = userId;
        this.ownerId = userId == null ? GLOBAL_OWNER : userId;
        this.settingValue = settingValue;
    }

    static Setting global(String key, String value) {
        return new Setting(key, SettingScope.GLOBAL, null, value);
    }

    static Setting ofUser(String key, long userId, String value) {
        return new Setting(key, SettingScope.USER, userId, value);
    }

    public String getSettingKey() {
        return settingKey;
    }

    public String getSettingValue() {
        return settingValue;
    }

    void changeValue(String value) {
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
