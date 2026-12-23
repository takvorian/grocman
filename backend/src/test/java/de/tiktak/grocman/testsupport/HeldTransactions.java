package de.tiktak.grocman.testsupport;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Races between two transactions made deterministic: the first one does its change and stays open for {@link #HOLD},
 * while the second one runs into its locks and goes on once the first has committed.
 */
public final class HeldTransactions {

    private static final Duration HOLD = Duration.ofMillis(1000);
    private static final long WAIT_SECONDS = 30;

    private final TransactionTemplate held;

    private HeldTransactions(PlatformTransactionManager transactions, int isolation) {
        held = new TransactionTemplate(transactions);
        held.setIsolationLevel(isolation);
    }

    /** The first transaction reads what others have committed: products and barcodes insist on it. */
    public static HeldTransactions readCommitted(PlatformTransactionManager transactions) {
        return new HeldTransactions(transactions, TransactionDefinition.ISOLATION_READ_COMMITTED);
    }

    /** The first transaction has the default isolation of the database, as most services. */
    public static HeldTransactions defaultIsolation(PlatformTransactionManager transactions) {
        return new HeldTransactions(transactions, TransactionDefinition.ISOLATION_DEFAULT);
    }

    /** Runs {@code second} while {@code first} is done but not yet committed; both have ended afterwards. */
    public void race(Runnable first, Runnable second) throws Exception {
        try (ExecutorService executor = Executors.newSingleThreadExecutor()) {
            CountDownLatch changed = new CountDownLatch(1);
            Future<?> running = executor.submit(() -> held.executeWithoutResult(status -> {
                first.run();
                changed.countDown();
                hold();
            }));
            if (!changed.await(WAIT_SECONDS, TimeUnit.SECONDS)) {
                throw new IllegalStateException("The first transaction did not get to its change");
            }
            second.run();
            running.get(WAIT_SECONDS, TimeUnit.SECONDS);
        }
    }

    private static void hold() {
        try {
            Thread.sleep(HOLD);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(interrupted);
        }
    }
}
