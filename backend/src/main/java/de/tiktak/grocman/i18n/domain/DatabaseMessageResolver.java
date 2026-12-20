package de.tiktak.grocman.i18n.domain;

import de.tiktak.grocman.common.text.MessageResolver;
import de.tiktak.grocman.common.text.ShippedTexts;
import de.tiktak.grocman.common.text.TextPattern;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.ReentrantLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * The texts of the database (Q-I18N-1, FM-N-4); replaces the default {@code PropertiesMessageResolver} of
 * {@code common}. Reads use an immutable {@link TextSnapshot} and do not touch the database while it is current.
 *
 * <p>Refresh (W25.5): a committed change to texts or languages ({@link TextsChanged}, published inside the changing
 * transaction) only marks the snapshot as outdated, after the commit; a rolled-back change marks nothing. The next
 * read outside any transaction loads a new snapshot in a read-only transaction of its own, so the refresh never needs
 * a second connection while a request still holds one. One thread loads at a time; another reader outside a
 * transaction waits for it and then checks again: it loads once more only if the change was committed after that load
 * had started, so a request right after a committed change always sees it (read your own write). A read inside a
 * transaction while the snapshot is outdated reads the texts through that transaction once and keeps them for it, so
 * a check inside a transaction (such as the language of a profile change) sees a change committed a moment ago too;
 * it does not replace the shared snapshot (a failed read there resolves with the previous texts, but the
 * caller's transaction is then rolled back). A load that fails is logged and retried by the next read, so a failure
 * never leaves outdated texts for good.
 *
 * <p>The start-up sync ({@link ShippedTextSynchronizer}) runs when this bean is initialised: after Liquibase (the
 * repositories need the entity manager factory, which waits for it), before any other bean can resolve a text (for
 * example the shipped role names of the security bootstrap) and before the web server accepts requests.
 *
 * <p>Limit: the snapshot lives in this process. A second application instance on the same database would not notice
 * changes made through the first one until its next restart. GrocMan is deployed as a single instance.
 */
@Component
public class DatabaseMessageResolver implements MessageResolver, InitializingBean {

    private static final Logger LOG = LoggerFactory.getLogger(DatabaseMessageResolver.class);

    private final ShippedTextSynchronizer synchronizer;
    private final TextSnapshotLoader loader;
    private final Clock clock;
    /** Number of committed changes; a snapshot is current when it was loaded at this count. */
    private final AtomicLong committedChanges = new AtomicLong();
    private final ReentrantLock loading = new ReentrantLock();
    private volatile Loaded current;

    DatabaseMessageResolver(ShippedTextSynchronizer synchronizer, TextSnapshotLoader loader, Clock clock) {
        this.synchronizer = synchronizer;
        this.loader = loader;
        this.clock = clock;
    }

    /** A snapshot and the change count it reflects. */
    private record Loaded(TextSnapshot snapshot, long changes) {
    }

    /** Start-up sync of the shipped texts, then the first snapshot. */
    @Override
    public void afterPropertiesSet() {
        Instant start = clock.instant();
        synchronizer.synchronize(ShippedTexts.fromClasspath());
        refresh();
        LOG.info("Texts ready after {} ms", Duration.between(start, clock.instant()).toMillis());
    }

    /**
     * Loads a new snapshot now, waiting for a load in progress. For the start and for tests that change the tables
     * directly; call it outside any transaction.
     */
    public void refresh() {
        loading.lock();
        try {
            load();
        } finally {
            loading.unlock();
        }
    }

    /** After the commit of a change to texts or languages; immediately when published without a transaction. */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onTextsChanged(TextsChanged event) {
        committedChanges.incrementAndGet();
    }

    /** The current snapshot; reloaded first when a change was committed since it was loaded (see class comment). */
    public TextSnapshot snapshot() {
        Loaded loaded = current;
        if (loaded.changes() == committedChanges.get()) {
            return loaded.snapshot();
        }
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            return transactionSnapshot(loaded.snapshot());
        }
        loading.lock();
        try {
            if (current.changes() != committedChanges.get()) {
                loadOrKeep();
            }
            return current.snapshot();
        } finally {
            loading.unlock();
        }
    }

    /**
     * Outdated inside a transaction: the texts are read once through the caller's transaction (its connection, no
     * second one) and kept for the rest of it. They are not published as the current snapshot: they show what that
     * transaction sees, which may predate a later commit. Without transaction synchronisation they are used for this
     * read only; the synchronisation is registered before the snapshot is bound, so nothing stays bound to a pooled
     * thread. A failed read resolves with the previous snapshot, so an error message is never masked, but it does not
     * save the request: the failed read marks the caller's transaction rollback-only (on PostgreSQL the failed
     * statement aborts it as well), so that transaction fails at its commit.
     */
    private TextSnapshot transactionSnapshot(TextSnapshot previous) {
        if (TransactionSynchronizationManager.getResource(this) instanceof TextSnapshot bound) {
            return bound;
        }
        TextSnapshot loaded;
        try {
            loaded = loader.load();
        } catch (RuntimeException e) {
            LOG.warn("Reading the texts inside a transaction failed; this read uses the previous texts, the "
                    + "transaction is rolled back", e);
            return previous;
        }
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    TransactionSynchronizationManager.unbindResourceIfPossible(DatabaseMessageResolver.this);
                }
            });
            TransactionSynchronizationManager.bindResource(this, loaded);
        }
        return loaded;
    }

    private void loadOrKeep() {
        try {
            load();
        } catch (RuntimeException e) {
            LOG.warn("Reloading the texts failed; the previous texts stay in use until the next read retries", e);
        }
    }

    /** Called with {@link #loading} held. The count is read first: a change committed meanwhile triggers a reload. */
    private void load() {
        long changes = committedChanges.get();
        current = new Loaded(loader.load(), changes);
    }

    /**
     * The text in the language of {@code locale} (exact tag, then its base language, then English, among the active
     * languages); the key itself when no language has it. Placeholders are replaced literally ({@link TextPattern}).
     */
    @Override
    public String resolve(String key, Locale locale, Object... args) {
        return snapshot().text(key, locale).map(text -> TextPattern.fill(text, args)).orElse(key);
    }

    /** The active languages and English; read from the snapshot. */
    @Override
    public Set<Locale> supportedLocales() {
        return snapshot().supportedLocales();
    }

    /** The default language if it is active, else English; read from the snapshot. */
    @Override
    public Locale defaultLocale() {
        return snapshot().defaultLocale();
    }
}
