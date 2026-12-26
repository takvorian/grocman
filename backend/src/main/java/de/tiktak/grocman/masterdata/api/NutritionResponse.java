package de.tiktak.grocman.masterdata.api;

import de.tiktak.grocman.common.api.UnitRef;
import java.math.BigDecimal;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * The nutrition table of a product (FM-NU-1, FM-NU-2): energy in kcal and kJ, everything else in grams, for the
 * reference amount. An absent value is unknown, not 0.
 *
 * @param energyKj calculated from {@code energyKcal} (1 kcal = 4.184 kJ), rounded to whole kJ
 * @param warnings implausible values (FM-NU-4), empty when there are none; absent in lists, where they are not checked
 */
public record NutritionResponse(BigDecimal refAmount, UnitRef refUnit, @Nullable BigDecimal energyKcal,
        @Nullable BigDecimal energyKj,
        @Nullable BigDecimal fat,
        @Nullable BigDecimal saturatedFat,
        @Nullable BigDecimal carbohydrates,
        @Nullable BigDecimal sugar,
        @Nullable BigDecimal fibre,
        @Nullable BigDecimal protein,
        @Nullable BigDecimal salt,
        @Nullable List<NutritionWarningResponse> warnings) {
}
