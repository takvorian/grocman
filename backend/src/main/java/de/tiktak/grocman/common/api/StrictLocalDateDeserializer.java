package de.tiktak.grocman.common.api;

import de.tiktak.grocman.common.domain.TimePrecision;
import java.io.Serial;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.regex.Pattern;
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
    private static final Pattern ISO_DATE = Pattern.compile("\\d{4}-\\d{2}-\\d{2}");

    public StrictLocalDateDeserializer() {
        super(LocalDate.class);
    }

    @Override
    public LocalDate deserialize(JsonParser parser, DeserializationContext context) {
        if (!parser.hasToken(JsonToken.VALUE_STRING)) {
            return (LocalDate) context.handleUnexpectedToken(LocalDate.class, parser);
        }
        String text = parser.getString();
        try {
            if (ISO_DATE.matcher(text).matches()) {
                LocalDate date = LocalDate.parse(text);
                if (TimePrecision.isStorable(date)) {
                    return date;
                }
            }
        } catch (DateTimeParseException invalidDate) {
            // falls through to the error below, e.g. 2026-02-30
        }
        return (LocalDate) context.handleWeirdStringValue(LocalDate.class, text, "not a storable date YYYY-MM-DD");
    }
}
