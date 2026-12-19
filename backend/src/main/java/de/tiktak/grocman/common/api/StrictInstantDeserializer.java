package de.tiktak.grocman.common.api;

import de.tiktak.grocman.common.domain.TimePrecision;
import java.io.Serial;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.deser.std.StdScalarDeserializer;

/**
 * API-C-1: an {@link Instant} is only accepted as ISO-8601 string ({@code 2026-12-18T10:15:30Z}); Jackson's own
 * deserializer would also read a number as epoch seconds, which the coercion settings do not prevent.
 * The result is truncated to the stored precision ({@link TimePrecision#toStored(Instant)}), so no request DTO can
 * forget it and the response equals the stored value. Instants outside the range every database stores
 * ({@link TimePrecision#MIN_INSTANT} … {@link TimePrecision#MAX_INSTANT}) are rejected like malformed ones (400
 * {@code INVALID} on the field), instead of failing in the database.
 */
public class StrictInstantDeserializer extends StdScalarDeserializer<Instant> {

    @Serial
    private static final long serialVersionUID = 1L;

    public StrictInstantDeserializer() {
        super(Instant.class);
    }

    @Override
    public Instant deserialize(JsonParser parser, DeserializationContext context) {
        if (!parser.hasToken(JsonToken.VALUE_STRING)) {
            return (Instant) context.handleUnexpectedToken(Instant.class, parser);
        }
        String text = parser.getString().strip();
        Instant instant;
        try {
            instant = Instant.parse(text).truncatedTo(ChronoUnit.MICROS);
        } catch (DateTimeParseException e) {
            return (Instant) context.handleWeirdStringValue(Instant.class, text, "not an ISO-8601 instant");
        }
        if (!TimePrecision.isStorable(instant)) {
            return (Instant) context.handleWeirdStringValue(Instant.class, text, "outside the storable range");
        }
        return instant;
    }
}
