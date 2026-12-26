package de.tiktak.grocman.masterdata.api;

import de.tiktak.grocman.common.api.UnitRef;
import de.tiktak.grocman.masterdata.domain.NutritionGap;
import de.tiktak.grocman.masterdata.domain.NutritionOfAmount;
import de.tiktak.grocman.masterdata.domain.NutritionValues;
import de.tiktak.grocman.masterdata.domain.UnitSummary;
import java.math.BigDecimal;
import org.springframework.stereotype.Component;

/** Maps the nutrition values of amounts. */
@Component
public class NutritionMapper {

    private final UnitMapper units;

    public NutritionMapper(UnitMapper units) {
        this.units = units;
    }

    public NutritionOfAmountResponse toResponse(BigDecimal amount, UnitSummary unit, NutritionOfAmount nutrition) {
        return switch (nutrition) {
            case NutritionOfAmount.Computed computed -> computed(amount, units.toRef(unit), computed.values());
            case NutritionOfAmount.NotComputable gap -> notComputable(amount, units.toRef(unit), gap.reason());
        };
    }

    private static NutritionOfAmountResponse computed(BigDecimal amount, UnitRef unit, NutritionValues values) {
        return new NutritionOfAmountResponse(amount, unit, true, null, values.energyKcal(), values.energyKj(),
                values.fat(), values.saturatedFat(), values.carbohydrates(), values.sugar(), values.fibre(),
                values.protein(), values.salt());
    }

    private static NutritionOfAmountResponse notComputable(BigDecimal amount, UnitRef unit, NutritionGap reason) {
        return new NutritionOfAmountResponse(amount, unit, false, reason, null, null, null, null, null, null, null,
                null, null);
    }
}
