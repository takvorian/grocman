package de.tiktak.grocman.common.validation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Text that every database can store: no NUL character and no unpaired surrogate (PostgreSQL rejects NUL, a lone
 * surrogate is silently corrupted). Field code {@code STORABLE_TEXT}. The minimum for every free text of a request;
 * names go through {@code UniqueNames.requireValidName}, which is stricter. {@code null} is valid.
 */
@Documented
@Constraint(validatedBy = StorableTextValidator.class)
@Target({ElementType.FIELD, ElementType.METHOD, ElementType.PARAMETER, ElementType.TYPE_USE})
@Retention(RetentionPolicy.RUNTIME)
public @interface StorableText {

    String message() default "{de.tiktak.grocman.common.validation.StorableText.message}";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
