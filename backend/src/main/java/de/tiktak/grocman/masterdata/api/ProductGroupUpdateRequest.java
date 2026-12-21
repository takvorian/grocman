package de.tiktak.grocman.masterdata.api;

import de.tiktak.grocman.common.validation.StorableText;
import de.tiktak.grocman.masterdata.domain.OrderedRecord;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.jspecify.annotations.Nullable;

/**
 * Body of {@code PUT /api/v1/product-groups/{id}} (W10.2).
 *
 * @param active {@code false} retires a group in use; it keeps its place in every order
 * @param version the version read; alternatively as {@code If-Match} header (API-C-6)
 */
public record ProductGroupUpdateRequest(@NotNull String name,
        @Nullable @Size(max = OrderedRecord.DESCRIPTION_MAX_LENGTH) @StorableText String description,
        @NotNull Boolean active, @Nullable Long version) {
}
