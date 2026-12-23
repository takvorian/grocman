package de.tiktak.grocman.barcode.domain;

import de.tiktak.grocman.masterdata.domain.NutritionValues;

/**
 * Nutrition values as a service states them (FM-NU-1, FM-NU-2), for {@value #REFERENCE_AMOUNT} g or ml.
 *
 * @param perMillilitres for 100 ml instead of 100 g
 */
public record ServiceNutrition(boolean perMillilitres, NutritionValues values) {

    public static final int REFERENCE_AMOUNT = 100;
}
