package de.tiktak.grocman.stock.api;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * A line gives each of its records once (API-SCRIPT-2): by id or by name. Violations are reported at the property
 * concerned with the code of the rule: {@code NOT_NULL} on {@code productId} without a product, {@code NOT_APPLICABLE}
 * on a name beside what it replaces, {@code REQUIRED} on a blank name. A line that names a stock entry is not judged:
 * its records are those of the entry.
 */
@Documented
@Constraint(validatedBy = RecordsGivenOnceValidator.class)
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@interface RecordsGivenOnce {

    String message() default "{de.tiktak.grocman.stock.api.RecordsGivenOnce.message}";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
