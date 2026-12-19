package de.tiktak.grocman.common.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.ValidationException;
import java.time.Instant;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

/** Stored precision and range of instants and dates (API-C-1). */
class TimePrecisionTest {

    private static final String FIELD = "when";

    @Test
    void bounds_areTheFirstAndLastMicrosecondOfTheStorableYears() {
        assertThat(TimePrecision.MIN_INSTANT).isEqualTo(Instant.parse("1900-01-01T00:00:00Z"));
        assertThat(TimePrecision.MAX_INSTANT).isEqualTo(Instant.parse("9999-12-31T23:59:59.999999Z"));
        assertThat(TimePrecision.MIN_DATE).isEqualTo(LocalDate.parse("1900-01-01"));
        assertThat(TimePrecision.MAX_DATE).isEqualTo(LocalDate.parse("9999-12-31"));
    }

    @Test
    void toStored_truncatesToMicroseconds() {
        assertThat(TimePrecision.toStored(Instant.parse("2026-12-18T10:15:30.123456789Z")))
                .isEqualTo(Instant.parse("2026-12-18T10:15:30.123456Z"));
        assertThat(TimePrecision.toStored(Instant.parse("9999-12-31T23:59:59.9999999Z")))
                .isEqualTo(TimePrecision.MAX_INSTANT);
        assertThat(TimePrecision.toStored((Instant) null)).isNull();
        assertThat(TimePrecision.toStored(FIELD, null)).isNull();
    }

    @Test
    void toStored_rejectsInstantsOutsideTheRange() {
        Instant tooLate = TimePrecision.MAX_INSTANT.plusNanos(1000);
        Instant tooEarly = TimePrecision.MIN_INSTANT.minusNanos(1000);

        assertThatThrownBy(() -> TimePrecision.toStored(tooLate)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> TimePrecision.toStored(tooEarly)).isInstanceOf(IllegalArgumentException.class);
        assertInvalid(() -> TimePrecision.toStored(FIELD, tooLate));
        assertInvalid(() -> TimePrecision.toStored(FIELD, tooEarly));
        assertThat(TimePrecision.toStored(FIELD, TimePrecision.MIN_INSTANT)).isEqualTo(TimePrecision.MIN_INSTANT);
    }

    @Test
    void requireStorable_rejectsDatesOutsideTheRange() {
        assertThat(TimePrecision.requireStorable(FIELD, TimePrecision.MAX_DATE)).isEqualTo(TimePrecision.MAX_DATE);
        assertThat(TimePrecision.requireStorable(FIELD, null)).isNull();
        assertInvalid(() -> TimePrecision.requireStorable(FIELD, TimePrecision.MIN_DATE.minusDays(1)));
        assertInvalid(() -> TimePrecision.requireStorable(FIELD, TimePrecision.MAX_DATE.plusDays(1)));
    }

    private static void assertInvalid(org.assertj.core.api.ThrowableAssert.ThrowingCallable call) {
        assertThatThrownBy(call).isInstanceOfSatisfying(ValidationException.class, e -> assertThat(e.getViolations())
                .containsExactly(new FieldViolation(FIELD, ErrorCodes.FIELD_INVALID)));
    }
}
