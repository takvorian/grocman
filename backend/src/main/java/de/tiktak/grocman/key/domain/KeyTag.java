package de.tiktak.grocman.key.domain;

/**
 * A key as other modules check and show it: a coloured badge (FM-K-1, FM-K-4).
 *
 * @param usage what the keys of its key type are attached to
 * @param color {@code #RRGGBB} in upper case
 */
public record KeyTag(long id, String name, String color, boolean active, KeyTypeRef keyType, KeyUsage usage) {

    static KeyTag of(BookingKey key) {
        KeyType type = key.getKeyType();
        return new KeyTag(key.getId(), key.getName(), key.getColor(), key.isActive(),
                new KeyTypeRef(type.getId(), type.getName()), type.getUsage());
    }
}
