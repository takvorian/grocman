package de.tiktak.grocman.keys.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.SQLException;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

/** FM-BK-4: a race caught only by the database is recognised by the constraint name, however the database spells it. */
class UniqueConstraintsTest {

    @Test
    void constraintName_isMatchedCaseInsensitivelyAsPart() {
        assertThat(UniqueConstraints.isViolated(rejected("PUBLIC.UK_KEY_TYPE_BOOKING_TYPE_INDEX_3"),
                UniqueConstraints.BOOKING_TYPE)).isTrue();
        assertThat(UniqueConstraints.isViolated(rejected("uk_key_type_normalized_name"),
                UniqueConstraints.BOOKING_TYPE)).isFalse();
        assertThat(UniqueConstraints.isViolated(rejected("uk_key_type_normalized_name"),
                UniqueConstraints.KEY_TYPE_NAME)).isTrue();
    }

    @Test
    void withoutConstraintName_nothingIsRecognised() {
        assertThat(UniqueConstraints.isViolated(rejected(null), UniqueConstraints.BOOKING_TYPE)).isFalse();
        assertThat(UniqueConstraints.isViolated(new DataIntegrityViolationException("other"),
                UniqueConstraints.BOOKING_TYPE)).isFalse();
    }

    private static DataIntegrityViolationException rejected(String constraintName) {
        return new DataIntegrityViolationException("rejected", new ConstraintViolationException("duplicate",
                new SQLException("duplicate", "23505"), constraintName));
    }
}
