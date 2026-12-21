package de.tiktak.grocman.masterdata.api;

import de.tiktak.grocman.common.validation.StorableText;
import de.tiktak.grocman.masterdata.domain.OrderedRecord;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.jspecify.annotations.Nullable;

/**
 * Body of {@code POST /api/v1/product-groups} (W10.2): the group is added at the end of the default order (FM-L-3).
 *
 * @param name unique ignoring case and accents, at most 100 characters
 * @param description optional; blank is stored as none
 */
public record ProductGroupCreateRequest(@NotNull String name,
        @Nullable @Size(max = OrderedRecord.DESCRIPTION_MAX_LENGTH) @StorableText String description,
        @NotNull Boolean active) {
}
