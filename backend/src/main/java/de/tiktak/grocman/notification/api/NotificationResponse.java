package de.tiktak.grocman.notification.api;

import de.tiktak.grocman.common.api.Ref;
import de.tiktak.grocman.common.api.UnitRef;
import de.tiktak.grocman.masterdata.domain.DueType;
import de.tiktak.grocman.notification.domain.NotificationType;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import org.jspecify.annotations.Nullable;

/** A notification (FM-N) with what it is about, as that is now. */
public record NotificationResponse(Long id, NotificationType type, Instant createdAt,
        @Schema(description = "Absent: it is open.") @Nullable Instant resolvedAt,
        @Schema(description = "Whether the signed-in user has read it.") Boolean read,
        @Schema(description = "Absent only for a resolved one: the product has been deleted.") @Nullable Ref product,
        @Schema(description = "The stock entry it is about. Absent: it is about the product as a whole, or it is "
                + "resolved and the entry does not exist any more.")
        @Nullable NotifiedStockEntry stockEntry,
        @Schema(description = "Only for BELOW_MIN, and only while the stock is below the minimum.")
        @Nullable NotifiedMinimumStock minimumStock,
        @Schema(description = "Only for an open TO_CHILL (FM-CH-4): where to move the entry with POST "
                + "/stock/transfers, the consume location of the product if it is active and cools. Absent: let the "
                + "user choose a location.") @Nullable Ref targetLocation) {

    /** The entry with what a booking of it needs; all of it as it is now, not as it was when reported. */
    public record NotifiedStockEntry(Long id, Long version,
            @Schema(description = "In the stock unit of the product; 0 for an entry used up.") BigDecimal amount,
            UnitRef unit, Ref location, @Schema(description = "Absent: never expires.") @Nullable LocalDate dueDate,
            @Schema(description = "What the due date means.") DueType dueType,
            @Nullable LocalDate chillFrom,
            @Schema(description = "When it was used up. Absent: it is in stock.") @Nullable Instant closedAt) {
    }

    /** All amounts in the stock unit of the product; see the minimum stock of the stock overview. */
    public record NotifiedMinimumStock(BigDecimal amount, BigDecimal available, BigDecimal missing, UnitRef unit,
            @Schema(description = "There is stock of a child product that does not convert and is not counted.")
            Boolean incomplete) {
    }
}
