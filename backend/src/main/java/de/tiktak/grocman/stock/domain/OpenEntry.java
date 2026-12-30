package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.masterdata.domain.LocationType;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.jspecify.annotations.Nullable;

/**
 * What the overview filters, sorts and sums by of an entry in stock, read without loading the entry (Q-NF-1).
 *
 * @param stateId {@code null}: fresh
 * @param locationKey comparison key of the name of the location
 * @param pricePerUnit as stored ({@link EntryPrice})
 */
public record OpenEntry(long id, long productId, @Nullable Long stateId, long locationId, LocationType locationType,
        String locationKey, @Nullable Long storeId, BigDecimal amount, @Nullable LocalDate dueDate,
        @Nullable LocalDate chillFrom, boolean opened, @Nullable BigDecimal pricePerUnit,
        @Nullable Long productBarcodeId) {
}
