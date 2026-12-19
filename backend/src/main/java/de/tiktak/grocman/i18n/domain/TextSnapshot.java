package de.tiktak.grocman.i18n.domain;

import de.tiktak.grocman.common.text.LanguageCode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * Immutable in-memory copy of the texts of the active languages and English, replaced as a whole after every committed
 * change (see {@link DatabaseMessageResolver}). Deliveries (Q-I18N-3) are computed once per snapshot and cached in it,
 * so a new snapshot starts with an empty cache.
 */
public final class TextSnapshot {

    private static final String DIGEST = "SHA-256";
    private static final char SEPARATOR = '\u0000';

    /** language code → key → text, for every active language and English (possibly without texts). */
    private final Map<String, Map<String, String>> textsByLanguage;
    private final SortedMap<String, String> fallbackTexts;
    private final Set<Locale> supportedLocales;
    private final Locale defaultLocale;
    private final Map<DeliveryKey, TextDelivery> deliveries = new ConcurrentHashMap<>();

    /**
     * Rows of other languages than the active ones and English are ignored.
     *
     * @param defaultLanguage code of the default language of the installation; English is used when it is not active
     */
    TextSnapshot(Set<String> activeLanguages, String defaultLanguage, List<TextRow> rows) {
        Map<String, Map<String, String>> texts = new HashMap<>();
        texts.put(LanguageCode.FALLBACK, new HashMap<>());
        activeLanguages.forEach(code -> texts.put(code, new HashMap<>()));
        rows.stream().filter(row -> texts.containsKey(row.language()))
                .forEach(row -> texts.get(row.language()).put(row.key(), row.content()));
        this.textsByLanguage = texts.entrySet().stream()
                .collect(Collectors.toUnmodifiableMap(Map.Entry::getKey, entry -> Map.copyOf(entry.getValue())));
        this.fallbackTexts = Collections.unmodifiableSortedMap(
                new TreeMap<>(textsByLanguage.get(LanguageCode.FALLBACK)));
        this.supportedLocales = textsByLanguage.keySet().stream().map(Locale::forLanguageTag)
                .collect(Collectors.toUnmodifiableSet());
        this.defaultLocale = Locale.forLanguageTag(textsByLanguage.containsKey(defaultLanguage) ? defaultLanguage
                : LanguageCode.FALLBACK);
    }

    /** The default language if it is active, else English ({@code MessageResolver#defaultLocale()}). */
    public Locale defaultLocale() {
        return defaultLocale;
    }

    /** The active languages and English as locales. */
    public Set<Locale> supportedLocales() {
        return supportedLocales;
    }

    /**
     * The text of {@code key} in the first language of {@link #chain} that has one; empty for an unknown key.
     */
    public Optional<String> text(String key, Locale locale) {
        for (String code : chain(locale)) {
            String text = textsByLanguage.get(code).get(key);
            if (text != null) {
                return Optional.of(text);
            }
        }
        return Optional.empty();
    }

    /**
     * The languages searched for a text: the exact tag ({@code pt-BR}), its base language ({@code pt}) and English, as
     * far as they are active. Empty languages are kept, so English is always last.
     */
    List<String> chain(Locale locale) {
        List<String> chain = new ArrayList<>(3);
        LanguageCode.canonical(locale.toLanguageTag()).ifPresent(code -> {
            addIfKnown(code, chain);
            addIfKnown(LanguageCode.baseLanguage(code), chain);
        });
        addIfKnown(LanguageCode.FALLBACK, chain);
        return chain;
    }

    private void addIfKnown(String code, List<String> chain) {
        if (textsByLanguage.containsKey(code) && !chain.contains(code)) {
            chain.add(code);
        }
    }

    /**
     * The active language that serves a requested code: the code itself or its base language ({@code de-AT} →
     * {@code de}); empty if neither is active.
     */
    public Optional<String> servingLanguage(String code) {
        return LanguageCode.closest(code, textsByLanguage.keySet());
    }

    /**
     * The texts of a client scope in an active language (Q-I18N-3): every key with one of the prefixes, each in the
     * first language of the chain that has it, so the client needs no fallback; with a strong entity tag of the
     * content.
     */
    TextDelivery delivery(String language, List<String> prefixes) {
        return deliveries.computeIfAbsent(new DeliveryKey(language, prefixes), this::computeDelivery);
    }

    private TextDelivery computeDelivery(DeliveryKey request) {
        Locale locale = Locale.forLanguageTag(request.language());
        Map<String, String> texts = new LinkedHashMap<>();
        fallbackTexts.forEach((key, fallback) -> {
            if (request.prefixes().stream().anyMatch(key::startsWith)) {
                texts.put(key, text(key, locale).orElse(fallback));
            }
        });
        return new TextDelivery(request.language(), Collections.unmodifiableMap(texts), entityTag(request, texts));
    }

    private static String entityTag(DeliveryKey request, Map<String, String> texts) {
        try {
            MessageDigest digest = MessageDigest.getInstance(DIGEST);
            update(digest, request.language());
            request.prefixes().forEach(prefix -> update(digest, prefix));
            texts.forEach((key, text) -> {
                update(digest, key);
                update(digest, text);
            });
            return "\"" + HexFormat.of().formatHex(digest.digest()) + "\"";
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(DIGEST + " is part of every JDK", e);
        }
    }

    private static void update(MessageDigest digest, String value) {
        digest.update(value.getBytes(StandardCharsets.UTF_8));
        digest.update((byte) SEPARATOR);
    }

    private record DeliveryKey(String language, List<String> prefixes) {
    }
}
