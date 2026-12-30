package de.tiktak.grocman.importing.api;

import de.tiktak.grocman.importing.domain.GrocyConnectionStatus;
import java.time.LocalDate;
import org.jspecify.annotations.Nullable;

/**
 * Result of the connection check (W26.2).
 *
 * @param httpStatus the status Grocy, or what answered in its place, sent when it was no success
 * @param version also when it is not supported, as far as it can be read
 * @param timeZone in which Grocy writes its times
 * @param newerThanTested GrocMan was not tested with this version, but reads it
 */
public record GrocyConnectionResponse(GrocyConnectionStatus status, @Nullable Integer httpStatus,
        @Nullable String version, @Nullable LocalDate releaseDate, @Nullable String timeZone,
        boolean newerThanTested) {
}
