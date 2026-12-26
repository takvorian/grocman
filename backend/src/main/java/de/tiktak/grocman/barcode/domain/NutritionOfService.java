package de.tiktak.grocman.barcode.domain;

import de.tiktak.grocman.masterdata.domain.NutritionValues;
import java.math.BigDecimal;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;

/** What reading nutrition values has in common for all services (FM-NU-1, FM-NU-3). */
final class NutritionOfService {

    private NutritionOfService() {
    }

    /** D34 (e): the kcal stated, else those of the kJ. */
    static @Nullable BigDecimal kcal(@Nullable BigDecimal kcal, @Nullable BigDecimal kilojoules) {
        return kcal != null || kilojoules == null ? kcal : NutritionValues.kcalOfKj(kilojoules);
    }

    /** Empty when not a single value is known. */
    static Optional<ServiceNutrition> of(boolean perMillilitres, @Nullable StatedReference stated,
            NutritionValues values) {
        boolean known = Stream.of(values.energyKcal(), values.fat(), values.saturatedFat(), values.carbohydrates(),
                values.sugar(), values.fibre(), values.protein(), values.salt()).anyMatch(Objects::nonNull);
        return known ? Optional.of(new ServiceNutrition(perMillilitres, stated, values)) : Optional.empty();
    }
}
