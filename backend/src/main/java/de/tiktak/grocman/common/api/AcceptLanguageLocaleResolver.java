package de.tiktak.grocman.common.api;

import de.tiktak.grocman.common.text.MessageResolver;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.List;
import java.util.Locale;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.DispatcherServlet;
import org.springframework.web.servlet.LocaleResolver;

/**
 * Response language (API-C-5, Q-I18N): the best language of {@code Accept-Language} by q-value among the languages
 * the {@link MessageResolver} has texts for; English when none matches or the header is missing or malformed.
 * The result is a language-only locale, so {@code Content-Language} names the language actually used.
 */
@Component(DispatcherServlet.LOCALE_RESOLVER_BEAN_NAME)
public class AcceptLanguageLocaleResolver implements LocaleResolver {

    private final MessageResolver messages;

    public AcceptLanguageLocaleResolver(MessageResolver messages) {
        this.messages = messages;
    }

    @Override
    public Locale resolveLocale(HttpServletRequest request) {
        String header = request.getHeader(HttpHeaders.ACCEPT_LANGUAGE);
        if (header == null || header.isBlank()) {
            return MessageResolver.FALLBACK_LOCALE;
        }
        try {
            List<Locale.LanguageRange> ranges = Locale.LanguageRange.parse(header);
            Locale best = Locale.lookup(ranges, messages.supportedLocales());
            return best == null ? MessageResolver.FALLBACK_LOCALE : best;
        } catch (IllegalArgumentException malformedHeader) {
            return MessageResolver.FALLBACK_LOCALE;
        }
    }

    @Override
    public void setLocale(HttpServletRequest request, HttpServletResponse response, Locale locale) {
        throw new UnsupportedOperationException("The language follows the Accept-Language header");
    }
}
