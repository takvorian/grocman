package de.tiktak.grocman.common.text;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Language codes of texts and of the {@code language} table of the i18n module (Q-I18N-5, W25.3): a BCP-47 tag
 * restricted to a language and an optional region, in canonical case: {@code en}, {@code de}, {@code pt-BR}, {@code es-419}.
 *
 * <p>Why so narrow: these are the tags that {@code Accept-Language} negotiation, Android resource qualifiers
 * ({@code values-pt-rBR}) and vue-i18n handle alike, and a language plus region is what a household needs. Scripts and
 * variants ({@code zh-Hant}, {@code de-1996}) are rejected. Input is accepted in any case and canonicalised (language
 * lower case, region upper case); a canonical code is never longer than {@value #MAX_LENGTH} characters.
 */
public final class LanguageCode {

    /** The fallback language (Q-I18N-5): it has every text, can neither be deleted nor deactivated. */
    public static final String FALLBACK = "en";
    /** Longest canonical code. */
    public static final int MAX_LENGTH = 7;
    /** Column length of {@code language.code}, the same as {@code user_account.language}. */
    public static final int COLUMN_LENGTH = 35;

    private static final Pattern CODE = Pattern.compile("^([A-Za-z]{2,3})(?:-([A-Za-z]{2}|\\d{3}))?$");
    private static final char SEPARATOR = '-';

    private LanguageCode() {
    }

    /** The canonical code, or empty when {@code input} is not a language with optional region. */
    public static Optional<String> canonical(String input) {
        var matcher = CODE.matcher(input.strip());
        if (!matcher.matches()) {
            return Optional.empty();
        }
        String language = matcher.group(1).toLowerCase(Locale.ROOT);
        String region = matcher.group(2);
        return Optional.of(region == null ? language : language + SEPARATOR + region.toUpperCase(Locale.ROOT));
    }

    /**
     * The code of any BCP-47 tag, reduced to language and region ({@code de-DE-1996} → {@code de-DE},
     * {@code zh-Hant-TW} → {@code zh-TW}); empty when the tag names no language. For configured tags such as the
     * installation language, which {@code common.text.InstallationLanguage} accepts in full.
     */
    public static Optional<String> fromLanguageTag(String tag) {
        Optional<String> exact = canonical(tag);
        if (exact.isPresent()) {
            return exact;
        }
        Locale locale = Locale.forLanguageTag(tag.strip());
        String region = locale.getCountry();
        return canonical(region.isEmpty() ? locale.getLanguage() : locale.getLanguage() + SEPARATOR + region);
    }

    /**
     * {@code code} itself if it is in {@code available}, else its base language ({@code de-AT} → {@code de}); empty if
     * neither is. All codes canonical.
     */
    public static Optional<String> closest(String code, Set<String> available) {
        if (available.contains(code)) {
            return Optional.of(code);
        }
        String base = baseLanguage(code);
        return available.contains(base) ? Optional.of(base) : Optional.empty();
    }

    /**
     * Like {@link #closest}, but also widens to a regional variant of the same language ({@code pt} → {@code pt-BR}):
     * {@code preferred} if it is one of them, else the first by code. For the negotiation of {@code Accept-Language}
     * (API-C-5).
     */
    public static Optional<String> bestMatch(String code, Set<String> available, String preferred) {
        Optional<String> closest = closest(code, available);
        if (closest.isPresent()) {
            return closest;
        }
        String base = baseLanguage(code);
        List<String> variants = available.stream().filter(candidate -> baseLanguage(candidate).equals(base))
                .sorted().toList();
        return variants.contains(preferred) ? Optional.of(preferred) : variants.stream().findFirst();
    }

    /** The canonical code, or {@code input} unchanged when it is no language code (it then matches nothing). */
    public static String canonicalOrUnchanged(String input) {
        return canonical(input).orElse(input);
    }

    /** The language part of a canonical code ({@code pt-BR} → {@code pt}). */
    public static String baseLanguage(String code) {
        int separator = code.indexOf(SEPARATOR);
        return separator < 0 ? code : code.substring(0, separator);
    }

    /**
     * The name of a language in that language, capitalised ({@code de} → {@code Deutsch}, {@code pt-BR} →
     * {@code Português (Brasil)}), taken from the JDK; the code itself when the JDK does not know the language.
     * Used for languages the start-up sync creates; the name is data and can be changed in W25.3.
     */
    public static String nativeName(String code) {
        Locale locale = Locale.forLanguageTag(code);
        String name = locale.getDisplayName(locale);
        if (name.isEmpty() || name.equalsIgnoreCase(code) || name.equalsIgnoreCase(locale.getLanguage())) {
            return code;
        }
        return name.substring(0, 1).toUpperCase(locale) + name.substring(1);
    }
}
