package de.tiktak.grocman.common.error;

import java.util.Locale;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;

/**
 * Recognises the constraint behind a change the database rejected, so that a race that only the database catches
 * (two requests creating the same name at once) gets the same error code as the check before it.
 */
public final class DatabaseConstraints {

    private DatabaseConstraints() {
    }

    /**
     * Whether {@code rejected} was caused by the constraint {@code name}. The databases report the name differently
     * (H2 in upper case with schema and index suffix), so it is matched case-insensitively as part of the reported one.
     */
    public static boolean isViolated(DataIntegrityViolationException rejected, String name) {
        for (Throwable cause = rejected; cause != null; cause = cause.getCause()) {
            if (cause instanceof ConstraintViolationException violation && violation.getConstraintName() != null) {
                return violation.getConstraintName().toLowerCase(Locale.ROOT).contains(name);
            }
        }
        return false;
    }
}
