package de.tiktak.grocman.i18n.api;

import de.tiktak.grocman.common.validation.StorableText;
import de.tiktak.grocman.i18n.domain.LanguageCode;
import de.tiktak.grocman.i18n.domain.UiText;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.jspecify.annotations.Nullable;

/**
 * One text of {@link TextsPatchRequest}. An empty or blank text is refused ({@code NOT_BLANK}): a text becomes
 * "missing" only by resetting a text that has no shipped default.
 *
 * @param version the version read; {@code null} to create a missing text
 */
public record TextChangeRequest(@NotNull @Size(max = UiText.KEY_MAX_LENGTH) String key,
        @NotNull @Size(max = LanguageCode.COLUMN_LENGTH) String language,
        @NotBlank @Size(max = UiText.CONTENT_MAX_LENGTH) @StorableText String text,
        @Nullable Long version) {
}
