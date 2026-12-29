package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.domain.UnitKind;
import org.jspecify.annotations.Nullable;

/**
 * A unit as read after the transaction (W07.1).
 *
 * @param usageCount uses by conversions, container types and the modules that report through {@link RecordUseCounter};
 *     a unit in use can only be deactivated
 */
public record UnitView(long id, long version, String name, String namePlural, String abbreviation, UnitKind kind,
        int decimals, @Nullable String description, boolean active, long usageCount) {

    static UnitView of(Unit unit, long usageCount) {
        return new UnitView(unit.getId(), unit.getVersion(), unit.getName(), unit.getNamePlural(),
                unit.getAbbreviation(), unit.getKind(), unit.getDecimals(), unit.getDescription().orElse(null),
                unit.isActive(), usageCount);
    }
}
