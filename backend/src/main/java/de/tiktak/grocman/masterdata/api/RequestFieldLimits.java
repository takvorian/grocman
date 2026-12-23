package de.tiktak.grocman.masterdata.api;

import de.tiktak.grocman.common.error.BindingViolations;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.masterdata.domain.ProductFieldLimits;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;
import org.springframework.validation.MapBindingResult;
import org.springframework.validation.SmartValidator;

/**
 * The limits {@link ProductUpdateRequest} and {@link NutritionRequest} declare, applied to a single value: the CSV
 * import (W06.5) refuses exactly what a request would.
 */
@Component
class RequestFieldLimits implements ProductFieldLimits {

    private static final String NUTRITION_PREFIX = "nutrition.";
    private static final String CELL = "cell";

    private final SmartValidator validator;

    RequestFieldLimits(SmartValidator validator) {
        this.validator = validator;
    }

    @Override
    public List<FieldViolation> violations(String field, @Nullable Object value) {
        MapBindingResult errors = new MapBindingResult(Map.of(), CELL);
        if (field.startsWith(NUTRITION_PREFIX)) {
            validator.validateValue(NutritionRequest.class, field.substring(NUTRITION_PREFIX.length()), value, errors);
        } else {
            validator.validateValue(ProductUpdateRequest.class, field, value, errors);
        }
        return BindingViolations.of("", errors).stream()
                .map(violation -> new FieldViolation(field, violation.code(), violation.args())).toList();
    }
}
