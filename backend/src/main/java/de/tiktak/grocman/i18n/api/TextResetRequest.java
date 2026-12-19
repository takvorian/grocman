package de.tiktak.grocman.i18n.api;

import de.tiktak.grocman.common.text.LanguageCode;
import de.tiktak.grocman.i18n.domain.UiText;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * One text of {@link TextsResetRequest}.
 *
 * @param version the version read (API-C-6)
 */
public record TextResetRequest(@NotNull @Size(max = UiText.KEY_MAX_LENGTH) String key,
        @NotNull @Size(max = LanguageCode.COLUMN_LENGTH) String language, @NotNull Long version) {
}
