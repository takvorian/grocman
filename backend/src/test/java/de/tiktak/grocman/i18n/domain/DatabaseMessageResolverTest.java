package de.tiktak.grocman.i18n.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import de.tiktak.grocman.common.text.LanguageCode;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.mockito.stubbing.Answer;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** Q-I18N-1, W25.5: the snapshot follows committed changes, also when loading it fails once. */
class DatabaseMessageResolverTest {

    private static final String KEY = "server.i18nTest.message";

    private final TextSnapshotLoader loader = mock(TextSnapshotLoader.class);
    private final List<Thread> readers = new ArrayList<>();
    private final DatabaseMessageResolver resolver = new DatabaseMessageResolver(mock(ShippedTextSynchronizer.class),
            loader, Clock.systemUTC());

    @Test // W25.5 (review L4): a refresh that fails is retried at the next read instead of keeping the old texts
    void failedRefresh_isRetried() {
        when(loader.load()).thenReturn(snapshot("Old"))
                .thenThrow(new DataAccessResourceFailureException("database unavailable"))
                .thenReturn(snapshot("New"));
        resolver.afterPropertiesSet();

        resolver.onTextsChanged(new TextsChanged());

        assertThat(resolver.resolve(KEY, Locale.ENGLISH)).isEqualTo("Old");
        assertThat(resolver.resolve(KEY, Locale.ENGLISH)).isEqualTo("New");
        assertThat(resolver.resolve(KEY, Locale.ENGLISH)).isEqualTo("New");
    }

    @Test // W25.5, W23.5: an outdated snapshot inside a transaction is read once through it, kept for it, not shared
    void outdatedInsideATransaction_readsOnceForThatTransaction() {
        when(loader.load()).thenReturn(snapshot("Old"), snapshot("Inside"), snapshot("Shared"));
        resolver.afterPropertiesSet();
        resolver.onTextsChanged(new TextsChanged());

        inTransaction(() -> {
            assertThat(resolver.resolve(KEY, Locale.ENGLISH)).isEqualTo("Inside");
            assertThat(resolver.resolve(KEY, Locale.ENGLISH)).isEqualTo("Inside");
        });

        assertThat(resolver.resolve(KEY, Locale.ENGLISH)).isEqualTo("Shared");
        verify(loader, times(3)).load();
    }

    @Test // W25.5: a failed read inside a transaction resolves with the previous texts; the next read tries again
    void failedReadInsideATransaction_resolvesWithThePreviousTexts() {
        when(loader.load()).thenReturn(snapshot("Old"))
                .thenThrow(new DataAccessResourceFailureException("database unavailable"))
                .thenReturn(snapshot("New"));
        resolver.afterPropertiesSet();
        resolver.onTextsChanged(new TextsChanged());

        inTransaction(() -> assertThat(resolver.resolve(KEY, Locale.ENGLISH)).isEqualTo("Old"));

        assertThat(resolver.resolve(KEY, Locale.ENGLISH)).isEqualTo("New");
    }

    @Test // W25.5: a current snapshot is used inside a transaction without reading anything
    void currentInsideATransaction_readsNothing() {
        when(loader.load()).thenReturn(snapshot("Old"));
        resolver.afterPropertiesSet();

        inTransaction(() -> assertThat(resolver.resolve(KEY, Locale.ENGLISH)).isEqualTo("Old"));

        verify(loader, times(1)).load();
    }

    @Test // W25.5: without transaction synchronisation the texts read are used once and nothing stays bound
    void outdatedInATransactionWithoutSynchronisation_bindsNothing() {
        when(loader.load()).thenReturn(snapshot("Old"), snapshot("Inside"), snapshot("Again"));
        resolver.afterPropertiesSet();
        resolver.onTextsChanged(new TextsChanged());
        TransactionSynchronizationManager.setActualTransactionActive(true);
        try {
            assertThat(resolver.resolve(KEY, Locale.ENGLISH)).isEqualTo("Inside");
            assertThat(TransactionSynchronizationManager.getResourceMap()).isEmpty();
            assertThat(resolver.resolve(KEY, Locale.ENGLISH)).isEqualTo("Again");
        } finally {
            TransactionSynchronizationManager.clear();
        }
    }

