package de.tiktak.grocman.masterdata.domain;

import java.util.Locale;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;

/**
 * Names of the unique constraints of units, conversions and container types (Liquibase
 * {@code masterdata/001-units.yaml}) and their recognition in a rejected change, so that a race that only the database
 * catches gets the same error code as the check before it.
 */
final class UnitConstraints {

    /** {@code unit.normalized_name}. */
    static final String UNIT_NAME = "uk_unit_normalized_name";
    /** {@code unit.normalized_abbreviation}. */
    static final String UNIT_ABBREVIATION = "uk_unit_normalized_abbreviation";
    /** {@code unit_conversion}: one conversion per scope and unordered pair of units (FM-U-1). */
    static final String CONVERSION_PAIR = "uk_unit_conversion_pair";
    /** {@code container_type.normalized_name}. */
    static final String CONTAINER_TYPE_NAME = "uk_container_type_normalized_name";

    private UnitConstraints() {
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
