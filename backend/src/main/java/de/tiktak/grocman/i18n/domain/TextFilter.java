package de.tiktak.grocman.i18n.domain;

import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * Filters of the W25.1 table; all optional.
 *
 * @param search part of the key or of a text in one of the shown languages, ignoring case
 * @param scope {@code web}, {@code android}, {@code server} or {@code common}
 * @param area the second key segment, exactly ({@code login} for {@code web.login.submit})
 * @param languages the shown languages (codes); empty means all
 * @param onlyMissing only keys missing in at least one shown language
 * @param onlyModified only keys modified in at least one shown language
 */
public record TextFilter(@Nullable String search, @Nullable String scope, @Nullable String area,
        List<String> languages, boolean onlyMissing, boolean onlyModified) {

    public TextFilter {
        languages = List.copyOf(languages);
    }
}
