package de.tiktak.grocman.masterdata.api;

import de.tiktak.grocman.common.api.UnitRef;
import de.tiktak.grocman.masterdata.domain.NutritionGap;
import java.math.BigDecimal;
import org.jspecify.annotations.Nullable;

/**
 * The nutrition values of an amount of a product (FM-NU-5): energy in kcal and kJ, everything else in grams, for the
 * whole amount, rounded half up to four decimal places. An absent value is unknown, not 0.
 *
 * @param amount the amount asked for, in {@code unit}
 * @param computable {@code false}: every value is absent, and {@code reason} says why; never an estimate
 * @param reason absent when {@code computable}
 * @param energyKj calculated from {@code energyKcal} (1 kcal = 4.184 kJ), rounded to whole kJ
 */
public record NutritionOfAmountResponse(BigDecimal amount, UnitRef unit, Boolean computable,
        @Nullable NutritionGap reason,
        @Nullable BigDecimal energyKcal,
        @Nullable BigDecimal energyKj,
        @Nullable BigDecimal fat,
        @Nullable BigDecimal saturatedFat,
        @Nullable BigDecimal carbohydrates,
        @Nullable BigDecimal sugar,
        @Nullable BigDecimal fibre,
        @Nullable BigDecimal protein,
        @Nullable BigDecimal salt) {
}
