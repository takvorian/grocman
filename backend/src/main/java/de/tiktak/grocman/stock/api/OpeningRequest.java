package de.tiktak.grocman.stock.api;

import de.tiktak.grocman.common.validation.Amount;
import de.tiktak.grocman.common.validation.StorableText;
import de.tiktak.grocman.stock.domain.StockTransaction;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import org.jspecify.annotations.Nullable;

/**
 * Body of {@code POST /api/v1/stock/openings} (FM-BK-10).
 *
 * @param keyId the key (FM-BK-4); required when the key type of openings is
 * @param note of the transaction
 */
public record OpeningRequest(
        @NotNull Long stockEntryId,
        @Schema(description = StockApi.WHOLE_AMOUNT) @Nullable @Positive @Amount BigDecimal amount,
        @Schema(description = StockApi.UNIT_RULE)
        @Nullable @Size(max = PurchaseLineRequest.UNIT_MAX_LENGTH) String unit,
        @Schema(description = "Where the opened part goes; absent: as move says. INVALID together with move=false.")
        @Nullable Long locationId,
        @Schema(description = "false: it stays where it is. true: it goes to the consume location of the product "
                + "(REQUIRED on locationId when it has none that is active). Absent: true if the product is moved when "
                + "opened (moveOnOpen) and has such a location.")
        @Nullable Boolean move,
        @Schema(description = "Proposal: the earlier of the present due date and the day of the booking + "
                + "dueDaysAfterOpen, and where it leaves a freezer also + dueDaysAfterThawing. In a freezer opening "
                + "changes nothing: the present due date, or as for a transfer where it is moved into one.")
        @Nullable LocalDate dueDate,
        @Schema(description = StockApi.FREEZER_RULE) @Nullable Boolean confirmNotFreezable,
        @Nullable Long keyId,
        @Schema(description = StockApi.OCCURRED_AT_RULE)
        @Nullable Instant occurredAt,
        @Nullable @Size(max = StockTransaction.NOTE_MAX_LENGTH) @StorableText String note,
        @Schema(description = "Absent or true: due date and location that are left out get the proposals "
                + "the preview shows. false: they stay as they are, for a form that has shown the proposals already.")
        @Nullable Boolean useDefaults) {
}
