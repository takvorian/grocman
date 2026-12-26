package de.tiktak.grocman.masterdata.api;

import de.tiktak.grocman.common.validation.Factor;
import de.tiktak.grocman.common.validation.StorableText;
import de.tiktak.grocman.masterdata.domain.UnitConversion;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import org.jspecify.annotations.Nullable;

/**
 * Body of {@code POST /api/v1/unit-conversions} (W04.3, W07.2, W07.3): 1 {@code fromUnitId} = {@code factor} ×
 * {@code toUnitId}, valid in both directions (FM-U-2).
 *
 * @param productId the product the conversion is for; absent: a global conversion (FM-U-1)
 * @param toUnitId another unit than {@code fromUnitId}
 * @param factor greater than 0, at most 12 digits before and 6 after the decimal point
 */
public record ConversionCreateRequest(@Nullable Long productId, @NotNull Long fromUnitId, @NotNull Long toUnitId,
        @NotNull @Positive @Factor BigDecimal factor,
        @Nullable @Size(max = UnitConversion.NOTE_MAX_LENGTH) @StorableText String note) {
}
