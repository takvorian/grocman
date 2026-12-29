package de.tiktak.grocman.key.api;

import de.tiktak.grocman.common.api.Ref;
import de.tiktak.grocman.key.domain.BookingTypeSetup;
import de.tiktak.grocman.key.domain.InitialStockKey;
import de.tiktak.grocman.key.domain.ListedBookingType;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/** Maps {@link ListedBookingType} to {@link BookingTypeResponse}. */
@Component
public class BookingTypeMapper {

    public BookingTypeResponse toResponse(ListedBookingType listed) {
        BookingTypeSetup setup = listed.setup();
        Ref keyType = setup.keyType() == null ? null : new Ref(setup.keyType().id(), setup.keyType().name());
        return new BookingTypeResponse(setup.bookingType(), keyType, setup.required(), setup.keys().stream()
                .map(key -> new BookingTypeKeyResponse(key.id(), key.name(), key.color(), key.shippedKey(),
                        key.defaultKey()))
                .toList(), toResponse(listed.initialStockKey()));
    }

    private static @Nullable InitialStockKeyResponse toResponse(@Nullable InitialStockKey initialStock) {
        return initialStock == null ? null : new InitialStockKeyResponse(initialStock.shippedKey(),
                initialStock.state(), initialStock.key() == null ? null
                        : new Ref(initialStock.key().id(), initialStock.key().name()));
    }
}
