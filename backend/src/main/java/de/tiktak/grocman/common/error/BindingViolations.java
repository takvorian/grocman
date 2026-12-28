package de.tiktak.grocman.common.error;

import de.tiktak.grocman.common.validation.FieldCode;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;
import org.hibernate.validator.engine.HibernateConstraintViolation;
import org.jspecify.annotations.Nullable;
import org.springframework.context.MessageSourceResolvable;
import org.springframework.context.support.DefaultMessageSourceResolvable;
import org.springframework.validation.Errors;
import org.springframework.validation.FieldError;
import org.springframework.validation.ObjectError;

/** Turns what Spring's binding and bean validation report into {@link FieldViolation}s. */
public final class BindingViolations {

    private static final String TYPE_MISMATCH = "TYPE_MISMATCH";

    private BindingViolations() {
    }

    /** @param prefix path of the validated object, empty for the request itself */
    public static List<FieldViolation> of(String prefix, Errors errors) {
        Stream<FieldViolation> fields = errors.getFieldErrors().stream()
                .map(error -> of(join(prefix, error.getField()), error));
        Stream<FieldViolation> global = errors.getGlobalErrors().stream().map(error -> of(prefix, error));
        return Stream.concat(fields, global).toList();
    }

    private static String join(String prefix, String field) {
        if (prefix.isEmpty()) {
            return field;
        }
        return field.startsWith("[") ? prefix + field : prefix + "." + field;
    }

    static FieldViolation of(String field, MessageSourceResolvable error) {
        String[] codes = error.getCodes();
        boolean bindingFailure = error instanceof FieldError fieldError && fieldError.isBindingFailure();
        String code = codes == null || codes.length == 0 ? TYPE_MISMATCH
                : ErrorCodes.constraintCode(codes[codes.length - 1]);
        if (bindingFailure || TYPE_MISMATCH.equals(code)) {
            return new FieldViolation(field, ErrorCodes.FIELD_INVALID);
        }
        FieldCode ownCode = ownCode(error);
        if (ownCode != null) {
            return new FieldViolation(field, ownCode.code());
        }
        Object[] args = error.getArguments() == null ? new Object[0] : error.getArguments();
        // Spring puts the field itself first, then the constraint attributes sorted by name (e.g. max, min);
        // string attributes are wrapped as resolvables whose default message is the value.
        return new FieldViolation(field, code, Arrays.stream(args)
                .filter(arg -> !(arg instanceof DefaultMessageSourceResolvable))
                .map(arg -> arg instanceof MessageSourceResolvable value ? value.getDefaultMessage() : arg)
                .toArray());
    }

    private static @Nullable FieldCode ownCode(MessageSourceResolvable error) {
        if (error instanceof ObjectError violated && violated.contains(HibernateConstraintViolation.class)) {
            HibernateConstraintViolation<?> violation = violated.unwrap(HibernateConstraintViolation.class);
            return violation.getDynamicPayload(FieldCode.class);
        }
        return null;
    }
}
