package de.tiktak.grocman.masterdata.domain;

import java.math.BigDecimal;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * The nutrition table of a product (FM-NU-1, FM-NU-2).
 *
 * @param warnings implausible values (FM-NU-4); {@code null} in lists, where they are not checked
 */
public record NutritionView(BigDecimal refAmount, UnitSummary refUnit, NutritionValues values,
        @Nullable Set<NutritionWarning> warnings) {

    public NutritionView {
        warnings = warnings == null ? null : Set.copyOf(warnings);
    }
}
