package de.tiktak.grocman.common.text;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

/**
 * Default {@link MessageResolver}: the shipped texts from all classpath files {@code i18n/<module>_<language>.properties}
 * (UTF-8). Placeholders are replaced literally (no {@code MessageFormat} quoting rules), the same way the clients do.
 */
public class PropertiesMessageResolver implements MessageResolver {

    private static final String LOCATION_PATTERN = "classpath*:i18n/*_*.properties";
    private static final Pattern FILE_NAME = Pattern.compile("^[a-z0-9-]+_([a-z]{2})\\.properties$");
    private static final Pattern PLACEHOLDER = Pattern.compile("\\{(\\d+)}");

    private final Map<String, Map<String, String>> textsByLanguage;

    public PropertiesMessageResolver() {
        this.textsByLanguage = loadAll();
    }

    @Override
    public String resolve(String key, Locale locale, Object... args) {
        String text = lookup(locale.getLanguage(), key);
        if (text == null) {
            text = lookup(FALLBACK_LOCALE.getLanguage(), key);
        }
        return text == null ? key : fillPlaceholders(text, args);
    }

    @Override
    public Set<Locale> supportedLocales() {
        Set<Locale> locales = new HashSet<>(Set.of(FALLBACK_LOCALE));
        textsByLanguage.keySet().forEach(language -> locales.add(Locale.of(language)));
        return Set.copyOf(locales);
    }

    private String lookup(String language, String key) {
        return textsByLanguage.getOrDefault(language, Map.of()).get(key);
    }

    private static String fillPlaceholders(String text, Object... args) {
        Matcher matcher = PLACEHOLDER.matcher(text);
        StringBuilder result = new StringBuilder();
        while (matcher.find()) {
            int index = Integer.parseInt(matcher.group(1));
            String replacement = index < args.length ? String.valueOf(args[index]) : matcher.group();
            matcher.appendReplacement(result, Matcher.quoteReplacement(replacement));
        }
        return matcher.appendTail(result).toString();
    }

    private static Map<String, Map<String, String>> loadAll() {
        Map<String, Map<String, String>> result = new HashMap<>();
        try {
            for (Resource resource : new PathMatchingResourcePatternResolver().getResources(LOCATION_PATTERN)) {
                Matcher fileName = FILE_NAME.matcher(String.valueOf(resource.getFilename()));
                if (fileName.matches()) {
                    result.computeIfAbsent(fileName.group(1), language -> new HashMap<>()).putAll(read(resource));
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read the text files " + LOCATION_PATTERN, e);
        }
        return result;
    }

    /** Reads one property file as UTF-8. */
    static Map<String, String> read(Resource resource) throws IOException {
        Properties properties = new Properties();
        try (Reader reader = new InputStreamReader(resource.getInputStream(), StandardCharsets.UTF_8)) {
            properties.load(reader);
        }
        Map<String, String> texts = new HashMap<>();
        properties.stringPropertyNames().forEach(name -> texts.put(name, properties.getProperty(name)));
        return texts;
    }
}
