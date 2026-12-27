package de.tiktak.grocman.stock.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * A purchase as requested (FM-BK-7).
 *
 * @param useDefaults what a line leaves out gets its proposal; {@code false}: it stays empty
 */
public record PurchaseDraft(BookingHead head, List<Line> lines, boolean useDefaults) {

    /**
     * One new stock entry.
     *
     * @param unit id or abbreviation (API-C-9)
     * @param price of {@code amount}
     * @param freezingConfirmed the product goes into a freezer although it is not meant for one (FM-BK-12)
     */
    public record Line(long productId, @Nullable Long productBarcodeId, @Nullable BigDecimal amount,
            @Nullable String unit, @Nullable Long locationId, @Nullable LocalDate dueDate,
            @Nullable LocalDate chillFrom, @Nullable BigDecimal price, @Nullable Long storeId,
            @Nullable LocalDate purchasedOn, boolean opened, @Nullable Long containerTypeId,
            @Nullable BigDecimal tareWeight, @Nullable String note, boolean freezingConfirmed) {
    }
}
