package de.tiktak.grocman.key.domain;

import de.tiktak.grocman.common.domain.BookingType;
import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * What a booking dialog needs for one booking type (FM-BK-4): its key type, whether a key is required, and the active
 * keys in their order with the default marked.
 *
 * @param keyType the key type of the booking type; {@code null} when it has none (then no key can be chosen)
 * @param required a booking of this type must carry a key
 * @param keys the active keys of the key type in sort order
 */
public record BookingTypeSetup(BookingType bookingType, @Nullable KeyTypeRef keyType, boolean required,
        List<KeyChoice> keys) {

    public BookingTypeSetup {
        keys = List.copyOf(keys);
    }

    /**
     * An active key offered in a booking dialog.
     *
     * @param shippedKey which shipped key it is, whatever it is called now; {@code null}: the user made it
     * @param defaultKey the suggestion when the key type is not required (FM-BK-4)
     */
    public record KeyChoice(long id, String name, String color, @Nullable ShippedKey shippedKey, boolean defaultKey) {
    }

    /** The default key, the suggestion of the booking dialog (FM-BK-4). */
    public Optional<KeyChoice> defaultKey() {
        return keys.stream().filter(KeyChoice::defaultKey).findFirst();
    }
}
