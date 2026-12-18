package de.tiktak.grocman.common.text;

import java.util.Locale;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * The installation language (Q-I18N-7): shipped master data (roles, units, keys) is created at the first start with
 * names in this language. They are user data afterwards and never translated again.
 *
 * <p>Configured by {@value #PROPERTY} (environment variable {@code GROCMAN_INSTALL_LANGUAGE}), a BCP-47 tag such as
 * {@code de}; default {@code en}. A language without shipped texts falls back to English, like every text.
 * Typical use in a seeding service: {@code new Unit(installationLanguage.text("common.unit.GRAM"))}.
 */
@Component
public class InstallationLanguage {

    /** Configuration property of the installation language. */
    public static final String PROPERTY = "grocman.installation.language";

    private final MessageResolver messages;
    private final Locale locale;

    /**
     * @throws IllegalArgumentException at start-up when the tag names no language (e.g. empty or malformed)
     */
    public InstallationLanguage(MessageResolver messages, @Value("${" + PROPERTY + ":en}") String languageTag) {
        this.messages = messages;
        this.locale = Locale.forLanguageTag(languageTag.strip());
        if (locale.getLanguage().isEmpty()) {
            throw new IllegalArgumentException(PROPERTY + " must be a BCP-47 language tag such as en or de, got '"
                    + languageTag + "'");
        }
    }

    /** The installation language as locale. */
    public Locale locale() {
        return locale;
    }

    /** The shipped text {@code key} in the installation language (English when it has no text there). */
    public String text(String key) {
        return messages.resolve(key, locale);
    }
}
