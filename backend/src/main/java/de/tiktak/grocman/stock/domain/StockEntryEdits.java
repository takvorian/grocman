package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.common.api.Patch;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * Several stock entries changed together (W06.6), as requested.
 *
 * @param head what the transactions say; both have the same time, note and source
 * @param useDefaults a due date that is left out gets the proposal of a transfer (FM-BK-12); {@code false}: it stays
 */
public record StockEntryEdits(Head head, List<Line> lines, boolean useDefaults) {

    /**
     * @param transferKeyId the key of the transfer (FM-BK-4), without meaning when nothing is moved
     * @param correctionKeyId likewise of the correction
     * @param occurredAt {@code null}: now
     */
    public record Head(@Nullable Long transferKeyId, @Nullable Long correctionKeyId, @Nullable Instant occurredAt,
            @Nullable String note, BookingSource source) {

        BookingHead withKey(@Nullable Long keyId, Instant at) {
            return new BookingHead(keyId, at, note, source);
        }

        BookingHead withoutKey() {
            return new BookingHead(null, occurredAt, note, source);
        }
    }

    /**
     * The changes of one entry; absent = unchanged.
     *
     * @param version the version the user has seen
     * @param locationId {@code null}: it stays where it is
     * @param freezingConfirmed the product goes into a freezer although it is not meant for one (FM-BK-12)
     * @param details what changes without a booking
     */
    public record Line(long stockEntryId, long version, Patch<LocalDate> dueDate, Patch<LocalDate> chillFrom,
            @Nullable Long locationId, boolean freezingConfirmed, StockEntryChanges details) {
    }
}
