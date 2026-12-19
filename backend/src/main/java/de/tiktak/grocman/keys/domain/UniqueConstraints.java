package de.tiktak.grocman.keys.domain;

import java.util.Locale;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;

/**
 * Names of the unique constraints of the keys tables (Liquibase {@code keys/001-keys.yaml}) and their recognition in
 * a rejected change, so that a race that only the database catches gets the same error code as the check before it.
 */
final class UniqueConstraints {

    /** {@code key_type_booking_type.booking_type}: a booking type has at most one key type (FM-BK-4). */
    static final String BOOKING_TYPE = "uk_key_type_booking_type";
    /** {@code key_type.normalized_name}. */
    static final String KEY_TYPE_NAME = "uk_key_type_normalized_name";

    private UniqueConstraints() {
    }

    /**
     * Whether {@code rejected} was caused by the constraint {@code name}. The databases report the name differently
     * (H2 in upper case with schema and index suffix), so it is matched case-insensitively as part of the reported one.
     */
    static boolean isViolated(DataIntegrityViolationException rejected, String name) {
        for (Throwable cause = rejected; cause != null; cause = cause.getCause()) {
            if (cause instanceof ConstraintViolationException violation && violation.getConstraintName() != null) {
                return violation.getConstraintName().toLowerCase(Locale.ROOT).contains(name);
            }
        }
        return false;
    }
}
