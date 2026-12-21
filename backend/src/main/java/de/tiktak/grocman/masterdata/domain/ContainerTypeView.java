package de.tiktak.grocman.masterdata.domain;

import java.math.BigDecimal;
import org.jspecify.annotations.Nullable;

/**
 * A container type as read after the transaction (W08.4).
 *
 * @param tareWeight grams, with {@value UnitConverter#AMOUNT_SCALE} decimal places as stored
 * @param usageCount stock entries and products using it, summed by {@link ContainerTypeUsages}; a container type in use
 *     can only be deactivated
 */
public record ContainerTypeView(long id, long version, String name, BigDecimal tareWeight,
        @Nullable BigDecimal capacityAmount, @Nullable UnitSummary capacityUnit, @Nullable String note, int sortOrder,
        boolean active, long usageCount) {

    static ContainerTypeView of(ContainerType type, long usageCount) {
        return new ContainerTypeView(type.getId(), type.getVersion(), type.getName(), type.getTareWeight(),
                type.getCapacityAmount().orElse(null), type.getCapacityUnit().map(UnitSummary::of).orElse(null),
                type.getNote().orElse(null), type.getSortOrder(), type.isActive(), usageCount);
    }
}
