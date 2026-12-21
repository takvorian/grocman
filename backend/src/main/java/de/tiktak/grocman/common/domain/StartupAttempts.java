package de.tiktak.grocman.common.domain;

import de.tiktak.grocman.common.error.ConflictException;
import java.time.Duration;
import java.util.concurrent.ThreadLocalRandom;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Runs the creation of shipped data at start (Q-I18N-7) so that any number of instances may start at once on an empty
 * database. Each attempt runs in a transaction of its own ({@code READ_COMMITTED}), so it judges "already installed"
 * from data other instances have committed; the unique constraints let only one instance commit the data.
 *
 * <p>An attempt that loses the race (unique constraint violated, deadlock, lock timeout, or a conflict found by a
 * check) is repeated after a short pause that grows with each attempt and is spread at random, so that losers do not
 * collide again in step: with gap locks (MariaDB) even the winner can be rolled back as deadlock victim, and then all
 * losers retry at once. After {@link #MAX_ATTEMPTS} lost attempts the start fails with an ERROR: it never goes on
 * without the shipped data. Any other failure ends the start at once.
 */
public final class StartupAttempts {

    /** Attempts per start; far more than any realistic number of instances starting together needs. */
    public static final int MAX_ATTEMPTS = 10;
    /** Pause unit: before attempt n + 1 the start waits n units plus up to one unit at random. */
    static final Duration PAUSE_UNIT = Duration.ofMillis(50);

    private static final Logger LOG = LoggerFactory.getLogger(StartupAttempts.class);

    /** How the pause between two attempts is spent; tests replace it. */
    @FunctionalInterface
    interface Pause {
        void sleep(Duration duration) throws InterruptedException;
    }

    private final TransactionTemplate transactions;
    private final int maxAttempts;
    private final Pause pause;

    public StartupAttempts(PlatformTransactionManager transactionManager) {
        this(transactionManager, MAX_ATTEMPTS, duration -> Thread.sleep(duration));
    }

    StartupAttempts(PlatformTransactionManager transactionManager, int maxAttempts, Pause pause) {
        this.transactions = new TransactionTemplate(transactionManager);
        this.transactions.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        this.maxAttempts = maxAttempts;
        this.pause = pause;
    }

    /**
     * Runs {@code attempt} until it succeeds once.
     *
     * @param what what the attempt creates, for the log
     * @param attempt checks the committed data and creates what is missing; runs in a new transaction each time
     * @throws IllegalStateException when called inside a transaction (the attempts could not see each other's data),
     *     or when every attempt lost a race
     */
    public void run(String what, Runnable attempt) {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("Creating " + what + " must not run inside a transaction");
        }
        for (int number = 1; ; number++) {
            try {
                transactions.executeWithoutResult(status -> attempt.run());
                return;
            } catch (DataIntegrityViolationException | ConcurrencyFailureException | ConflictException concurrentStart) {
                if (number == maxAttempts) {
                    LOG.error("Could not create {} in {} attempts, the start fails", what, maxAttempts,
                            concurrentStart);
                    throw new IllegalStateException("Could not create " + what + " in " + maxAttempts + " attempts",
                            concurrentStart);
                }
                LOG.info("Another instance created {} at the same time (attempt {} of {}); checking again", what,
                        number, maxAttempts);
                pauseBefore(number + 1);
            }
        }
    }

    private void pauseBefore(int nextAttempt) {
        long unit = PAUSE_UNIT.toMillis();
        try {
            pause.sleep(Duration.ofMillis((nextAttempt - 1) * unit + ThreadLocalRandom.current().nextLong(unit)));
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while waiting for another instance", interrupted);
        }
    }
}
