package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.masterdata.domain.UnitSummary;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.jspecify.annotations.Nullable;

/**
 * A stock entry an import has created, as it is now (FM-IMP-3).
 *
 * @param unit stock unit of its product
 * @param bookedOn something was booked on it in GrocMan since and still counts: no import touches it any more
 * @param lastSynced what an import has last made of its amount; only for an entry that was booked on
 */
public record KnownStock(long id, long productId, String productName, UnitSummary unit, BigDecimal amount,
        boolean closed, boolean bookedOn, @Nullable SyncedAmount lastSynced, long locationId,
        @Nullable LocalDate dueDate, boolean opened, @Nullable LocalDate openedOn, @Nullable LocalDate purchasedOn,
        @Nullable BigDecimal pricePerUnit, @Nullable Long storeId, @Nullable String note) {

    /** In stock and still what the import made of it. */
    public boolean isUntouched() {
        return !closed && !bookedOn;
    }
}
