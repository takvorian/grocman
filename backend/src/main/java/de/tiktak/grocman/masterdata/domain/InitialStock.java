package de.tiktak.grocman.masterdata.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * Stock that is booked together with its new product (FM-P-6).
 *
 * @param keyId the key of the booking (FM-BK-4); {@code null}: the shipped "initial stock"
 * @param occurredAt {@code null}: now
 * @param client how the caller names itself ({@link de.tiktak.grocman.common.api.ClientHeader})
 * @param lines none: the request says how to book, but not what
 * @param useDefaults what a line leaves out gets the proposal of a purchase
 */
public record InitialStock(InitialStockType type, @Nullable Long keyId, @Nullable Instant occurredAt,
        @Nullable String note, @Nullable String client, List<Line> lines, boolean useDefaults) {

    /** Fields of the request. */
    public static final String LINES_FIELD = "initialStock";
    public static final String BOOKING_FIELD = "initialStockBooking";

    /**
     * One stock entry.
     *
     * @param barcode the code of a barcode created with the product, whose package counts for the conversion
     * @param amount {@code null} only in a preview
     * @param unit id or abbreviation (API-C-9)
     * @param price of {@code amount}
     */
    public record Line(@Nullable String barcode, @Nullable BigDecimal amount, @Nullable String unit,
            @Nullable Long locationId, @Nullable LocalDate dueDate, @Nullable LocalDate chillFrom,
            @Nullable BigDecimal price,
            @Nullable Long storeId, @Nullable LocalDate purchasedOn, boolean opened, @Nullable Long containerTypeId,
            @Nullable BigDecimal tareWeight, @Nullable String note, boolean freezingConfirmed) {
    }
}
