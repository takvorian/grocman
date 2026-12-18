package de.tiktak.grocman.common.validation;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

/** Checks {@link StorableText}. */
public class StorableTextValidator implements ConstraintValidator<StorableText, CharSequence> {

    private static final char NUL = '\u0000';

    @Override
    public boolean isValid(CharSequence value, ConstraintValidatorContext context) {
        return value == null || isStorable(value);
    }

    /** No NUL and every surrogate paired. */
    public static boolean isStorable(CharSequence text) {
        return text.codePoints().noneMatch(codePoint -> codePoint == NUL
                || Character.getType(codePoint) == Character.SURROGATE);
    }
}
