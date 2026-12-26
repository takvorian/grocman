package de.tiktak.grocman.masterdata.domain;

import java.math.BigDecimal;
import org.jspecify.annotations.Nullable;

/**
 * A container type as entered (W08.4), for creating and replacing it.
 *
 * @param tareWeight empty weight in grams, not negative
 * @param capacityAmount optional, greater than 0; given exactly when {@code capacityUnitId} is
 */
public record ContainerTypeDraft(String name, BigDecimal tareWeight, @Nullable BigDecimal capacityAmount,
        @Nullable Long capacityUnitId, @Nullable String note, boolean active) {
}
