package de.tiktak.grocman.common.error;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.SQLException;
import java.util.List;
import org.hibernate.StaleObjectStateException;
import org.junit.jupiter.api.Test;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.orm.jpa.JpaSystemException;

/** Q-NF-2 (N4): every kind of concurrency failure is recognised, wherever it sits in the cause chain. */
class ConcurrencyFailuresTest {

    @Test
    void springJpaAndHibernateLockFailures_areRecognised() {
        assertThat(List.<Throwable>of(new ObjectOptimisticLockingFailureException(Object.class, 1L),
                new PessimisticLockingFailureException("locked"), new CannotAcquireLockException("timeout"),
                new jakarta.persistence.OptimisticLockException("stale"),
                new jakarta.persistence.PessimisticLockException("locked"),
                new jakarta.persistence.LockTimeoutException("timeout"),
                new StaleObjectStateException("Entity", 1L),
                new IllegalStateException(new jakarta.persistence.OptimisticLockException("wrapped"))))
                .allMatch(failure -> ConcurrencyFailures.classify(failure).isPresent());
    }

    @Test
    void sqlStatesOfConflicts_areRecognised() {
        assertThat(List.of(sql("could not serialize access", "40001", 0), sql("deadlock detected", "40P01", 0),
                sql("Deadlock found", "40001", 1213), sql("lock not available", "55P03", 0),
                sql("Record has changed since last read", "HY000", 1020), sql("Lock wait timeout", "HY000", 1205)))
                .allMatch(failure -> ConcurrencyFailures.classify(failure).isPresent());
    }

    @Test
    void otherFailures_areNotConcurrencyFailures() {
        assertThat(List.of(new IllegalStateException("bug"), sql("no state", null, 0), sql("other", "HY000", 1064),
                sql("syntax", "42000", 1064),
                sql("statement completion unknown", "40003", 0), sql("integrity", "40002", 0),
                new PessimisticLockingFailureException("commit", new SQLException("unknown", "40003")), new DataIntegrityViolationException("duplicate")))
                .noneMatch(failure -> ConcurrencyFailures.classify(failure).isPresent());
    }

    @Test // H-a: lock waits and deadlocks are told apart from routine optimistic conflicts
    void lockWaits_areMarked() {
        assertThat(List.of(new PessimisticLockingFailureException("locked"), new CannotAcquireLockException("timeout"),
                new jakarta.persistence.LockTimeoutException("timeout"), sql("deadlock detected", "40P01", 0),
                sql("Deadlock found", "40001", 1213), sql("lock not available", "55P03", 0),
                sql("Lock wait timeout", "HY000", 1205)))
                .allMatch(failure -> ConcurrencyFailures.classify(failure).orElseThrow().lockWait());
        assertThat(List.of(new ObjectOptimisticLockingFailureException(Object.class, 1L),
                new StaleObjectStateException("Entity", 1L), sql("could not serialize access", "40001", 0),
                sql("Record has changed since last read", "HY000", 1020),
                new CannotAcquireLockException("serialization", new SQLException("serialize", "40001"))))
                .noneMatch(failure -> ConcurrencyFailures.classify(failure).orElseThrow().lockWait());
        assertThat(ConcurrencyFailures.classify(sql("deadlock detected", "40P01", 0)).orElseThrow())
                .extracting(ConcurrencyFailures.Failure::sqlState, ConcurrencyFailures.Failure::kind)
                .containsExactly("40P01", "deadlock");
    }

    private static Throwable sql(String message, String state, int vendorCode) {
        return new JpaSystemException(new RuntimeException(new SQLException(message, state, vendorCode)));
    }
}
