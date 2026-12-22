package de.tiktak.grocman.common.domain;

import java.util.Locale;
import java.util.function.Supplier;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;

/**
 * Recognises which unique constraint rejected a change. A service checks uniqueness before it saves; when two requests
 * pass that check at once, only the database catches the second one, which then gets the error of the check. Every other
 * integrity violation stays what it is. The transaction is rollback-only after a rejected change, so the error must
 * leave it.
 */
public final class UniqueViolations {

    private UniqueViolations() {
    }

    /**
     * Runs {@code write}, which must flush; when the constraint {@code name} rejects it, {@code conflict} is thrown.
     *
     * @throws DataIntegrityViolationException unchanged when anything else rejected the change
     */
    public static <T> T translate(Supplier<T> write, String name, Supplier<? extends RuntimeException> conflict) {
        try {
            return write.get();
        } catch (DataIntegrityViolationException rejected) {
            if (isViolated(rejected, name)) {
                throw conflict.get();
            }
            throw rejected;
        }
    }

    /**
     * Whether {@code rejected} was caused by the constraint {@code name} (lower case). The databases report the name
     * differently (H2 in upper case with schema and index suffix), so it is matched case-insensitively as part of the
     * reported one.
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