    /** Runs the action as if inside a transaction and completes it afterwards, like the transaction manager. */
    private static void inTransaction(Runnable action) {
        TransactionSynchronizationManager.initSynchronization();
        TransactionSynchronizationManager.setActualTransactionActive(true);
        try {
            action.run();
        } finally {
            TransactionSynchronizationManager.getSynchronizations()
                    .forEach(sync -> sync.afterCompletion(TransactionSynchronization.STATUS_COMMITTED));
            TransactionSynchronizationManager.clear();
        }
    }

    @Test // W25.5 (review N1): a reader waits for a load in progress; a load that started before a commit is not enough
    void readerWaitsForALoadInProgress_andReloadsWhenItStartedBeforeTheCommit() throws Exception {
        CountDownLatch loadStarted = new CountDownLatch(1);
        CountDownLatch releaseLoad = new CountDownLatch(1);
        when(loader.load()).thenReturn(snapshot("Old"))
                .thenAnswer(blockedLoad(loadStarted, releaseLoad, "Before second commit"))
                .thenReturn(snapshot("After second commit"));
        resolver.afterPropertiesSet();
        resolver.onTextsChanged(new TextsChanged());

        FutureTask<String> first = read();
        loadStarted.await(1, TimeUnit.MINUTES);
        resolver.onTextsChanged(new TextsChanged());
        FutureTask<String> second = read();
        awaitBlockedOrDone(second);
        releaseLoad.countDown();

        assertThat(first.get(1, TimeUnit.MINUTES)).isEqualTo("Before second commit");
        assertThat(second.get(1, TimeUnit.MINUTES)).isEqualTo("After second commit");
        verify(loader, times(3)).load();
    }

    @Test // W25.5 (review N1): a reader waiting for a load that covers the change does not load again
    void readerWaitingForACoveringLoad_doesNotLoadAgain() throws Exception {
        CountDownLatch loadStarted = new CountDownLatch(1);
        CountDownLatch releaseLoad = new CountDownLatch(1);
        when(loader.load()).thenReturn(snapshot("Old")).thenAnswer(blockedLoad(loadStarted, releaseLoad, "New"));
        resolver.afterPropertiesSet();
        resolver.onTextsChanged(new TextsChanged());

        FutureTask<String> first = read();
        loadStarted.await(1, TimeUnit.MINUTES);
        FutureTask<String> second = read();
        awaitBlockedOrDone(second);
        releaseLoad.countDown();

        assertThat(first.get(1, TimeUnit.MINUTES)).isEqualTo("New");
        assertThat(second.get(1, TimeUnit.MINUTES)).isEqualTo("New");
        verify(loader, times(2)).load();
    }

    /** Starts a reader thread. */
    private FutureTask<String> read() {
        FutureTask<String> task = new FutureTask<>(() -> resolver.resolve(KEY, Locale.ENGLISH));
        Thread thread = new Thread(task);
        readers.add(thread);
        thread.start();
        return task;
    }

    /** Waits until the last reader is parked (waiting for the lock) or finished. */
    private void awaitBlockedOrDone(FutureTask<String> task) throws InterruptedException {
        Thread thread = readers.getLast();
        long deadline = System.nanoTime() + TimeUnit.MINUTES.toNanos(1);
        while (!task.isDone() && thread.getState() != Thread.State.WAITING && System.nanoTime() < deadline) {
            Thread.onSpinWait();
        }
    }

    private static Answer<TextSnapshot> blockedLoad(CountDownLatch started, CountDownLatch release, String text) {
        return invocation -> {
            started.countDown();
            release.await(1, TimeUnit.MINUTES);
            return snapshot(text);
        };
    }

    private static TextSnapshot snapshot(String text) {
        return new TextSnapshot(Set.of(LanguageCode.FALLBACK), LanguageCode.FALLBACK,
                List.of(new TextRow(KEY, LanguageCode.FALLBACK, text)));
    }
}
