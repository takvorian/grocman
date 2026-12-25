package de.tiktak.grocman.masterdata.api;

import de.tiktak.grocman.common.validation.Factor;
import de.tiktak.grocman.masterdata.domain.ShelfLife;
import de.tiktak.grocman.masterdata.domain.TransitionDueMode;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import java.math.BigDecimal;
import org.jspecify.annotations.Nullable;

/**
 * Body of {@code POST /api/v1/product-transitions} (FM-ST-1, W09.2).
 *
 * @param fromStateId the state before; absent: fresh
 * @param targetLocationId where the stock goes; absent: it stays where it is
 */
public record TransitionCreateRequest(
        @NotNull Long productId, @NotNull Long actionId,
        @Schema(description = "State before the action; absent: fresh.") @Nullable Long fromStateId,
        @NotNull Long toStateId, @NotNull TransitionDueMode dueMode,
        @Schema(description = TransitionCreateRequest.DUE_DAYS_RULE)
        @Nullable @PositiveOrZero @Max(ShelfLife.MAX_DAYS) Integer dueDays,
        @Schema(description = "Where the stock goes; absent: it stays.") @Nullable Long targetLocationId,
        @Schema(description = "Amount after the action per amount before; absent: 1.")
        @Nullable @Positive @Factor BigDecimal yieldFactor) {

    static final String DUE_DAYS_RULE = "Days from the day of the action; required for REPLACE and EARLIEST, absent "
            + "for KEEP.";
}
