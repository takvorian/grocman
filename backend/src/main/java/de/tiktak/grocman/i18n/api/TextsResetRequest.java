package de.tiktak.grocman.i18n.api;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * Body of {@code POST /api/v1/i18n/texts/reset} (W25.2).
 *
 * @param texts 1 to {@value TextsPatchRequest#MAX_ENTRIES} texts
 */
public record TextsResetRequest(
        @NotNull @Size(min = 1, max = TextsPatchRequest.MAX_ENTRIES) List<@NotNull @Valid TextResetRequest> texts) {
}
