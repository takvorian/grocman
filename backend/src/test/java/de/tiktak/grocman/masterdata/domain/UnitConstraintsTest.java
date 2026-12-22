package de.tiktak.grocman.masterdata.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.SQLException;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

/** FM-U-1, D11: a race caught only by the database is recognised by the constraint name, however it is spelt. */
class UnitConstraintsTest {

    @Test
    void constraintName_isMatchedCaseInsensitivelyAsPart() {
        assertThat(UnitConstraints.isViolated(rejected("PUBLIC.UK_UNIT_CONVERSION_PAIR_INDEX_3"),
                UnitConstraints.CONVERSION_PAIR)).isTrue();
        assertThat(UnitConstraints.isViolated(rejected("uk_unit_normalized_name"),
                UnitConstraints.UNIT_ABBREVIATION)).isFalse();
    }

    @Test
    void withoutConstraintName_nothingIsRecognised() {
        assertThat(UnitConstraints.isViolated(rejected(null), UnitConstraints.UNIT_NAME)).isFalse();
        assertThat(UnitConstraints.isViolated(new DataIntegrityViolationException("other"),
                UnitConstraints.UNIT_NAME)).isFalse();
    }

    static DataIntegrityViolationException rejected(String constraintName) {
        return new DataIntegrityViolationException("rejected", new ConstraintViolationException("duplicate",
                new SQLException("duplicate", "23505"), constraintName));
    }
}
