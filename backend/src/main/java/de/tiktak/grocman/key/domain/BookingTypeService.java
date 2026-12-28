package de.tiktak.grocman.key.domain;

import de.tiktak.grocman.common.domain.BookingType;
import de.tiktak.grocman.key.persistence.BookingKeyRepository;
import de.tiktak.grocman.key.persistence.KeyTypeRepository;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Lookups for the booking dialogs (FM-BK-4, API-BASE {@code GET /booking-types}): per booking type its key type,
 * whether a key is required and the active keys in order with the default marked. The stock module (M2) uses
 * {@link #setup(BookingType)} to offer and check the key of a booking.
 */
@Service
public class BookingTypeService {

    private final KeyTypeRepository keyTypes;
    private final BookingKeyRepository keys;

    BookingTypeService(KeyTypeRepository keyTypes, BookingKeyRepository keys) {
        this.keyTypes = keyTypes;
        this.keys = keys;
    }

    /** Every booking type in declaration order; those without key type have no keys and are not required. */
    @Transactional(readOnly = true)
    public List<BookingTypeSetup> setups() {
        Map<BookingType, KeyType> owners = new EnumMap<>(BookingType.class);
        List<KeyType> assigned = keyTypes.findAllWithBookingTypes();
        assigned.forEach(type -> type.getBookingTypes().forEach(bookingType -> owners.put(bookingType, type)));
        Map<Long, List<BookingKey>> activeKeys = assigned.isEmpty() ? Map.of()
                : keys.findActiveByKeyTypes(assigned.stream().map(KeyType::getId).toList()).stream()
                        .collect(Collectors.groupingBy(key -> key.getKeyType().getId()));
        return Arrays.stream(BookingType.values())
                .map(bookingType -> setup(bookingType, owners.get(bookingType), activeKeys))
                .toList();
    }

    /** The setup of one booking type. */
    @Transactional(readOnly = true)
    public BookingTypeSetup setup(BookingType bookingType) {
        return setups().get(bookingType.ordinal());
    }

    private static BookingTypeSetup setup(BookingType bookingType, @Nullable KeyType owner,
            Map<Long, List<BookingKey>> activeKeys) {
        if (owner == null) {
            return new BookingTypeSetup(bookingType, null, false, List.of());
        }
        List<BookingTypeSetup.KeyChoice> choices = activeKeys.getOrDefault(owner.getId(), List.of()).stream()
                .map(key -> new BookingTypeSetup.KeyChoice(key.getId(), key.getName(), key.getColor(),
                        key.isDefaultKey()))
                .toList();
        return new BookingTypeSetup(bookingType, new KeyTypeRef(owner.getId(), owner.getName()), owner.isRequired(),
                choices);
    }
}
