package de.tiktak.grocman.masterdata.api;

import de.tiktak.grocman.common.validation.StorableText;
import de.tiktak.grocman.masterdata.domain.InitialStockType;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

/** How the initial stock of a new product is booked (FM-P-6); without {@code initialStock} it has no effect. */
public record InitialStockBookingRequest(
        @Schema(description = "Absent: INVENTORY.") @Nullable InitialStockType type,
        @Schema(description = "The key (FM-BK-4). Absent: the shipped key 'initial stock' of the booking type, "
                + "whatever it is called now; if it is inactive or deleted, none, or REQUIRED when the key "
                + "type is required.")
        @Nullable Long keyId,
        @Schema(description = "Absent: now. Up to 5 minutes ahead counts as now, later is DATE_IN_FUTURE.")
        @Nullable Instant occurredAt,
        @Nullable @Size(max = InitialStockLineRequest.NOTE_MAX_LENGTH) @StorableText String note,
        @Schema(description = "Absent or true: what a line leaves out gets its proposal. false: it stays empty. Apart "
                + "from useDefaults of the product.")
        @Nullable Boolean useDefaults) {
}
