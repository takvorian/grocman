package de.tiktak.grocman.common.validation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;
import jakarta.validation.ReportAsSingleViolation;
import jakarta.validation.constraints.Digits;
import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Value fits the column type of amounts, {@code DECIMAL(15,4)}: at most 11 digits before and 4 after the decimal point.
 * Too many digits are rejected (field code {@code AMOUNT}), never rounded. Put it on every
 * {@code BigDecimal} of a request that is stored as amount.
 */
@Documented
@Digits(integer = 11, fraction = 4)
@Constraint(validatedBy = {})
@ReportAsSingleViolation
@Target({ElementType.FIELD, ElementType.METHOD, ElementType.PARAMETER, ElementType.TYPE_USE})
@Retention(RetentionPolicy.RUNTIME)
public @interface Amount {

    String message() default "{jakarta.validation.constraints.Digits.message}";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
