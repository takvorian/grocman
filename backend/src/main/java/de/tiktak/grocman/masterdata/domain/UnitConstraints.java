package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.domain.UniqueViolations;

/**
 * Names of the unique constraints of units, conversions and container types (Liquibase
 * {@code masterdata/001-units.yaml}), for {@link UniqueViolations}: a race that only the database catches gets the same
 * error code as the check before it.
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
}
