package de.tiktak.grocman.masterdata.domain;

/** Why the nutrition values of an amount cannot be computed (FM-NU-5); label {@code common.enum.NutritionGap.<VALUE>}. */
public enum NutritionGap {

    /** The product has no nutrition table. */
    NO_NUTRITION_TABLE,
    /** No chain of conversions leads from the unit of the amount to the reference unit (FM-U-4). */
    NO_CONVERSION,
    /** The amount or a value is too large, or the amount too small, to be expressed as an amount. */
    OUT_OF_RANGE
}
