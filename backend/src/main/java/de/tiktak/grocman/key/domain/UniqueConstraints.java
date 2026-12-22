package de.tiktak.grocman.key.domain;

import de.tiktak.grocman.common.domain.UniqueViolations;

/**
 * Names of the unique constraints of the keys tables (Liquibase {@code key/001-keys.yaml}), for
 * {@link UniqueViolations}: a race that only the database catches gets the same error code as the check before it.
 */
final class UniqueConstraints {

    /** {@code key_type_booking_type.booking_type}: a booking type has at most one key type (FM-BK-4). */
    static final String BOOKING_TYPE = "uk_key_type_booking_type";
    /** {@code key_type.normalized_name}. */
    static final String KEY_TYPE_NAME = "uk_key_type_normalized_name";
    /** {@code booking_key.key_type_id, normalized_name}: a key's name is unique within its key type. */
    static final String KEY_NAME = "uk_booking_key_name";

    private UniqueConstraints() {
    }
}
