package de.tiktak.grocman.masterdata.api;

import de.tiktak.grocman.common.validation.Amount;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import java.math.BigDecimal;
import org.jspecify.annotations.Nullable;

/**
 * The nutrition table of a product (FM-NU-1, FM-NU-2): energy in kcal, everything else in grams, for the reference
 * amount. An absent value is unknown, not 0.
 *
 * @param refAmount the amount the values are for; absent = 100
 * @param refUnitId its unit, any unit; absent = gram, for a product with a volume unit as stock unit millilitre;
 *     required ({@code NOT_NULL}) when that unit was deleted or deactivated
 */
public record NutritionRequest(@Nullable @Positive @Amount BigDecimal refAmount, @Nullable Long refUnitId,
        @Nullable @PositiveOrZero @Amount BigDecimal energyKcal,
        @Nullable @PositiveOrZero @Amount BigDecimal fat,
        @Nullable @PositiveOrZero @Amount BigDecimal saturatedFat,
        @Nullable @PositiveOrZero @Amount BigDecimal carbohydrates,
        @Nullable @PositiveOrZero @Amount BigDecimal sugar,
        @Nullable @PositiveOrZero @Amount BigDecimal fibre,
        @Nullable @PositiveOrZero @Amount BigDecimal protein,
        @Nullable @PositiveOrZero @Amount BigDecimal salt) {
}
