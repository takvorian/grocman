package de.tiktak.grocman.i18n.domain;

import java.util.Map;

/**
 * The texts delivered to a client (Q-I18N-3).
 *
 * @param language the language actually served (e.g. {@code de} for a request of {@code de-AT})
 * @param texts key → text, sorted by key, complete thanks to the English fallback
 * @param entityTag strong entity tag of the content, quoted ({@code "…"})
 */
public record TextDelivery(String language, Map<String, String> texts, String entityTag) {
}
