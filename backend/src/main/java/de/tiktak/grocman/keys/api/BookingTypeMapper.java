package de.tiktak.grocman.keys.api;

import de.tiktak.grocman.common.api.Ref;
import de.tiktak.grocman.keys.domain.BookingTypeSetup;
import org.springframework.stereotype.Component;

/** Maps {@link BookingTypeSetup} to {@link BookingTypeResponse}. */
@Component
public class BookingTypeMapper {

    public BookingTypeResponse toResponse(BookingTypeSetup setup) {
        Ref keyType = setup.keyType() == null ? null : new Ref(setup.keyType().id(), setup.keyType().name());
        return new BookingTypeResponse(setup.bookingType(), keyType, setup.required(), setup.keys().stream()
                .map(key -> new BookingTypeKeyResponse(key.id(), key.name(), key.color(), key.defaultKey()))
                .toList());
    }
}
