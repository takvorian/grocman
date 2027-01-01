package de.tiktak.grocman.common.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import de.tiktak.grocman.common.domain.CommittedSnapshot.Refresh;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionSystemException;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * FM-SET, W25.5: who may decide what all requests share. The "database" is a field, and what a transaction sees is
 * whatever that field holds when it reads; the real databases are in {@code SettingsSnapshotRacesIT}.
 */
class CommittedSnapshotTest {

    private static final long WAIT_SECONDS = 60;

    private final AtomicInteger loads = new AtomicInteger();
    private final Transactions manager = new Transactions();
    private final TransactionTemplate transactions = new TransactionTemplate(manager);
    private volatile String stored = "old";
    private volatile boolean down;
    private volatile Runnable whileLoading = () -> { };
    private final CommittedSnapshot<String> eager = new CommittedSnapshot<>("values", Refresh.AFTER_COMMIT, this::read);
    private final CommittedSnapshot<String> lazy = new CommittedSnapshot<>("values", Refresh.AT_NEXT_READ, this::read);

    private String read() {
        loads.incrementAndGet();
        if (down) {
            throw new DataAccessResourceFailureException("down");
        }
        String value = stored;
        whileLoading.run();
        return value;
    }

    @Test // FM-SET: loaded with the commit; reads cost nothing, inside a transaction or not
    void afterCommit_loadsOnce() {
        eager.load();

        change(eager, "new");

        assertThat(loads).hasValue(2);
        assertThat(eager.get()).isEqualTo("new");
        assertThat(transactions.<String>execute(status -> eager.get())).isEqualTo("new");
        assertThat(loads).hasValue(2);
    }

    @Test // W25.5: the lazy kind loads nothing on the connection of the change
    void atNextRead_loadsWhenAskedOutsideATransaction() {
        lazy.load();

        change(lazy, "new");
        transactions.executeWithoutResult(status -> assertThat(lazy.get()).isEqualTo("new"));
        assertThat(loads).hasValue(2);

        assertThat(lazy.get()).isEqualTo("new");
        assertThat(lazy.get()).isEqualTo("new");
        assertThat(loads).hasValue(3);
    }

    @Test // FM-SET: a rolled-back change outdates nothing
    void rollback_changesNothing() {
        eager.load();

        transactions.executeWithoutResult(status -> {
            eager.changed();
            status.setRollbackOnly();
        });

        assertThat(eager.get()).isEqualTo("old");
        assertThat(loads).hasValue(1);
    }

    @Test // FM-SET: when nobody knows whether the change was committed, the database is asked
    void unknownOutcome_isLookedUp() {
        eager.load();
        manager.commitFails = true;

        assertThatThrownBy(() -> change(eager, "new")).isInstanceOf(TransactionSystemException.class);

        assertThat(eager.get()).isEqualTo("new");
    }

    @Test // FM-SET: a rollback that fails leaves the outcome open too
    void failedRollback_isLookedUp() {
        eager.load();
        manager.rollbackFails = true;

        assertThatThrownBy(() -> transactions.executeWithoutResult(status -> {
            stored = "new";
            eager.changed();
            status.setRollbackOnly();
        })).isInstanceOf(TransactionSystemException.class);

        assertThat(eager.get()).isEqualTo("new");
    }

