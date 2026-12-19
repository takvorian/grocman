package de.tiktak.grocman.common.text;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

/**
 * The default texts shipped with the application (Q-I18N-2, D1): every classpath file
 * {@code i18n/<module>_<language>.properties}, read as UTF-8, grouped by language. No list of modules: a module adds
 * texts by adding its file pair.
 *
 * @param textsByLanguage language code → key → text
 */
public record ShippedTexts(Map<String, Map<String, String>> textsByLanguage) {

    /** Where the shipped files are. */
    public static final String LOCATION_PATTERN = "classpath*:i18n/*_*.properties";
    /** {@code <module>_<language>.properties}; the module name has no underscore. */
    public static final Pattern FILE_NAME = Pattern.compile("^([a-z0-9-]+)_([A-Za-z0-9-]+)\\.properties$");

    public ShippedTexts {
        Map<String, Map<String, String>> copy = new HashMap<>();
        textsByLanguage.forEach((language, texts) -> copy.put(language, Map.copyOf(texts)));
        textsByLanguage = Collections.unmodifiableMap(copy);
    }

    /**
     * Reads all shipped files.
     *
     * @throws IllegalStateException when a file name has no valid language code, a file is not valid UTF-8 or
     *     properties, or a key occurs twice in one language (also across files): the application must not start with
     *     broken texts
     */
    public static ShippedTexts fromClasspath() {
        Map<String, Map<String, String>> texts = new HashMap<>();
        try {
            for (Resource resource : new PathMatchingResourcePatternResolver().getResources(LOCATION_PATTERN)) {
                addFile(resource, texts);
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read the text files " + LOCATION_PATTERN, e);
        }
        return new ShippedTexts(texts);
    }

    private static void addFile(Resource resource, Map<String, Map<String, String>> texts) throws IOException {
        String fileName = String.valueOf(resource.getFilename());
        Matcher matcher = FILE_NAME.matcher(fileName);
        Optional<String> language = matcher.matches() ? LanguageCode.canonical(matcher.group(2)) : Optional.empty();
        if (language.isEmpty()) {
            throw new IllegalStateException("Text file " + fileName + " is not named <module>_<language>.properties");
        }
        Map<String, String> target = texts.computeIfAbsent(language.get(), code -> new HashMap<>());
        read(resource).forEach((key, text) -> {
            if (target.putIfAbsent(key, text) != null) {
                throw new IllegalStateException("Text key " + key + " occurs twice in language " + language.get()
                        + " (" + fileName + ")");
            }
        });
    }

    /**
     * The entries of one text file, strict UTF-8 ({@link PropertiesFormat}).
     *
     * @throws IllegalStateException when the file is not valid UTF-8 or properties, or a key occurs twice in it
     */
    public static Map<String, String> read(Resource resource) throws IOException {
        try {
            return PropertiesFormat.parse(PropertiesFormat.decodeUtf8(resource.getContentAsByteArray()));
        } catch (PropertiesFormat.UnreadableException e) {
            throw new IllegalStateException("Text file " + resource.getFilename() + " cannot be read: "
                    + e.getMessage(), e);
        }
    }

    /** The shipped languages. */
    public Set<String> languages() {
        return textsByLanguage.keySet();
    }

    /** Every key of any language. */
    public Set<String> keys() {
        Set<String> keys = new HashSet<>();
        textsByLanguage.values().forEach(texts -> keys.addAll(texts.keySet()));
        return keys;
    }

    /** The shipped text of {@code key} in {@code language}, if there is one. */
    public Optional<String> text(String language, String key) {
        return Optional.ofNullable(textsByLanguage.getOrDefault(language, Map.of()).get(key));
    }

    /** Number of shipped texts over all languages. */
    public int size() {
        return textsByLanguage.values().stream().mapToInt(Map::size).sum();
    }
}
