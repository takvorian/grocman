package de.tiktak.grocman.keys.domain;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * The key types shipped with the application (FM-K-2, FM-K-4), identified by this stable value. They are created once
 * at the first installation with the names {@code common.keyType.<TYPE>} and {@code common.key.<TYPE>.<KEY>} in the
 * installation language (Q-I18N-7); afterwards they are user data. The booking key types are system types
 * (renamable, not deletable); {@link #PRODUCT_TAGS} is an ordinary key type (renamable and deletable). No shipped key
 * is marked as default: the specification marks none.
 */
public enum ShippedKeyType {

    /** Einkaufsart: purchase. */
    PURCHASE_KIND(KeyUsage.BOOKING, false, EnumSet.of(BookingType.PURCHASE),
            key("WEEKLY_SHOPPING", "#2E7D32"), key("SINGLE_PURCHASE", "#1565C0"), key("GIFT", "#AD1457"),
            key("INITIAL_STOCK", "#6B7280")),
    /** Verbrauchsgrund: consumption. */
    CONSUMPTION_REASON(KeyUsage.BOOKING, false, EnumSet.of(BookingType.CONSUME),
            key("COOKING", "#D98200"), key("SNACK", "#6B8E23"), key("GIVEN_AWAY", "#AD1457"), key("OTHER", "#6B7280")),
    /** Verderbgrund: spoilage, required. */
    SPOILAGE_REASON(KeyUsage.BOOKING, true, EnumSet.of(BookingType.SPOIL),
            key("EXPIRED", "#C0392B"), key("MOULD", "#6B8E23"), key("DROPPED", "#D98200"),
            key("TASTES_BAD", "#7A3E8E"), key("OTHER", "#6B7280")),
    /** Inventurgrund: stocktaking, required. */
    INVENTORY_REASON(KeyUsage.BOOKING, true, EnumSet.of(BookingType.INVENTORY),
            key("COUNT_CORRECTION", "#1565C0"), key("SHRINKAGE", "#C0392B"), key("FOUND", "#2E7D32"),
            key("INITIAL_STOCK", "#6B7280")),
    /** Umlagerungsgrund: transfer, split, merge, opening; shipped without keys. */
    TRANSFER_REASON(KeyUsage.BOOKING, false,
            EnumSet.of(BookingType.TRANSFER, BookingType.SPLIT, BookingType.MERGE, BookingType.OPEN)),
    /** Zustandsgrund: state change; shipped without keys. */
    STATE_CHANGE_REASON(KeyUsage.BOOKING, false, EnumSet.of(BookingType.STATE_CHANGE)),
    /** Stornogrund: reversal. */
    REVERSAL_REASON(KeyUsage.BOOKING, false, EnumSet.of(BookingType.REVERSAL),
            key("WRONG_ENTRY", "#C0392B"), key("BOOKED_TWICE", "#D98200"), key("OTHER", "#6B7280")),
    /** Kennzeichen: tags on products (FM-K-4), deletable. */
    PRODUCT_TAGS(KeyUsage.PRODUCT, false, EnumSet.noneOf(BookingType.class),
            key("BASIC_SUPPLY", "#1565C0"), key("EMERGENCY_SUPPLY", "#C0392B"), key("ORGANIC", "#2E7D32"));

    /** Code of the shipped key "initial stock" of {@link #PURCHASE_KIND} and {@link #INVENTORY_REASON} (FM-P-6). */
    public static final String INITIAL_STOCK = "INITIAL_STOCK";

    /** Prefix of the text key of a shipped key type name. */
    public static final String TYPE_TEXT_PREFIX = "common.keyType.";
    /** Prefix of the text key of a shipped key name. */
    public static final String KEY_TEXT_PREFIX = "common.key.";

    /**
     * A shipped key.
     *
     * @param code stable part of its text key
     * @param color its colour, {@code #RRGGBB}
     */
    public record ShippedKey(String code, String color) {
    }

    private final KeyUsage usage;
    private final boolean required;
    private final EnumSet<BookingType> bookingTypes;
    private final List<ShippedKey> keys;

    ShippedKeyType(KeyUsage usage, boolean required, EnumSet<BookingType> bookingTypes, ShippedKey... keys) {
        this.usage = usage;
        this.required = required;
        this.bookingTypes = bookingTypes;
        this.keys = List.of(keys);
    }

    private static ShippedKey key(String code, String color) {
        return new ShippedKey(code, color);
    }

    public KeyUsage usage() {
        return usage;
    }

    /** Whether bookings of the assigned types must carry a key (FM-K-2: spoilage and stocktaking). */
    public boolean required() {
        return required;
    }

    /** The booking types the key type is created with. */
    public Set<BookingType> bookingTypes() {
        return bookingTypes.clone();
    }

    /** The keys in their shipped order. */
    public List<ShippedKey> keys() {
        return keys;
    }

    /** System key types cannot be deleted (FM-K-2); the product tags can (FM-K-4). */
    public boolean system() {
        return this != PRODUCT_TAGS;
    }

    /** Text key of the shipped name, e.g. {@code common.keyType.SPOILAGE_REASON}. */
    public String textKey() {
        return TYPE_TEXT_PREFIX + name();
    }

    /** Text key of the shipped name of one of its keys, e.g. {@code common.key.SPOILAGE_REASON.EXPIRED}. */
    public String keyTextKey(ShippedKey key) {
        return KEY_TEXT_PREFIX + name() + "." + key.code();
    }
}
