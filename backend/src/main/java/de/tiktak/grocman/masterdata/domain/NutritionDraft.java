package de.tiktak.grocman.masterdata.domain;

import java.math.BigDecimal;
import org.jspecify.annotations.Nullable;

/**
 * The nutrition table of a product as entered (FM-NU-1, FM-NU-2).
 *
 * @param refAmount amount the values are for; {@code null} = {@link ProductDefaults#NUTRITION_REF_AMOUNT}
 * @param refUnitId its unit; {@code null} = gram, for a product counted in a volume unit millilitre
 */
public record NutritionDraft(@Nullable BigDecimal refAmount, @Nullable Long refUnitId, NutritionValues values) {
}
