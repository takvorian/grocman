package de.tiktak.grocman.masterdata.api;

import de.tiktak.grocman.common.api.NameLength;
import de.tiktak.grocman.common.validation.Amount;
import de.tiktak.grocman.common.validation.StorableText;
import de.tiktak.grocman.masterdata.domain.ContainerType;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import org.jspecify.annotations.Nullable;

/**
 * Body of {@code POST /api/v1/container-types} (W08.4): added at the end of the order.
 *
 * @param name unique ignoring case and accents, at most 100 characters
 * @param tareWeight empty weight in grams, not negative
 * @param capacityAmount optional capacity, greater than 0; given exactly when {@code capacityUnitId} is
 */
public record ContainerTypeCreateRequest(
        @Schema(maxLength = ContainerType.NAME_MAX_LENGTH, description = NameLength.RULE)
        @NotNull String name,
        @NotNull @PositiveOrZero @Amount BigDecimal tareWeight,
        @Nullable @Positive @Amount BigDecimal capacityAmount, @Nullable Long capacityUnitId,
        @Nullable @Size(max = ContainerType.NOTE_MAX_LENGTH) @StorableText String note, @NotNull Boolean active) {
}
