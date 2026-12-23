package de.tiktak.grocman.barcode.api;

import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import org.jspecify.annotations.Nullable;

/** Nutrition values as the package states them (FM-NU-1): energy in kcal, everything else in grams; absent: unknown. */
public record SuggestedNutritionResponse(
        @Schema(description = "The amount the values are for, 100 g or 100 ml; the user can change it.")
        SuggestedAmountResponse reference,
        @Nullable BigDecimal energyKcal, @Nullable BigDecimal fat, @Nullable BigDecimal saturatedFat,
        @Nullable BigDecimal carbohydrates, @Nullable BigDecimal sugar, @Nullable BigDecimal fibre,
        @Nullable BigDecimal protein, @Nullable BigDecimal salt) {
}
