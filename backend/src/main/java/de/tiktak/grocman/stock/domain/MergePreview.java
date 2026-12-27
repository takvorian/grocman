package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.key.domain.KeyTag;
import de.tiktak.grocman.masterdata.domain.RecordRef;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import org.jspecify.annotations.Nullable;

/**
 * Entries poured together as they would be booked (FM-BK-14).
 *
 * @param key the key asked for, else the default key (FM-BK-4)
 * @param keyRequired the booking is refused without a key
 * @param targetEntryId the entry asked for, else the one with the largest amount
 * @param dueDateEarliest what the rule {@code EARLIEST} gives; {@code null}: no entry has a due date
 * @param dueDateLatest what the rule {@code LATEST} gives
 * @param result what the target is afterwards
 */
public record MergePreview(Instant occurredAt, @Nullable KeyTag key, boolean keyRequired, RecordRef product,
        @Nullable StateView state, long targetEntryId, @Nullable LocalDate dueDateEarliest,
        @Nullable LocalDate dueDateLatest, Result result) {

    /**
     * @param pricePerUnit of one stock unit, rounded for display
     * @param priceMissing it has no price because some, but not all, of the entries have none
     * @param freezing some of it gets into a freezer
     * @param thawing some of it comes out of one
     * @param notFreezable the product is not meant for the freezer it gets into: the booking needs the confirmation
     */
    public record Result(StockAmount amount, RecordRef location, @Nullable LocalDate dueDate,
            @Nullable LocalDate chillFrom, @Nullable LocalDate purchasedOn, @Nullable BigDecimal pricePerUnit,
            @Nullable BigDecimal value, boolean priceMissing, @Nullable RecordRef store,
            @Nullable Long productBarcodeId, boolean opened, @Nullable LocalDate openedOn,
            @Nullable LocalDate frozenOn, @Nullable RecordRef containerType, @Nullable BigDecimal tareWeight,
            @Nullable String note, boolean freezing, boolean thawing, boolean notFreezable) {
    }
}
