package de.tiktak.grocman.common.domain;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

/**
 * Instants are stored with microsecond precision ({@code DATETIME(6)}); the databases round or truncate finer values
 * differently. Truncate every client-supplied {@link Instant} with {@link #toStored(Instant)} before saving it, so that
 * the stored value equals the value in memory and in the response.
 */
public final class TimePrecision {

    private TimePrecision() {
    }

    /** The instant truncated to microseconds; {@code null} stays {@code null}. */
    public static Instant toStored(Instant instant) {
        return instant == null ? null : instant.truncatedTo(ChronoUnit.MICROS);
    }
}
