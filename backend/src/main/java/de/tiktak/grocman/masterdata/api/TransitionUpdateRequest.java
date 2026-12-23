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
 * Body of {@code PUT /api/v1/product-transitions/{id}}: replaces every field; the product stays.
 *
 * @param fromStateId the state before; absent: fresh
 * @param targetLocationId where the stock goes; absent: it stays where it is
 * @param version the version read; alternatively as {@code If-Match} header (API-C-6)
 */
public record TransitionUpdateRequest(
        @NotNull Long actionId,
        @Schema(description = "State before the action; absent: fresh.") @Nullable Long fromStateId,
        @NotNull Long toStateId, @NotNull TransitionDueMode dueMode,
        @Schema(description = TransitionCreateRequest.DUE_DAYS_RULE)
        @Nullable @PositiveOrZero @Max(ShelfLife.MAX_DAYS) Integer dueDays,
        @Schema(description = "Where the stock goes; absent: it stays.") @Nullable Long targetLocationId,
        @NotNull @Positive @Factor BigDecimal yieldFactor, @Nullable Long version) {
}
