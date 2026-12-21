package de.tiktak.grocman.key.domain;

import de.tiktak.grocman.common.error.DatabaseConstraints;
import org.springframework.dao.DataIntegrityViolationException;

/**
 * Names of the unique constraints of the keys tables (Liquibase {@code key/001-keys.yaml}) and their recognition in
 * a rejected change, so that a race that only the database catches gets the same error code as the check before it.
 */
final class UniqueConstraints {

    /** {@code key_type_booking_type.booking_type}: a booking type has at most one key type (FM-BK-4). */
    static final String BOOKING_TYPE = "uk_key_type_booking_type";
    /** {@code key_type.normalized_name}. */
    static final String KEY_TYPE_NAME = "uk_key_type_normalized_name";

    private UniqueConstraints() {
    }

    /** Whether {@code rejected} was caused by the constraint {@code name} ({@link DatabaseConstraints}). */
    static boolean isViolated(DataIntegrityViolationException rejected, String name) {
        return DatabaseConstraints.isViolated(rejected, name);
    }
}
