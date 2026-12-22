package de.tiktak.grocman.common.error;

import java.io.Serial;
import java.util.List;
import org.springframework.http.HttpStatus;

/** 409: conflict with the current state (version, uniqueness, business state). */
public class ConflictException extends GrocmanException {

    @Serial
    private static final long serialVersionUID = 1L;

    private final transient List<FieldViolation> fieldViolations;

    public ConflictException(String code, Object... args) {
        this(List.of(), code, args);
    }

    private ConflictException(List<FieldViolation> fieldViolations, String code, Object... args) {
        super(HttpStatus.CONFLICT, code, args);
        this.fieldViolations = List.copyOf(fieldViolations);
    }

    /**
     * A conflict caused by the value of one field, e.g. {@code NAME_NOT_UNIQUE} on {@code name}: status and code stay
     * those of the conflict, and the problem lists the field with the same code in {@code errors}, so that a form can
     * show the message at the field. The field's text is {@code server.validation.<code>}.
     */
    public static ConflictException onField(String field, String code) {
        return new ConflictException(List.of(new FieldViolation(field, code)), code);
    }

    /**
     * A conflict of several entries of one request, e.g. {@code CONCURRENT_MODIFICATION} on {@code settings[2].version}:
     * the problem lists each of them in {@code errors}.
     */
    public static ConflictException onFields(String code, List<FieldViolation> fieldViolations) {
        return new ConflictException(fieldViolations, code);
    }

    /**
     * {@code CONCURRENT_MODIFICATION} for a write the database refused because of a concurrent change, naming the
     * fields of the entries written. {@code cause} decides how {@link GlobalExceptionHandler} logs it: a lock wait or
     * deadlock stays visible.
     */
    public static ConflictException concurrentWrite(List<FieldViolation> fieldViolations, Throwable cause) {
        ConflictException conflict = onFields(ErrorCodes.CONCURRENT_MODIFICATION, fieldViolations);
        conflict.initCause(cause);
        return conflict;
    }

    @Override
    public List<FieldViolation> getFieldViolations() {
        return fieldViolations;
    }
}
