package de.tiktak.grocman.masterdata.api;

import de.tiktak.grocman.masterdata.domain.UnitKind;
import org.jspecify.annotations.Nullable;

/**
 * A unit of measurement (W07.1).
 *
 * @param abbreviation shown next to every amount; unique ignoring case and accents
 * @param decimals decimal places shown, 0 to 3
 * @param active an inactive unit is no longer offered for selection; amounts in it and its conversions keep working
 * @param usageCount conversions, container types, products, stock and recipes using the unit; a unit in use can only
 *     be deactivated (W07.4)
 */
public record UnitResponse(Long id, Long version, String name, String namePlural, String abbreviation, UnitKind kind,
        Integer decimals, @Nullable String description, Boolean active, Long usageCount) {
}
