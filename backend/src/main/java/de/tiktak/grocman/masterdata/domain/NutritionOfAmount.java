package de.tiktak.grocman.masterdata.domain;

/**
 * The nutrition values of an amount, or why they cannot be computed (FM-NU-5): never an exception, never an estimate.
 */
public sealed interface NutritionOfAmount {

    /**
     * The values for the whole amount, each rounded once, half up, to {@value UnitConverter#AMOUNT_SCALE} decimal
     * places. A value unknown in the table stays unknown ({@code null}, FM-NU-1).
     */
    record Computed(NutritionValues values) implements NutritionOfAmount {
    }

    record NotComputable(NutritionGap reason) implements NutritionOfAmount {
    }
}
