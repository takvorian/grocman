package de.tiktak.grocman.common.domain;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.ValidationException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import org.jspecify.annotations.Nullable;

/**
 * Precision and range of stored points in time and dates.
 *
 * <p>Instants are stored with microsecond precision ({@code DATETIME(6)}); the databases round or truncate finer
 * values differently. Truncate every {@link Instant} with {@link #toStored(Instant)} before saving it, so that the
 * stored value equals the value in memory and in the response.
 *
 * <p>Instants and dates are limited to {@link #MIN_DATE} … {@link #MAX_DATE} (instants: from the first moment of the
 * first day to the last microsecond of the last day, UTC). The upper bound is what {@code DATETIME(6)} and
 * {@code DATE} hold on MariaDB (year 9999; later instants fail at commit, H2 and PostgreSQL accept them). The lower
 * bound is the earliest that survives the round trip on every supported database: MariaDB moves instants of the year
 * 0001 by a year, and H2 moves dates of the local-mean-time era of the JVM time zone back by a day (seen in
 * Europe/Berlin up to and including 1893-04-01, the day that zone switched to CET; 1900-01-01 survives). Earlier
 * household data does not exist.
 */
public final class TimePrecision {

    /** Earliest storable date. */
    public static final LocalDate MIN_DATE = LocalDate.of(1900, 1, 1);
    /** Latest storable date. */
    public static final LocalDate MAX_DATE = LocalDate.of(9999, 12, 31);
    /** Earliest storable instant: start of {@link #MIN_DATE}, UTC. */
    public static final Instant MIN_INSTANT = MIN_DATE.atStartOfDay(ZoneOffset.UTC).toInstant();
    /** Latest storable instant: last microsecond of {@link #MAX_DATE}, UTC. */
    public static final Instant MAX_INSTANT = MAX_DATE.atTime(LocalTime.MAX).toInstant(ZoneOffset.UTC)
            .truncatedTo(ChronoUnit.MICROS);

    private TimePrecision() {
    }

    /**
     * The instant truncated to microseconds; {@code null} stays {@code null}. For instants of the application itself
     * (clock, computed); instants from clients and imports go through {@link #toStored(String, Instant)}.
     *
     * @throws IllegalArgumentException when the instant lies outside the storable range (a programming error)
     */
    public static @Nullable Instant toStored(@Nullable Instant instant) {
        Instant stored = truncate(instant);
        if (stored != null && !isStorable(stored)) {
            throw new IllegalArgumentException("Instant outside the storable range: " + stored);
        }
        return stored;
    }

    /**
     * The instant truncated to microseconds; {@code null} stays {@code null}. For instants from outside (query
     * parameters, imports).
     *
     * @throws ValidationException 400 with field code {@code INVALID} on {@code field} outside the storable range
     */
    public static @Nullable Instant toStored(String field, @Nullable Instant instant) {
        Instant stored = truncate(instant);
        if (stored != null && !isStorable(stored)) {
            throw new ValidationException(new FieldViolation(field, ErrorCodes.FIELD_INVALID));
        }
        return stored;
    }

    /**
     * The date unchanged; for dates from outside (query parameters, imports).
     *
     * @throws ValidationException 400 with field code {@code INVALID} on {@code field} outside the storable range
     */
    public static @Nullable LocalDate requireStorable(String field, @Nullable LocalDate date) {
        if (date != null && !isStorable(date)) {
            throw new ValidationException(new FieldViolation(field, ErrorCodes.FIELD_INVALID));
        }
        return date;
    }

    /** Whether every supported database stores the (already truncated) instant unchanged. */
    public static boolean isStorable(Instant instant) {
        return !instant.isBefore(MIN_INSTANT) && !instant.isAfter(MAX_INSTANT);
    }

    /** Whether every supported database stores the date unchanged. */
    public static boolean isStorable(LocalDate date) {
        return !date.isBefore(MIN_DATE) && !date.isAfter(MAX_DATE);
    }

    private static @Nullable Instant truncate(@Nullable Instant instant) {
        return instant == null ? null : instant.truncatedTo(ChronoUnit.MICROS);
    }
}
