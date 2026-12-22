package de.tiktak.grocman.i18n.api;

import de.tiktak.grocman.common.api.NameLength;
import de.tiktak.grocman.i18n.domain.Language;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import org.jspecify.annotations.Nullable;

/**
 * Body of {@code PUT /api/v1/i18n/languages/{code}} (W25.3): replaces name, active and default flag.
 *
 * @param version the version read; alternatively the {@code If-Match} header (API-C-6)
 * @param defaultLanguage {@code true} makes this the default language (the previous one loses the flag);
 *     {@code false} on the current default language is refused
 */
public record LanguageUpdateRequest(@Nullable Long version,
        @Schema(maxLength = Language.NAME_MAX_LENGTH, description = NameLength.RULE)
        @NotNull String name, @NotNull Boolean active,
        @NotNull Boolean defaultLanguage) {
}
