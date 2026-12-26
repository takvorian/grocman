package de.tiktak.grocman.testsupport;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.Duration;
import java.util.Objects;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
import org.springframework.jdbc.datasource.DataSourceUtils;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Races between two transactions made deterministic: the first one does its change and stays open until the
 * database reports that the second one waits for it ({@link LockWaits}), or the second one has ended without waiting.
 * The second one therefore never comes too late, however busy the machine is.
 */
public final class HeldTransactions {

    /** Only for a race that got stuck: no result depends on it. */
    private static final Duration WAIT = Duration.ofSeconds(60);
    /** MariaDB renews its lock tables only when nobody has read them for 100 ms. */
    private static final Duration POLL = Duration.ofMillis(150);

    private final TransactionTemplate held;
    private final DataSource dataSource;

    private HeldTransactions(PlatformTransactionManager transactions, int isolation) {
        held = new TransactionTemplate(transactions);
        held.setIsolationLevel(isolation);
        dataSource = Objects.requireNonNull(((JpaTransactionManager) transactions).getDataSource());
    }

    /** The first transaction reads what others have committed: products and barcodes insist on it. */
    public static HeldTransactions readCommitted(PlatformTransactionManager transactions) {
        return new HeldTransactions(transactions, TransactionDefinition.ISOLATION_READ_COMMITTED);
    }

    /** The first transaction has the default isolation of the database, as most services. */
    public static HeldTransactions defaultIsolation(PlatformTransactionManager transactions) {
        return new HeldTransactions(transactions, TransactionDefinition.ISOLATION_DEFAULT);
    }

    /**
     * Runs {@code second} while {@code first} is done but not yet committed; both have ended afterwards.
     *
     * @throws IllegalStateException when {@code second} neither ended nor ran into a lock of {@code first} in time
     */
    public void race(Runnable first, Runnable second) throws Exception {
        try (ExecutorService executor = Executors.newSingleThreadExecutor()) {
            CountDownLatch changed = new CountDownLatch(1);
            CountDownLatch secondEnded = new CountDownLatch(1);
            Future<?> running = executor.submit(() -> held.executeWithoutResult(status -> {
                first.run();
                holdUntilWaitedFor(changed, secondEnded);
            }));
            try {
                awaitChange(changed, running);
                second.run();
            } finally {
                secondEnded.countDown();
            }
            running.get(WAIT.toSeconds(), TimeUnit.SECONDS);
        }
    }

    private static void awaitChange(CountDownLatch changed, Future<?> running) throws Exception {
        long deadline = System.nanoTime() + WAIT.toNanos();
        while (!changed.await(POLL.toMillis(), TimeUnit.MILLISECONDS)) {
            if (running.isDone()) {
                running.get(); // throws what the first transaction failed with
            }
            if (System.nanoTime() > deadline) {
                throw new IllegalStateException("The first transaction did not get to its change");
            }
        }
    }

    /** Lets the second transaction start and returns when it waits for this one or has ended without. */
    private void holdUntilWaitedFor(CountDownLatch changed, CountDownLatch secondEnded) {
        Connection own = DataSourceUtils.getConnection(dataSource); // the one of the running transaction
        try (LockWaits waits = new LockWaits(own)) {
            changed.countDown();
            long deadline = System.nanoTime() + WAIT.toNanos();
            while (!secondEnded.await(POLL.toMillis(), TimeUnit.MILLISECONDS) && !waits.exist()) {
                if (System.nanoTime() > deadline) {
                    throw new IllegalStateException("The second transaction neither waited for the first nor ended");
                }
            }
        } catch (SQLException failed) {
            throw new IllegalStateException(failed);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(interrupted);
        } finally {
            DataSourceUtils.releaseConnection(own, dataSource);
        }
    }
}