    @Test // FM-SET, W25.5: another failure after the commit costs only the load at once; the next read sees to it
    void otherFailureAfterTheCommit_leavesTheLoadToTheNextRead() {
        eager.load();

        assertThatThrownBy(() -> transactions.executeWithoutResult(status -> {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    throw new IllegalStateException("other");
                }
            });
            stored = "new";
            eager.changed();
        })).hasMessage("other");

        assertThat(loads).hasValue(1);
        assertThat(eager.get()).isEqualTo("new");
        assertThat(loads).hasValue(2);
    }

    @Test // FM-SET: a commit counts once, so nothing is loaded a second time
    void afterCommit_countsOnce() {
        lazy.load();

        change(lazy, "new");
        assertThat(lazy.get()).isEqualTo("new");
        change(eager, "newer");
        assertThat(eager.get()).isEqualTo("newer");

        assertThat(loads).hasValue(3);
    }

    @ParameterizedTest // FM-SET: a failed load after a change is an error, a failed further attempt a warning
    @CsvSource({"true, ERROR", "false, WARN"})
    void failedLoadAfterACommit_isLogged(boolean change, String level) {
        eager.load();
        failToLoadAfter("new");
        List<ILoggingEvent> events = logged(() -> {
            if (change) {
                failToLoadAfter("newer");
            } else {
                transactions.executeWithoutResult(status -> {
                    eager.get();
                    down = true;
                });
            }
        });

        assertThat(events).singleElement().satisfies(event -> {
            assertThat(event.getLevel()).hasToString(level);
            assertThat(event.getFormattedMessage()).startsWith("Loading the values after a commit failed");
            assertThat(event.getThrowableProxy()).isNotNull();
        });
    }

    @Test // FM-SET: what a transaction has read for itself stays its own and the same until it ends
    void ownView_staysWithItsTransaction() throws Exception {
        eager.load();
        failToLoadAfter("new");

        transactions.executeWithoutResult(status -> {
            stored = "view of the transaction";
            assertThat(eager.get()).isEqualTo("view of the transaction");
            stored = "new";
            assertThat(inThread(eager::get)).isEqualTo("new");
            assertThat(eager.get()).isEqualTo("view of the transaction");
            status.setRollbackOnly();
        });

        assertThat(eager.get()).isEqualTo("new");
        assertThat(TransactionSynchronizationManager.getResourceMap()).isEmpty();
    }

    @Test // FM-SET: a transaction started while another one is suspended does not get the view of that one
    void ownView_isNotSeenByAnInnerTransaction() {
        eager.load();
        failToLoadAfter("new");
        TransactionTemplate inner = new TransactionTemplate(manager);
        inner.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);

        transactions.executeWithoutResult(status -> {
            stored = "view of the outer one";
            assertThat(eager.get()).isEqualTo("view of the outer one");
            stored = "new";
            assertThat(inner.<String>execute(innerStatus -> eager.get())).isEqualTo("new");
            assertThat(eager.get()).isEqualTo("view of the outer one");
        });
    }

    @Test // FM-SET: while loading fails the previous values serve, one attempt per read; before the first load none do
    void failure_isMadeUpForByTheNextRead() {
        down = true;
        assertThatThrownBy(eager::get).isInstanceOf(DataAccessResourceFailureException.class);
        assertThatThrownBy(() -> transactions.executeWithoutResult(status -> eager.get()))
                .isInstanceOf(DataAccessResourceFailureException.class);
        down = false;
        assertThat(eager.get()).isEqualTo("old");

        failToLoadAfter("new");
        down = true;
        int before = loads.get();
        assertThat(eager.get()).isEqualTo("old");
        assertThat(loads).hasValue(before + 1);
        transactions.executeWithoutResult(status -> {
            assertThat(eager.get()).isEqualTo("old");
            status.setRollbackOnly();
        });
        assertThat(loads).hasValue(before + 2);
        down = false;
        assertThat(eager.get()).isEqualTo("new");
    }

    @Test // FM-SET: a load that began before a commit does not count as including it
    void changeDuringALoad_isLoadedAfterwards() {
        eager.load();
        whileLoading = () -> {
            whileLoading = () -> { };
            inThread(() -> {
                change(eager, "newest");
                return null;
            });
        };

        change(eager, "new");

        assertThat(eager.get()).isEqualTo("newest");
    }

    @Test // FM-SET: a commit never waits for a load that may be waiting for the connection the commit still holds
    void commit_doesNotWaitForALoadInProgress() throws Exception {
        eager.load();
        failToLoadAfter("new");
        CountDownLatch loading = new CountDownLatch(1);
        CountDownLatch committed = new CountDownLatch(1);
        whileLoading = () -> {
            whileLoading = () -> { };
            loading.countDown();
            await(committed);
        };
        FutureTask<String> reader = new FutureTask<>(eager::get);
        Thread.ofPlatform().daemon().start(reader);
        await(loading);

        change(eager, "newest"); // would wait for ever if it waited for the reader
        committed.countDown();

        assertThat(reader.get(WAIT_SECONDS, TimeUnit.SECONDS)).isEqualTo("new");
        assertThat(eager.get()).isEqualTo("newest");
    }

    @Test // FM-SET: the shared copy is never loaded from inside a transaction, not even on request
    void load_insideATransaction_isRefused() {
        transactions.executeWithoutResult(status ->
                assertThatThrownBy(eager::load).isInstanceOf(IllegalStateException.class));
    }

    private void change(CommittedSnapshot<String> snapshot, String value) {
        transactions.executeWithoutResult(status -> {
            stored = value;
            snapshot.changed();
        });
    }

    private static List<ILoggingEvent> logged(Runnable action) {
        Logger logger = (Logger) LoggerFactory.getLogger(CommittedSnapshot.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            action.run();
        } finally {
            logger.detachAppender(appender);
        }
        return appender.list;
    }

    /** A change is committed, and the load after it has failed: the copy is outdated. */
    private void failToLoadAfter(String value) {
        down = true;
        change(eager, value);
        down = false;
    }

    private static <T> T inThread(Callable<T> action) {
        FutureTask<T> task = new FutureTask<>(action);
        Thread.ofPlatform().daemon().start(task);
        try {
            return task.get(WAIT_SECONDS, TimeUnit.SECONDS);
        } catch (Exception failed) {
            throw new IllegalStateException(failed);
        }
    }

    private static void await(CountDownLatch latch) {
        try {
            assertThat(latch.await(WAIT_SECONDS, TimeUnit.SECONDS)).isTrue();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(interrupted);
        }
    }

    /** Spring's own life cycle of transactions, suspending included, without a database. */
    private static final class Transactions extends AbstractPlatformTransactionManager {

        private static final long serialVersionUID = 1L;
        private final transient ThreadLocal<@Nullable Object> current = new ThreadLocal<>();
        private boolean commitFails;
        private boolean rollbackFails;

        @Override
        protected Object doGetTransaction() {
            return this;
        }

        @Override
        protected boolean isExistingTransaction(Object transaction) {
            return current.get() != null;
        }

        @Override
        protected void doBegin(Object transaction, TransactionDefinition definition) {
            current.set(new Object());
        }

        @Override
        protected Object doSuspend(Object transaction) {
            Object suspended = current.get();
            current.remove();
            return suspended;
        }

        @Override
        protected void doResume(@Nullable Object transaction, Object suspendedResources) {
            current.set(suspendedResources);
        }

        @Override
        protected void doCommit(DefaultTransactionStatus status) {
            if (commitFails) {
                throw new TransactionSystemException("the connection was lost during the commit");
            }
        }

        @Override
        protected void doRollback(DefaultTransactionStatus status) {
            if (rollbackFails) {
                throw new TransactionSystemException("the connection was lost during the rollback");
            }
        }

        @Override
        protected void doCleanupAfterCompletion(Object transaction) {
            current.remove();
        }
    }
}
