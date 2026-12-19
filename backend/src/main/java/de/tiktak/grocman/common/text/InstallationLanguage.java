package de.tiktak.grocman.common.text;

import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * The installation language (Q-I18N-7): shipped master data (roles, units, keys) is created at the first start with
 * names in this language. They are user data afterwards and never translated again.
 *
 * <p>Configured by {@value #PROPERTY} (environment variable {@code GROCMAN_INSTALL_LANGUAGE}), a BCP-47 tag such as
 * {@code de}; default {@code en}. The tag is reduced to a {@link LanguageCode} and resolved to an existing language
 * ({@link #resolve}): {@code de-DE} is the shipped {@code de}. A language without texts falls back to English, like
 * every text. The start-up sync of the i18n module resolves the tag the same way when it picks the default language.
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
        Set<String> existing = messages.supportedLocales().stream().map(Locale::toLanguageTag)
                .collect(Collectors.toSet());
        this.locale = Locale.forLanguageTag(resolve(languageTag, existing));
    }

    /**
     * The language code of the installation language among {@code existingCodes} (canonical codes): the code of the
     * tag itself ({@code de-DE-1996} → {@code de-DE}), else its base language ({@code de}), else the code of the tag,
     * which then has no texts (yet).
     *
     * @throws IllegalArgumentException when the tag names no language (e.g. empty or malformed)
     */
    public static String resolve(String languageTag, Set<String> existingCodes) {
        String code = LanguageCode.fromLanguageTag(languageTag).orElseThrow(() -> new IllegalArgumentException(
                PROPERTY + " must be a BCP-47 language tag such as en, de or pt-BR, got '" + languageTag + "'"));
        return LanguageCode.closest(code, existingCodes).orElse(code);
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
