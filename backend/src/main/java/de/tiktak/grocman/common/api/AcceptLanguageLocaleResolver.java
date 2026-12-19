package de.tiktak.grocman.common.api;

import de.tiktak.grocman.common.text.LanguageCode;
import de.tiktak.grocman.common.text.MessageResolver;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.DispatcherServlet;
import org.springframework.web.servlet.LocaleResolver;

/**
 * Response language (API-C-5, Q-I18N): the ranges of {@code Accept-Language} are tried by descending q-value against
 * the languages the {@link MessageResolver} has texts for ({@link MessageResolver#supportedLocales()}, language with
 * optional region). Each range matches exactly, else by its base language ({@code de-AT} → {@code de}), else by a
 * regional variant of its language ({@code pt} → {@code pt-BR}; with several, the default language first, else the
 * first by code, {@link LanguageCode#bestMatch}). When no range matches, the header is missing or unparsable, the
 * result is the default language ({@link MessageResolver#defaultLocale()}). Ranges with q=0 and {@code *} match
 * nothing; empty list elements and whitespace are ignored. {@code Content-Language} names the language actually used.
 */
@Component(DispatcherServlet.LOCALE_RESOLVER_BEAN_NAME)
public class AcceptLanguageLocaleResolver implements LocaleResolver {

    private final MessageResolver messages;

    public AcceptLanguageLocaleResolver(MessageResolver messages) {
        this.messages = messages;
    }

    @Override
    public Locale resolveLocale(HttpServletRequest request) {
        Locale defaultLocale = messages.defaultLocale();
        String header = request.getHeader(HttpHeaders.ACCEPT_LANGUAGE);
        if (header == null || header.isBlank()) {
            return defaultLocale;
        }
        try {
            return bestMatch(Locale.LanguageRange.parse(withoutEmptyElements(header)), defaultLocale)
                    .orElse(defaultLocale);
        } catch (IllegalArgumentException malformedHeader) {
            return defaultLocale;
        }
    }

    private Optional<Locale> bestMatch(List<Locale.LanguageRange> ranges, Locale defaultLocale) {
        Map<String, Locale> supported = messages.supportedLocales().stream()
                .collect(Collectors.toMap(Locale::toLanguageTag, Function.identity()));
        String preferred = defaultLocale.toLanguageTag();
        return ranges.stream().filter(range -> range.getWeight() > 0)
                .map(range -> LanguageCode.fromLanguageTag(range.getRange())
                        .flatMap(code -> LanguageCode.bestMatch(code, supported.keySet(), preferred)))
                .flatMap(Optional::stream)
                .findFirst()
                .map(supported::get);
    }

    /** RFC 9110 allows empty list elements ({@code de,,en}) and whitespace around them. */
    private static String withoutEmptyElements(String header) {
        return Arrays.stream(header.split(",")).map(String::strip).filter(element -> !element.isEmpty())
                .collect(Collectors.joining(","));
    }

    @Override
    public void setLocale(HttpServletRequest request, HttpServletResponse response, Locale locale) {
        throw new UnsupportedOperationException("The language follows the Accept-Language header");
    }
}
