package de.tiktak.grocman.masterdata.api;

import de.tiktak.grocman.common.api.Patch;
import de.tiktak.grocman.common.validation.Amount;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import java.math.BigDecimal;

/**
 * Changed nutrition values of a product (FM-NU-3: columns of bulk editing). A product without nutrition table gets one
 * with the values given.
 *
 * @param refAmount {@code null}: 100
 * @param refUnitId {@code null}: the default unit, as in {@link NutritionRequest}
 */
public record NutritionPatchRequest(Patch<@Positive @Amount BigDecimal> refAmount, Patch<Long> refUnitId,
        Patch<@PositiveOrZero @Amount BigDecimal> energyKcal,
        Patch<@PositiveOrZero @Amount BigDecimal> fat,
        Patch<@PositiveOrZero @Amount BigDecimal> saturatedFat,
        Patch<@PositiveOrZero @Amount BigDecimal> carbohydrates,
        Patch<@PositiveOrZero @Amount BigDecimal> sugar,
        Patch<@PositiveOrZero @Amount BigDecimal> fibre,
        Patch<@PositiveOrZero @Amount BigDecimal> protein,
        Patch<@PositiveOrZero @Amount BigDecimal> salt) {
}
