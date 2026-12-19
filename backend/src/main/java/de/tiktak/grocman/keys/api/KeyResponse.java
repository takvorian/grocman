package de.tiktak.grocman.keys.api;

import de.tiktak.grocman.common.api.Ref;

/**
 * A key (W22.2, W22.4).
 *
 * @param color {@code #RRGGBB} in upper case
 * @param sortOrder position within the key type, ascending
 * @param isDefault the default of its key type (FM-K-3)
 * @param usageCount bookings (usage {@code BOOKING}) or products (usage {@code PRODUCT}) using the key; a key in use
 *     can only be deactivated (FM-K-3)
 */
public record KeyResponse(Long id, Long version, Ref keyType, String name, String color, Integer sortOrder,
        Boolean isDefault, Boolean active, Long usageCount) {
}
