package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.key.domain.KeyTag;
import de.tiktak.grocman.masterdata.domain.RecordRef;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * A common change of several stock entries as it would be made (W06.6).
 *
 * @param transfer {@code null}: nothing is moved
 * @param correction {@code null}: no date is set right
 */
public record StockEntryEditsPreview(Instant occurredAt, @Nullable Booking transfer, @Nullable Booking correction,
        List<Entry> entries) {

    /**
     * A transaction that would be booked.
     *
     * @param key the key asked for, else the default key (FM-BK-4)
     * @param keyRequired it is refused without a key
     */
    public record Booking(@Nullable KeyTag key, boolean keyRequired) {

        static Booking of(PreviewHead head) {
            return new Booking(head.key(), head.keyRequired());
        }
    }

    /**
     * One entry before and after.
     *
     * @param transferred it has a row in the transfer
     * @param corrected it has a row in the correction
     * @param notFreezable the product is not meant for the freezer it gets into: the request needs the confirmation
     */
    public record Entry(long stockEntryId, RecordRef product, boolean transferred, boolean corrected,
            RecordRef locationFrom, RecordRef location, @Nullable LocalDate dueDateOld, @Nullable LocalDate dueDate,
            @Nullable LocalDate chillFromOld, @Nullable LocalDate chillFrom, @Nullable LocalDate frozenOn,
            @Nullable RecordRef containerType, @Nullable BigDecimal tareWeight, @Nullable String note,
            boolean freezing, boolean thawing, boolean notFreezable) {
    }
}
