package de.tiktak.grocman.stock.domain;

import com.fasterxml.jackson.annotation.JsonValue;
import java.nio.charset.StandardCharsets;
import tools.jackson.databind.util.RawValue;

/**
 * The answer to a booking request. A stored one (FM-BK-6) is sent as the bytes that were stored: a repetition gets the
 * same body, also after an update of the application changed the answer class.
 *
 * @param <T> what the answer describes, for the API contract
 */
public final class BookingAnswer<T> {

    private final Object content;

    private BookingAnswer(Object content) {
        this.content = content;
    }

    /** An answer that is not stored, such as a preview. */
    public static <T> BookingAnswer<T> of(T answer) {
        return new BookingAnswer<>(answer);
    }

    static <T> BookingAnswer<T> stored(byte[] json) {
        return new BookingAnswer<>(new RawValue(new String(json, StandardCharsets.UTF_8)));
    }

    @JsonValue
    Object content() {
        return content;
    }
}
