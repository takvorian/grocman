package de.tiktak.grocman.i18n.domain;

import de.tiktak.grocman.common.domain.BaseEntity;
import de.tiktak.grocman.common.text.LanguageCode;
import de.tiktak.grocman.common.text.UniqueNames;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;

/**
 * A language of the user interface (Q-I18N-5, W25.3). English ({@value LanguageCode#FALLBACK}) is created by Liquibase,
 * shipped languages by the start-up sync, others in W25.3. Exactly one language is the default language of the
 * installation (initially {@code GROCMAN_INSTALL_LANGUAGE}); it is always active, and English is always active.
 */
@Entity
public class Language extends BaseEntity {

    /** Longest language name (column {@code language.name}). */
    public static final int NAME_MAX_LENGTH = 100;

    @Column(nullable = false, unique = true, length = LanguageCode.COLUMN_LENGTH)
    private String code;

    @Column(nullable = false, length = NAME_MAX_LENGTH)
    private String name;

    @Column(nullable = false)
    private boolean active;

    @Column(nullable = false)
    private boolean defaultLanguage;

    protected Language() {
    }

    /** A new, non-default language; {@code code} must be canonical ({@link LanguageCode#canonical}). */
    public Language(String code, String name, boolean active) {
        this.code = code;
        this.name = UniqueNames.displayName(name);
        this.active = active;
    }

    public String getCode() {
        return code;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = UniqueNames.displayName(name);
    }

    public boolean isActive() {
        return active;
    }

    public void setActive(boolean active) {
        this.active = active;
    }

    public boolean isDefaultLanguage() {
        return defaultLanguage;
    }

    void setDefaultLanguage(boolean defaultLanguage) {
        this.defaultLanguage = defaultLanguage;
    }

    /** Whether this is the fallback language English. */
    public boolean isFallback() {
        return LanguageCode.FALLBACK.equals(code);
    }
}
