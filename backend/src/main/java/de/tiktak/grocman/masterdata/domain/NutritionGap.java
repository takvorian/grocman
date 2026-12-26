package de.tiktak.grocman.masterdata.domain;

/**
 * Why the nutrition values of an amount cannot be computed (FM-NU-5); label {@code common.enum.NutritionGap.<VALUE>}.
 */
public enum NutritionGap {

    /** The product has no nutrition table. */
    NO_NUTRITION_TABLE,
    /** No chain of conversions leads from the unit of the amount to the reference unit (FM-U-4). */
    NO_CONVERSION,
    /** A value for the amount is too large to be expressed. */
    OUT_OF_RANGE
}
