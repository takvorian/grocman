package de.tiktak.grocman.common.api;

import de.tiktak.grocman.common.domain.TimePrecision;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * API-C-1: the only forms in which the API reads dates ({@code YYYY-MM-DD}) and instants (ISO 8601), in JSON and in
 * query parameters alike. Values outside the range every database stores ({@link TimePrecision}) are no values.
 */
final class IsoTimes {

    private static final Pattern ISO_DATE = Pattern.compile("\\d{4}-\\d{2}-\\d{2}");

    private IsoTimes() {
    }

    static Optional<LocalDate> date(String text) {
        if (!ISO_DATE.matcher(text).matches()) {
            return Optional.empty();
        }
        try {
            return Optional.of(LocalDate.parse(text)).filter(TimePrecision::isStorable);
        } catch (DateTimeParseException noSuchDay) { // e.g. 2026-02-30
            return Optional.empty();
        }
    }

    /** Truncated to the stored precision, so that the response equals the stored value. */
    static Optional<Instant> instant(String text) {
        try {
            return Optional.of(Instant.parse(text.strip()).truncatedTo(ChronoUnit.MICROS))
                    .filter(TimePrecision::isStorable);
        } catch (DateTimeParseException noInstant) {
            return Optional.empty();
        }
    }
}
