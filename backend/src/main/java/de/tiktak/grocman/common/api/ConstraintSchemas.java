package de.tiktak.grocman.common.api;

import io.swagger.v3.core.jackson.ModelResolver;
import io.swagger.v3.core.util.Json;
import io.swagger.v3.oas.models.media.Schema;
import java.lang.annotation.Annotation;

/**
 * Applies bean-validation annotations to a schema exactly as swagger-core does for a plain property ({@code @Size} as
 * {@code minLength}/{@code maxLength} or {@code minItems}/{@code maxItems}, {@code @Pattern}, {@code @Email} as format,
 * {@code @Min}, {@code @Max}, {@code @DecimalMin}, {@code @DecimalMax}, …). Used for the constraints on the value type
 * of a {@link Patch}, which swagger-core does not see. Extends {@link ModelResolver} only to reach its mapping.
 */
final class ConstraintSchemas extends ModelResolver {

    ConstraintSchemas() {
        super(Json.mapper());
    }

    /** Adds the constraints among {@code annotations} to {@code property}; never marks it required in {@code parent}. */
    void apply(Schema<?> property, Annotation[] annotations, Schema<?> parent) {
        applyBeanValidatorAnnotations(property, annotations, parent, false);
    }
}
