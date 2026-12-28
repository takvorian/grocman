package de.tiktak.grocman.common.api;

import de.tiktak.grocman.common.domain.TimePrecision;
import java.io.Serial;
import java.time.LocalDate;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.deser.std.StdScalarDeserializer;

/**
 * API-C-1: a {@link LocalDate} is only accepted as string {@code YYYY-MM-DD}. Jackson's own deserializer also reads
 * arrays ({@code [2026,12,24]}), date-times (cutting off the time) and empty strings ({@code null}). Dates outside
 * the range every database stores ({@link TimePrecision#MIN_DATE} … {@link TimePrecision#MAX_DATE}) are rejected like
 * malformed ones (400 {@code INVALID} on the field).
 */
public class StrictLocalDateDeserializer extends StdScalarDeserializer<LocalDate> {

    @Serial
    private static final long serialVersionUID = 1L;

    public StrictLocalDateDeserializer() {
        super(LocalDate.class);
    }

    @Override
    public LocalDate deserialize(JsonParser parser, DeserializationContext context) {
        if (!parser.hasToken(JsonToken.VALUE_STRING)) {
            return (LocalDate) context.handleUnexpectedToken(LocalDate.class, parser);
        }
        String text = parser.getString();
        return IsoTimes.date(text).orElseGet(() -> (LocalDate) context.handleWeirdStringValue(LocalDate.class, text,
                "not a storable date YYYY-MM-DD"));
    }
}
