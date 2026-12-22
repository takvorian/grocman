package de.tiktak.grocman.masterdata.api;

import de.tiktak.grocman.masterdata.domain.NutritionWarning;

/**
 * An implausible nutrition value (FM-NU-4): saved all the same, because labels are rounded.
 *
 * @param field the property it belongs to, e.g. {@code nutrition.sugar}
 * @param code what is implausible; text {@code common.enum.NutritionWarning.<CODE>}
 */
public record NutritionWarningResponse(String field, NutritionWarning code) {
}
