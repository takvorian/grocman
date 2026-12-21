package de.tiktak.grocman.common.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import de.tiktak.grocman.common.error.ConflictException;
import de.tiktak.grocman.common.error.ErrorCodes;
import java.sql.SQLException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.orm.jpa.JpaSystemException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** Q-I18N-7: creating shipped data at start ends for any number of concurrent starters, and never silently. */
@ExtendWith(OutputCaptureExtension.class)
class StartupAttemptsTest {

    private static final int MAX_ATTEMPTS = 4;
    private static final int MARIADB_DEADLOCK = 1213;

    private final PlatformTransactionManager transactionManager = mock(PlatformTransactionManager.class);
    private final List<Duration> pauses = new ArrayList<>();
    private final StartupAttempts attempts = new StartupAttempts(transactionManager, MAX_ATTEMPTS, pauses::add);
    private final AtomicInteger runs = new AtomicInteger();

    StartupAttemptsTest() {
        when(transactionManager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
    }

    @Test
    void lostRaces_areRepeatedWithGrowingPauses() {
        attempts.run("test data", failingTimes(3));

        assertThat(runs).hasValue(4);
        assertThat(pauses).hasSize(3);
        for (int index = 0; index < pauses.size(); index++) {
            long unit = StartupAttempts.PAUSE_UNIT.toMillis();
            assertThat(pauses.get(index).toMillis()).isBetween((index + 1) * unit, (index + 2) * unit - 1);
        }
    }

    @Test
    void everyAttemptLost_failsTheStartWithAnError(CapturedOutput output) {
        assertThatThrownBy(() -> attempts.run("test data", failingTimes(Integer.MAX_VALUE)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("test data").hasMessageContaining(String.valueOf(MAX_ATTEMPTS))
                .hasCauseInstanceOf(CannotAcquireLockException.class);

        assertThat(runs).hasValue(MAX_ATTEMPTS);
        assertThat(pauses).hasSize(MAX_ATTEMPTS - 1);
        assertThat(output).contains("ERROR").contains("Could not create test data in " + MAX_ATTEMPTS + " attempts");
    }

    @Test
    void conflictFoundByACheck_isALostRaceToo() {
        attempts.run("test data", () -> {
            if (runs.incrementAndGet() == 1) {
                throw new ConflictException(ErrorCodes.NAME_NOT_UNIQUE);
            }
        });

        assertThat(runs).hasValue(2);
    }

    @Test // a deadlock that arrives wrapped (not as Spring lock exception) is recognised by ConcurrencyFailures
    void wrappedDeadlock_isALostRaceToo(CapturedOutput output) {
        attempts.run("test data", () -> {
            if (runs.incrementAndGet() == 1) {
                throw new JpaSystemException(new RuntimeException(new SQLException("Deadlock found", "40001",
                        MARIADB_DEADLOCK)));
            }
        });

        assertThat(runs).hasValue(2);
        assertThat(output).contains("Attempt 1 of " + MAX_ATTEMPTS + " to create test data failed "
                + "(JpaSystemException, deadlock); trying again").doesNotContain("Deadlock found");
    }

    @Test // neutral log lines without the exception's message; WARN from the third lost attempt on
    void lostAttempts_areLoggedWithClassAndKind(CapturedOutput output) {
        attempts.run("test data", () -> {
            if (runs.incrementAndGet() < MAX_ATTEMPTS) {
                throw new DataIntegrityViolationException("Duplicate entry 'secret value'");
            }
        });

        List<String> lines = output.getAll().lines().filter(line -> line.contains("to create test data failed"))
                .toList();
        assertThat(lines).hasSize(MAX_ATTEMPTS - 1).noneMatch(line -> line.contains("secret value"))
                .allMatch(line -> line.contains("(DataIntegrityViolationException, integrity violation)"));
        assertThat(lines.subList(0, StartupAttempts.WARN_FROM_ATTEMPT - 1)).allMatch(line -> line.contains("INFO"));
        assertThat(lines.subList(StartupAttempts.WARN_FROM_ATTEMPT - 1, lines.size()))
                .allMatch(line -> line.contains("WARN"));
        assertThat(output.getAll()).doesNotContain("Another instance");
    }

    @Test
    void otherFailure_endsAtOnce() {
        assertThatThrownBy(() -> attempts.run("test data", () -> {
            runs.incrementAndGet();
            throw new IllegalStateException("broken configuration");
        })).hasMessage("broken configuration");

        assertThat(runs).hasValue(1);
        assertThat(pauses).isEmpty();
    }

    @Test
    void insideATransaction_isRefused() {
        TransactionSynchronizationManager.setActualTransactionActive(true);
        try {
            assertThatThrownBy(() -> attempts.run("test data", runs::incrementAndGet))
                    .isInstanceOf(IllegalStateException.class);
        } finally {
            TransactionSynchronizationManager.setActualTransactionActive(false);
        }
        assertThat(runs).hasValue(0);
    }

    @Test
    void interruptedPause_endsTheStart() {
        StartupAttempts interrupted = new StartupAttempts(transactionManager, MAX_ATTEMPTS, duration -> {
            throw new InterruptedException();
        });
        try {
            assertThatThrownBy(() -> interrupted.run("test data", failingTimes(1)))
                    .isInstanceOf(IllegalStateException.class);
            assertThat(Thread.currentThread().isInterrupted()).isTrue();
        } finally {
            Thread.interrupted();
        }
    }

    /** Loses the race {@code times} times (a duplicate, then lock failures), then succeeds. */
    private Runnable failingTimes(int times) {
        return () -> {
            int run = runs.incrementAndGet();
            if (run <= times) {
                throw run == 1 ? new DataIntegrityViolationException("duplicate") : new CannotAcquireLockException(
                        "deadlock");
            }
        };
    }
}
