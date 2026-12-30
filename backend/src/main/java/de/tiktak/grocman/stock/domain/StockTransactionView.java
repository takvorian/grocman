package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.common.domain.BookingType;
import de.tiktak.grocman.key.domain.KeyTag;
import de.tiktak.grocman.masterdata.domain.RecordRef;
import de.tiktak.grocman.masterdata.domain.UnitSummary;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * A transaction with its rows as read (FM-BK-1).
 *
 * @param userName {@code null} when the user no longer exists or the system booked
 */
public record StockTransactionView(long id, BookingType type, @Nullable KeyTag key, Instant occurredAt,
        Instant createdAt, @Nullable Long userId, @Nullable String userName, BookingSource source,
        @Nullable String note, @Nullable BookingReferenceType referenceType, @Nullable Long referenceId,
        @Nullable Long reversesTransactionId, @Nullable Long reversedByTransactionId, List<Row> rows) {

    /**
     * One row.
     *
     * @param amount signed, in {@code unit}
     * @param amountOld what the entry held before the booking; {@code null}: the row created it
     * @param amountNew what it held afterwards; the same as before when it was opened, moved or dated as a whole
     * @param value what the booking added to the value of the entry, negative for what it took
     *     ({@link EntryPrice#valueChange}); {@code null} without a price before or after
     */
    public record Row(long id, long stockEntryId, RecordRef product, boolean entryCreated, BigDecimal amount,
            @Nullable BigDecimal amountOld, BigDecimal amountNew, UnitSummary unit, @Nullable BigDecimal enteredAmount,
            @Nullable UnitSummary enteredUnit, @Nullable BigDecimal pricePerUnit, @Nullable BigDecimal value,
            @Nullable RecordRef locationFrom, RecordRef locationTo, @Nullable StateView stateFrom,
            @Nullable StateView stateTo, @Nullable LocalDate dueDateOld, @Nullable LocalDate dueDateNew,
            @Nullable LocalDate chillFromOld, @Nullable LocalDate chillFromNew,
            @Nullable Boolean openedOld, boolean openedNew) {
    }
}
