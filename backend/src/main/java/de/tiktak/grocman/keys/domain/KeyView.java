package de.tiktak.grocman.keys.domain;

/**
 * A key as read after the transaction (W22.2, W22.4).
 *
 * @param color {@code #RRGGBB} in upper case
 * @param sortOrder position within its key type, ascending
 * @param usageCount number of bookings (usage {@code BOOKING}) or products (usage {@code PRODUCT}) using the key,
 *     summed by {@link KeyUsages}
 */
public record KeyView(long id, long version, KeyTypeRef keyType, String name, String color, int sortOrder,
        boolean defaultKey, boolean active, long usageCount) {

    static KeyView of(BookingKey key, long usageCount) {
        KeyType type = key.getKeyType();
        return new KeyView(key.getId(), key.getVersion(), new KeyTypeRef(type.getId(), type.getName()), key.getName(),
                key.getColor(), key.getSortOrder(), key.isDefaultKey(), key.isActive(), usageCount);
    }
}
