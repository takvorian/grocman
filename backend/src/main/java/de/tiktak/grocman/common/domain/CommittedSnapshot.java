package de.tiktak.grocman.common.domain;

import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * An in-memory copy of committed data that all requests share (settings, texts). Values older than a committed change
 * never replace it: only a load that begins after the commit, and outside every transaction or on the connection of
 * one that is already committed, is shared, together with the number of changes it is known to include.
 *
 * <p>Whoever changes the data calls {@link #changed()} inside the changing transaction. After its commit the copy is
 * outdated, and every read from then on sees the change:
 * <ul>
 *   <li>A read outside any transaction loads the data anew. One thread loads at a time; the others wait and load once
 *       more only if a change was committed after that load had begun.</li>
 *   <li>A read inside a transaction reads the data once through that transaction (its connection, never a second one)
 *       and keeps it for the rest of it. That is the view of this transaction, which may be older than the change or
 *       contain changes that are never committed, so nobody else gets it.</li>
 * </ul>
 * A load that fails is logged and made up for by the next read. Until then reads get the previous values; before the
 * first successful load there are none, and the failure is thrown. A failed read inside a transaction usually costs
 * that transaction, as every failed statement does.
 *
 * <p>The copy lives in this process: a second instance of the application would not see the changes of the first.
 *
 * @param <T> an immutable value
 */
public final class CommittedSnapshot<T> {

    /** When an outdated copy is loaded anew, besides at the next read outside any transaction. */
    public enum Refresh {
        /**
         * Also right after the commit, of the change or of a transaction that found the copy outdated, on the
         * connection of that transaction, which is in auto-commit then. Only for a loader that reads projections in
         * one statement: entities would come from the persistence context of the finished transaction, which may be
         * older than the changes of others.
         */
        AFTER_COMMIT,
        /** Not before: for data that is read outside a transaction all the time. */
        AT_NEXT_READ
    }

    private static final Logger LOG = LoggerFactory.getLogger(CommittedSnapshot.class);

    private final String name;
    private final Refresh refresh;
    private final Supplier<T> loader;
    /** Number of committed changes; the shared copy is current when it was loaded at this count. */
    private final AtomicLong committedChanges = new AtomicLong();
    private final ReentrantLock loading = new ReentrantLock();
    private volatile @Nullable Loaded<T> shared;

    /** @param name what the log calls the data */
    public CommittedSnapshot(String name, Refresh refresh, Supplier<T> loader) {
        this.name = name;
        this.refresh = refresh;
        this.loader = loader;
    }

    /** A copy and the number of changes it is known to include. */
    private record Loaded<T>(T value, long changes) {
    }

    /** The data as described for the class. */
    public T get() {
        T own = ownView();
        if (own != null) {
            return own;
        }
        Loaded<T> current = shared;
        if (isCurrent(current)) {
            return current.value();
        }
        return TransactionSynchronizationManager.isActualTransactionActive() ? readInTransaction() : loadIfOutdated();
    }

    /**
     * Loads the shared copy now, whether it is outdated or not: at the start, and for tests that change tables directly.
     *
     * @throws IllegalStateException inside a transaction, whose view is not for everybody
     */
    public void load() {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("The shared " + name + " cannot be loaded inside a transaction");
        }
        loading.lock();
        try {
            loadShared();
        } finally {
            loading.unlock();
        }
    }

    /**
     * The data is changed by the current transaction: outdated after its commit, not after its rollback, and to be on
     * the safe side when nobody knows how it ended. Without transaction the change counts as committed.
     */
    public void changed() {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            committedChanges.incrementAndGet();
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                committedChanges.incrementAndGet();
                refreshAfterCommit();
            }

            @Override
            public void afterCompletion(int status) {
                if (status == STATUS_UNKNOWN) {
                    committedChanges.incrementAndGet();
                }
            }
        });
    }

    private boolean isCurrent(@Nullable Loaded<T> copy) {
        return copy != null && copy.changes() == committedChanges.get();
    }

    private T loadIfOutdated() {
        loading.lock();
        try {
            if (!isCurrent(shared)) {
                loadOrKeep();
            }
            return shared.value();
        } finally {
            loading.unlock();
        }
    }

    /**
     * Never waits for another load: this thread still holds a connection, which that load may be waiting for. If the
     * other one began too early to include the change, the copy stays outdated and the next read sees to it.
     */
    private void refreshAfterCommit() {
        if (refresh != Refresh.AFTER_COMMIT || !loading.tryLock()) {
            return;
        }
        try {
            if (!isCurrent(shared)) {
                loadShared();
            }
        } catch (RuntimeException failed) { // the transaction is committed whatever happens here
            LOG.warn("Loading the {} after a commit failed; the next read tries again", name, failed);
        } finally {
            loading.unlock();
        }
    }

    /** Called with {@link #loading} held. */
    private void loadOrKeep() {
        try {
            loadShared();
        } catch (RuntimeException failed) {
            if (shared == null) {
                throw failed;
            }
            LOG.warn("Loading the {} failed; the previous ones stay in use until the next read", name, failed);
        }
    }

    /** Called with {@link #loading} held. The count is read first: a change committed meanwhile is not included. */
    private void loadShared() {
        long changes = committedChanges.get();
        shared = new Loaded<>(loader.get(), changes);
    }

    private T readInTransaction() {
        T view;
        try {
            view = loader.get();
        } catch (RuntimeException failed) {
            Loaded<T> previous = shared;
            if (previous == null) {
                throw failed;
            }
            LOG.warn("Reading the {} inside a transaction failed; this read uses the previous ones", name, failed);
            return previous.value();
        }
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            // registered before it is bound, so that nothing stays bound to a pooled thread
            OwnView own = new OwnView(view);
            TransactionSynchronizationManager.registerSynchronization(own);
            own.resume();
        }
        return view;
    }

    /** What the current transaction has read for itself. */
    @SuppressWarnings("unchecked") // only OwnView binds a value to this object
    private @Nullable T ownView() {
        return (T) TransactionSynchronizationManager.getResource(this);
    }

    /** Binds what a transaction has read to exactly this transaction, not to one that runs while it is suspended. */
    private final class OwnView implements TransactionSynchronization {

        private final T view;

        OwnView(T view) {
            this.view = view;
        }

        @Override
        public void suspend() {
            TransactionSynchronizationManager.unbindResourceIfPossible(CommittedSnapshot.this);
        }

        @Override
        public void resume() {
            TransactionSynchronizationManager.bindResource(CommittedSnapshot.this, view);
        }

        @Override
        public void afterCommit() {
            refreshAfterCommit();
        }

        @Override
        public void afterCompletion(int status) {
            TransactionSynchronizationManager.unbindResourceIfPossible(CommittedSnapshot.this);
        }
    }
}
