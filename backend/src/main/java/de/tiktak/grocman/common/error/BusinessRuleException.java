package de.tiktak.grocman.common.error;

import java.io.Serial;
import java.util.List;
import org.springframework.http.HttpStatus;

/** 422: the request is valid but a business rule forbids executing it. */
public class BusinessRuleException extends GrocmanException {

    @Serial
    private static final long serialVersionUID = 1L;

    private final transient List<FieldViolation> fieldViolations;

    public BusinessRuleException(String code, Object... args) {
        this(List.of(), code, args);
    }

    private BusinessRuleException(List<FieldViolation> fieldViolations, String code, Object... args) {
        super(HttpStatus.UNPROCESSABLE_CONTENT, code, args);
        this.fieldViolations = List.copyOf(fieldViolations);
    }

    /** A rule broken by the values of these fields: the problem lists each of them in {@code errors}. */
    public static BusinessRuleException onFields(String code, List<FieldViolation> fieldViolations) {
        return new BusinessRuleException(fieldViolations, code);
    }

    @Override
    public List<FieldViolation> getFieldViolations() {
        return fieldViolations;
    }
}
