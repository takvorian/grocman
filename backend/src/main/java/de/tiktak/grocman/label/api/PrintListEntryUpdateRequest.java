package de.tiktak.grocman.label.api;

import de.tiktak.grocman.label.domain.PrintItem;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import org.jspecify.annotations.Nullable;

/**
 * Body of {@code PUT /api/v1/labels/print-list/entries/{id}} (W27.6).
 *
 * @param version the version read; alternatively as {@code If-Match} header (API-C-6)
 */
public record PrintListEntryUpdateRequest(@NotNull @Min(1) @Max(PrintItem.MAX_COPIES) Integer copies,
        @Nullable Long version) {
}
