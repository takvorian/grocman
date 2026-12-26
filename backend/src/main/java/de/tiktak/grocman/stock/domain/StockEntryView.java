package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.masterdata.domain.RecordRef;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import org.jspecify.annotations.Nullable;

/**
 * A stock entry as read (FM-S-1).
 *
 * @param state {@code null}: fresh
 * @param pricePerUnit of one stock unit, rounded for display
 * @param value of the whole amount, rounded once ({@link EntryPrice})
 */
public record StockEntryView(long id, long version, RecordRef product, @Nullable StateView state, StockAmount amount,
        RecordRef location, @Nullable LocalDate dueDate, @Nullable LocalDate chillFrom,
        @Nullable LocalDate purchasedOn, @Nullable BigDecimal pricePerUnit, @Nullable BigDecimal value,
        @Nullable RecordRef store, @Nullable Long productBarcodeId, boolean opened, @Nullable LocalDate openedOn,
        @Nullable LocalDate frozenOn, @Nullable RecordRef containerType, @Nullable BigDecimal tareWeight,
        @Nullable String note, @Nullable Instant closedAt, @Nullable String externalRef, Instant createdAt) {
}
