package de.tiktak.grocman.common.api;

import de.tiktak.grocman.common.domain.TimePrecision;
import java.io.Serial;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.deser.std.StdScalarDeserializer;

/**
 * API-C-1: an {@link Instant} is only accepted as ISO-8601 string ({@code 2026-12-18T10:15:30Z}); Jackson's own
 * deserializer would also read a number as epoch seconds, which the coercion settings do not prevent.
 * The result is truncated to the stored precision ({@link TimePrecision#toStored(Instant)}), so no request DTO can
 * forget it and the response equals the stored value.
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
        try {
            return TimePrecision.toStored(Instant.parse(text));
        } catch (DateTimeParseException e) {
            return (Instant) context.handleWeirdStringValue(Instant.class, text, "not an ISO-8601 instant");
        }
    }
}
