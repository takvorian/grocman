package de.tiktak.grocman.stock.api;

import de.tiktak.grocman.common.validation.Amount;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import org.jspecify.annotations.Nullable;

/** A stock entry or a part of it that has spoiled (FM-BK-9). */
public record SpoilageLineRequest(
        @NotNull Long stockEntryId,
        @Schema(description = "Together with unit; both absent: the whole entry.")
        @Nullable @Positive @Amount BigDecimal amount,
        @Schema(description = WithdrawalApi.UNIT_RULE)
        @Nullable @Size(max = PurchaseLineRequest.UNIT_MAX_LENGTH) String unit) {
}
