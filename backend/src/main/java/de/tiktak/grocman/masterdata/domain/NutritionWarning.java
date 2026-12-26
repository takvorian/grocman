package de.tiktak.grocman.masterdata.domain;

/**
 * An implausible nutrition value (FM-NU-4): shown, never refused, because labels are rounded; label
 * {@code common.enum.NutritionWarning.<VALUE>}.
 */
public enum NutritionWarning {

    /** More saturated fat than fat. */
    SATURATED_FAT_EXCEEDS_FAT("saturatedFat"),
    /** More sugar than carbohydrates. */
    SUGAR_EXCEEDS_CARBOHYDRATES("sugar"),
    /** Fat, carbohydrates, fibre, protein and salt together weigh more than the reference amount. */
    SUM_EXCEEDS_REFERENCE("refAmount");

    private final String field;

    NutritionWarning(String field) {
        this.field = field;
    }

    /** The property of {@code nutrition} it belongs to. */
    public String field() {
        return field;
    }
}
