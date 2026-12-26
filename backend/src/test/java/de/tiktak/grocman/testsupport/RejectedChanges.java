package de.tiktak.grocman.testsupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.tiktak.grocman.common.domain.UniqueViolations;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.springframework.dao.DataIntegrityViolationException;

/** Checks how the database of the test run reports a violated unique constraint. */
public final class RejectedChanges {

    private RejectedChanges() {
    }

    /** {@code change} violates {@code constraint}, recognised by its whole name and not by the beginning of it. */
    public static void assertViolates(ThrowingCallable change, String constraint) {
        assertThatThrownBy(change).isInstanceOfSatisfying(DataIntegrityViolationException.class, rejected -> {
            assertThat(UniqueViolations.isViolated(rejected, constraint)).as(constraint).isTrue();
            String beginning = constraint.substring(0, constraint.lastIndexOf('_'));
            assertThat(UniqueViolations.isViolated(rejected, beginning)).as(beginning).isFalse();
        });
    }
}
