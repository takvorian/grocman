package de.tiktak.grocman.masterdata.api;

import de.tiktak.grocman.common.api.UnitRef;
import java.math.BigDecimal;
import org.jspecify.annotations.Nullable;

/**
 * A container type (W08.4, FM-CT-1).
 *
 * @param tareWeight empty weight in grams
 * @param capacityAmount the capacity in {@code capacityUnit}; both are absent without capacity
 * @param sortOrder position, ascending
 * @param usageCount stock entries and products using it; a container type in use can only be deactivated
 */
public record ContainerTypeResponse(Long id, Long version, String name, BigDecimal tareWeight,
        @Nullable BigDecimal capacityAmount, @Nullable UnitRef capacityUnit, @Nullable String note, Integer sortOrder,
        Boolean active, Long usageCount) {
}
