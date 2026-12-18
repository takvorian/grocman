package de.tiktak.grocman.common.error;

import java.io.Serial;
import java.util.List;
import org.springframework.http.HttpStatus;

/** 400 {@code VALIDATION_FAILED} with the invalid fields; for checks that bean validation cannot express. */
public class ValidationException extends GrocmanException {

    @Serial
    private static final long serialVersionUID = 1L;

    private final transient List<FieldViolation> violations;

    public ValidationException(List<FieldViolation> violations) {
        super(HttpStatus.BAD_REQUEST, ErrorCodes.VALIDATION_FAILED);
        this.violations = List.copyOf(violations);
    }

    public ValidationException(FieldViolation... violations) {
        this(List.of(violations));
    }

    public List<FieldViolation> getViolations() {
        return violations;
    }
}
