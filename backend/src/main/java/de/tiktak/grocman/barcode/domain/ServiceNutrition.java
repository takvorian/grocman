package de.tiktak.grocman.barcode.domain;

import de.tiktak.grocman.masterdata.domain.NutritionValues;
import org.jspecify.annotations.Nullable;

/**
 * Nutrition values as a service states them (FM-NU-1, FM-NU-2), for {@value #REFERENCE_AMOUNT} g or ml.
 *
 * @param perMillilitres offered for 100 ml instead of 100 g
 * @param stated what the service itself says; {@code null} when it does not say it
 */
public record ServiceNutrition(boolean perMillilitres, @Nullable StatedReference stated,
        NutritionValues values) {

    public static final int REFERENCE_AMOUNT = 100;
}
