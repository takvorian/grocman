package de.tiktak.grocman.key.domain;

import de.tiktak.grocman.common.domain.BookingType;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * The key types shipped with the application (FM-K-2, FM-K-4), identified by this stable value. They are created once
 * at the first installation with the names {@code common.keyType.<TYPE>} and, for their keys ({@link ShippedKey}), {@code common.key.<TYPE>.<KEY>} in the
 * installation language (Q-I18N-7); afterwards they are user data. The booking key types are system types
 * (renamable, not deletable); {@link #PRODUCT_TAGS} is an ordinary key type (renamable and deletable). No shipped key
 * is marked as default: the specification marks none.
 */
public enum ShippedKeyType {

    /** Einkaufsart: purchase. */
    PURCHASE_KIND(KeyUsage.BOOKING, false, EnumSet.of(BookingType.PURCHASE)),
    /** Verbrauchsgrund: consumption. */
    CONSUMPTION_REASON(KeyUsage.BOOKING, false, EnumSet.of(BookingType.CONSUME)),
    /** Verderbgrund: spoilage, required. */
    SPOILAGE_REASON(KeyUsage.BOOKING, true, EnumSet.of(BookingType.SPOIL)),
    /** Inventurgrund: stocktaking, required. */
    INVENTORY_REASON(KeyUsage.BOOKING, true, EnumSet.of(BookingType.INVENTORY)),
    /** Umlagerungsgrund: transfer, split, merge, opening; shipped without keys. */
    TRANSFER_REASON(KeyUsage.BOOKING, false,
            EnumSet.of(BookingType.TRANSFER, BookingType.SPLIT, BookingType.MERGE, BookingType.OPEN)),
    /** Zustandsgrund: state change; shipped without keys. */
    STATE_CHANGE_REASON(KeyUsage.BOOKING, false, EnumSet.of(BookingType.STATE_CHANGE)),
    /** Stornogrund: reversal. */
    REVERSAL_REASON(KeyUsage.BOOKING, false, EnumSet.of(BookingType.REVERSAL)),
    /** Kennzeichen: tags on products (FM-K-4), deletable. */
    PRODUCT_TAGS(KeyUsage.PRODUCT, false, EnumSet.noneOf(BookingType.class));

    /** Prefix of the text key of a shipped key type name. */
    public static final String TYPE_TEXT_PREFIX = "common.keyType.";
    /** Prefix of the text key of a shipped key name. */
    public static final String KEY_TEXT_PREFIX = "common.key.";

    private final KeyUsage usage;
    private final boolean required;
    private final EnumSet<BookingType> bookingTypes;

    ShippedKeyType(KeyUsage usage, boolean required, EnumSet<BookingType> bookingTypes) {
        this.usage = usage;
        this.required = required;
        this.bookingTypes = bookingTypes;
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

    /** Its keys in their shipped order ({@link ShippedKey} is the source). */
    public List<ShippedKey> keys() {
        return Arrays.stream(ShippedKey.values()).filter(key -> key.keyType() == this).toList();
    }

    /** System key types cannot be deleted (FM-K-2); the product tags can (FM-K-4). */
    public boolean system() {
        return this != PRODUCT_TAGS;
    }

    /** Text key of the shipped name, e.g. {@code common.keyType.SPOILAGE_REASON}. */
    public String textKey() {
        return TYPE_TEXT_PREFIX + name();
    }
}
