package de.tiktak.grocman.key.domain;

import de.tiktak.grocman.common.domain.BookingType;
import java.util.Arrays;
import java.util.Optional;

/**
 * The keys shipped with the application (FM-K-2, FM-K-4), each with the shipped key type it belongs to. The single
 * source for the bootstrap (which creates them in this order, Q-I18N-7) and for {@link BookingKeyService#findShipped}
 * (which finds them again after renames). The constant is named {@code <KEY TYPE>_<CODE>}; the code is stored in
 * {@code booking_key.shipped_key}, and the constant name is the last segment of the text key
 * {@code common.key.<KEY TYPE>_<CODE>}.
 */
public enum ShippedKey {

    PURCHASE_KIND_WEEKLY_SHOPPING(ShippedKeyType.PURCHASE_KIND, "WEEKLY_SHOPPING", "#2E7D32"),
    PURCHASE_KIND_SINGLE_PURCHASE(ShippedKeyType.PURCHASE_KIND, "SINGLE_PURCHASE", "#1565C0"),
    PURCHASE_KIND_GIFT(ShippedKeyType.PURCHASE_KIND, "GIFT", "#AD1457"),
    /** Initial stock as kind of purchase (FM-P-6). */
    PURCHASE_KIND_INITIAL_STOCK(ShippedKeyType.PURCHASE_KIND, "INITIAL_STOCK", "#6B7280"),

    CONSUMPTION_REASON_COOKING(ShippedKeyType.CONSUMPTION_REASON, "COOKING", "#D98200"),
    CONSUMPTION_REASON_SNACK(ShippedKeyType.CONSUMPTION_REASON, "SNACK", "#6B8E23"),
    CONSUMPTION_REASON_GIVEN_AWAY(ShippedKeyType.CONSUMPTION_REASON, "GIVEN_AWAY", "#AD1457"),
    CONSUMPTION_REASON_OTHER(ShippedKeyType.CONSUMPTION_REASON, "OTHER", "#6B7280"),

    SPOILAGE_REASON_EXPIRED(ShippedKeyType.SPOILAGE_REASON, "EXPIRED", "#C0392B"),
    SPOILAGE_REASON_MOULD(ShippedKeyType.SPOILAGE_REASON, "MOULD", "#6B8E23"),
    SPOILAGE_REASON_DROPPED(ShippedKeyType.SPOILAGE_REASON, "DROPPED", "#D98200"),
    SPOILAGE_REASON_TASTES_BAD(ShippedKeyType.SPOILAGE_REASON, "TASTES_BAD", "#7A3E8E"),
    SPOILAGE_REASON_OTHER(ShippedKeyType.SPOILAGE_REASON, "OTHER", "#6B7280"),

    INVENTORY_REASON_COUNT_CORRECTION(ShippedKeyType.INVENTORY_REASON, "COUNT_CORRECTION", "#1565C0"),
    INVENTORY_REASON_SHRINKAGE(ShippedKeyType.INVENTORY_REASON, "SHRINKAGE", "#C0392B"),
    INVENTORY_REASON_FOUND(ShippedKeyType.INVENTORY_REASON, "FOUND", "#2E7D32"),
    /** Initial stock as reason of a stocktaking booking (FM-P-6). */
    INVENTORY_REASON_INITIAL_STOCK(ShippedKeyType.INVENTORY_REASON, "INITIAL_STOCK", "#6B7280"),

    REVERSAL_REASON_WRONG_ENTRY(ShippedKeyType.REVERSAL_REASON, "WRONG_ENTRY", "#C0392B"),
    REVERSAL_REASON_BOOKED_TWICE(ShippedKeyType.REVERSAL_REASON, "BOOKED_TWICE", "#D98200"),
    REVERSAL_REASON_OTHER(ShippedKeyType.REVERSAL_REASON, "OTHER", "#6B7280"),

    PRODUCT_TAGS_BASIC_SUPPLY(ShippedKeyType.PRODUCT_TAGS, "BASIC_SUPPLY", "#1565C0"),
    PRODUCT_TAGS_EMERGENCY_SUPPLY(ShippedKeyType.PRODUCT_TAGS, "EMERGENCY_SUPPLY", "#C0392B"),
    PRODUCT_TAGS_ORGANIC(ShippedKeyType.PRODUCT_TAGS, "ORGANIC", "#2E7D32");

    private final ShippedKeyType keyType;
    private final String code;
    private final String color;

    ShippedKey(ShippedKeyType keyType, String code, String color) {
        this.keyType = keyType;
        this.code = code;
        this.color = color;
    }

    /** The shipped key type the key is created in. */
    public ShippedKeyType keyType() {
        return keyType;
    }

    /** Stable code within the key type, stored in {@code booking_key.shipped_key}. */
    public String code() {
        return code;
    }

    /** The shipped colour, {@code #RRGGBB}. */
    public String color() {
        return color;
    }

    /** The shipped key that {@code key} was created as; empty for a key the user made. */
    static Optional<ShippedKey> of(BookingKey key) {
        return key.getShippedKey().flatMap(code -> key.getKeyType().getShippedKey().flatMap(type ->
                Arrays.stream(values()).filter(shipped -> shipped.keyType == type && shipped.code.equals(code))
                        .findFirst()));
    }

    /**
     * FM-P-6: what the journal says of initial stock booked as {@code type}, unless the request names another key;
     * empty for a booking type that initial stock is never booked as.
     */
    public static Optional<ShippedKey> ofInitialStock(BookingType type) {
        return Optional.ofNullable(switch (type) {
            case INVENTORY -> INVENTORY_REASON_INITIAL_STOCK;
            case PURCHASE -> PURCHASE_KIND_INITIAL_STOCK;
            default -> null;
        });
    }

    /** Text key of the shipped name, e.g. {@code common.key.SPOILAGE_REASON_EXPIRED}. */
    public String textKey() {
        return ShippedKeyType.KEY_TEXT_PREFIX + name();
    }
}
