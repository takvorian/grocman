package de.tiktak.grocman.i18n.api;

import de.tiktak.grocman.common.api.NameLength;
import de.tiktak.grocman.i18n.domain.Language;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

/**
 * Body of {@code POST /api/v1/i18n/languages} (W25.3).
 *
 * @param code language and optional region in any case, stored canonically ({@code pt-br} → {@code pt-BR})
 * @param name name of the language, at most 100 characters
 * @param active offered to users at once
 */
public record LanguageCreateRequest(@NotNull String code,
        @Schema(maxLength = Language.NAME_MAX_LENGTH, description = NameLength.RULE)
        @NotNull String name, @NotNull Boolean active) {
}
