package de.tiktak.grocman.common.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.SQLException;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

/** FM-BK-4: a race caught only by the database is recognised by the constraint name, however the database spells it. */
class UniqueViolationsTest {

    private static final String BOOKING_TYPE = "uk_key_type_booking_type";
    private static final String NAME = "uk_key_type_normalized_name";

    @Test
    void constraintName_isMatchedCaseInsensitivelyWithSchemaAndIndexSuffix() {
        assertThat(UniqueViolations.isViolated(rejected("PUBLIC.UK_KEY_TYPE_BOOKING_TYPE_INDEX_3"),
                BOOKING_TYPE)).isTrue();
        assertThat(UniqueViolations.isViolated(rejected("uk_key_type_normalized_name"),
                BOOKING_TYPE)).isFalse();
        assertThat(UniqueViolations.isViolated(rejected("uk_key_type_normalized_name"),
                NAME)).isTrue();
    }

    @Test // a longer name that begins or ends like the constraint is another constraint
    void onlyTheWholeName_isMatched() {
        for (String other : new String[] {NAME + "_y", "x_" + NAME, "PUBLIC." + NAME + "_Y_INDEX_3", NAME + "2"}) {
            assertThat(UniqueViolations.isViolated(rejected(other), NAME)).as(other).isFalse();
        }
        for (String same : new String[] {NAME, "key_type." + NAME, "PUBLIC." + NAME + "_INDEX_A", NAME + "_INDEX_A_0"}) {
            assertThat(UniqueViolations.isViolated(rejected(same), NAME)).as(same).isTrue();
        }
    }

    @Test
    void withoutConstraintName_nothingIsRecognised() {
        assertThat(UniqueViolations.isViolated(rejected(null), BOOKING_TYPE)).isFalse();
        assertThat(UniqueViolations.isViolated(new DataIntegrityViolationException("other"),
                BOOKING_TYPE)).isFalse();
    }

    @Test // M1-B0 (4): only the named constraint is translated, every other rejection is passed on unchanged
    void translate_replacesOnlyTheNamedConstraint() {
        IllegalStateException conflict = new IllegalStateException("conflict");
        DataIntegrityViolationException foreignKey = rejected("fk_other");

        assertThat(UniqueViolations.<String>translate(() -> "saved", NAME, () -> conflict)).isEqualTo("saved");
        assertThatThrownBy(() -> UniqueViolations.translate(() -> {
            throw rejected(NAME);
        }, NAME, () -> conflict)).isSameAs(conflict);
        assertThatThrownBy(() -> UniqueViolations.translate(() -> {
            throw foreignKey;
        }, NAME, () -> conflict)).isSameAs(foreignKey);
    }

    private static DataIntegrityViolationException rejected(String constraintName) {
        return new DataIntegrityViolationException("rejected", new ConstraintViolationException("duplicate",
                new SQLException("duplicate", "23505"), constraintName));
    }
}
