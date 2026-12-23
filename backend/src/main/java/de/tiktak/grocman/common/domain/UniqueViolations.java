package de.tiktak.grocman.common.domain;

import java.util.Locale;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;

/**
 * Recognises by its name which constraint, unique or foreign key, rejected a change; the only place that does. A service
 * checks its rules before it saves; when two requests pass that check at once, only the database catches the second one,
 * which then gets the error of the check: {@link #translate} for a unique constraint (two records with the same value),
 * {@link #isViolated} also for a foreign key (a referenced record deleted, or a deleted record referenced, meanwhile).
 * Every other integrity violation stays what it is. The transaction is rollback-only after a rejected change, so the error must
 * leave it.
 */
public final class UniqueViolations {

    private static final String NAME_START = "(?<![a-z0-9_])";
    /** The end of the name, or the suffix H2 gives the index of a constraint. */
    private static final String NAME_END = "(?:_index_[0-9a-f]+(?:_\\d+)?)?(?![a-z0-9_])";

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
     * Whether {@code rejected} was caused by the constraint {@code name} (lower case). MariaDB and PostgreSQL report the
     * plain name, H2 its unique index in upper case with the schema before and {@code _INDEX_<hash>} after it. Only
     * the whole name matches: {@code uk_x_name} is not violated by {@code uk_x_name_y}.
     */
    public static boolean isViolated(DataIntegrityViolationException rejected, String name) {
        for (Throwable cause = rejected; cause != null; cause = cause.getCause()) {
            if (cause instanceof ConstraintViolationException violation && violation.getConstraintName() != null) {
                return Pattern.compile(NAME_START + Pattern.quote(name) + NAME_END)
                        .matcher(violation.getConstraintName().toLowerCase(Locale.ROOT)).find();
            }
        }
        return false;
    }
}
