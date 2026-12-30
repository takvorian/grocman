package de.tiktak.grocman.importing.domain;

import java.time.LocalDate;
import org.jspecify.annotations.Nullable;

/**
 * What the connection check found out (W26.2).
 *
 * @param httpStatus of an answer that was no success
 * @param version also for a Grocy that is too old, as far as it can be read
 * @param timeZone as Grocy names it
 * @param newerThanTested GrocMan reads this version, but was not tested with it
 */
public record GrocyConnectionResult(GrocyConnectionStatus status, @Nullable Integer httpStatus,
        @Nullable String version, @Nullable LocalDate releaseDate, @Nullable String timeZone,
        boolean newerThanTested) {

    static GrocyConnectionResult failed(GrocyFailure failure) {
        GrocyVersion version = failure.version();
        return new GrocyConnectionResult(failure.status(), failure.httpStatus(),
                version == null ? null : version.toString(), null, null, false);
    }
}
