package de.tiktak.grocman.setting.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;

import de.tiktak.grocman.security.domain.AuthenticatedUser;
import de.tiktak.grocman.security.domain.CurrentUser;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.setting.persistence.SettingRepository;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.TestSettings;
import de.tiktak.grocman.testsupport.TestUsers;
import java.math.BigInteger;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * FM-SET, Q-NF-5: a saved setting applies from the answer on and is never replaced by older values, whatever
 * transaction reads it and whatever fails. The order of events is forced where the values are loaded: a settings
 * service of the test's own reads the real table through a repository that can be held or fail. "Older transaction"
 * is one of isolation {@code REPEATABLE_READ} (MariaDB's default, and the isolation of the stock pages on every
 * database) that has fixed what it sees before the change is committed.
 */
@IntegrationTest
@Import(TestSettings.class)
class SettingsSnapshotRacesIT {

    /** Only for a test that got stuck: no result depends on it. */
    private static final long WAIT_SECONDS = 60;
    private static final int FIRST = 41;
    private static final int SECOND = 42;
    private static final int THIRD = 43;
    private static final Runnable NOTHING = () -> { };

    /** The kinds of settings that are read from the snapshot. */
    private enum Kind {
        GLOBAL("test.integer") {
            @Override
            String read(SettingsService settings, long userId) {
                return settings.value(TestSettings.INTEGER).toString();
            }
        },
        USER("test.userNumber") {
            @Override
            String read(SettingsService settings, long userId) {
                return settings.userValue(TestSettings.USER_NUMBER, userId).orElseThrow().toString();
            }
        },
        SECRET("test.apiKey") {
            @Override
            String read(SettingsService settings, long userId) {
                return settings.secret(TestSettings.SECRET).orElseThrow();
            }
        };

        private final String key;

        Kind(String key) {
            this.key = key;
        }

        abstract String read(SettingsService settings, long userId);

        Object apiValue(int number) {
            return this == SECRET ? Integer.toString(number) : BigInteger.valueOf(number);
        }
    }

    @Autowired
    private SettingRepository repository;

    @Autowired
    private SettingRegistry registry;

    @Autowired
    private SecretCipher cipher;

    @Autowired
    private CurrentUser currentUser;

    @Autowired
    private SettingsService sharedSettings;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private TestUsers users;

    private final AtomicInteger loads = new AtomicInteger();
    /** Run once by the next load: before it reads, and when it has read but not answered yet. */
    private final AtomicReference<Runnable> beforeReading = new AtomicReference<>(NOTHING);
    private final AtomicReference<Runnable> afterReading = new AtomicReference<>(NOTHING);
    private SettingsService settings;
    private SettingsAdministration administration;
    private long userId;

    @BeforeEach
    void ownSettingsServiceOnTheRealTable() {
        userId = users.createUser(false).id();
        AuthenticatedUser admin = new AuthenticatedUser(userId, "settings-admin", Set.of(Permission.SETTINGS_ADMIN),
                false);
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(admin, null, admin.authorities()));
        deleteRows();
        SettingRepository observed = mock(SettingRepository.class, delegatesTo(repository));
        doAnswer(call -> {
            loads.incrementAndGet();
            beforeReading.getAndSet(NOTHING).run();
            List<StoredSetting> read = repository.findAllStored(call.getArgument(0));
            afterReading.getAndSet(NOTHING).run();
            return read;
        }).when(observed).findAllStored(anyString());
        settings = new SettingsService(observed, registry, cipher);
        administration = new SettingsAdministration(observed, registry, settings, cipher, currentUser);
        settings.loadAtStart();
    }

    @AfterEach
    void restoreSettings() {
        SecurityContextHolder.clearContext();
        deleteRows();
        sharedSettings.loadAtStart();
    }

    @ParameterizedTest // FM-SET, Q-NF-5: a reader older than the commit asks while the change is being loaded
    @EnumSource(Kind.class)
    void olderTransactionReadingDuringTheReload_leavesTheNewValueInForce(Kind kind) throws Exception {
        change(kind, FIRST);
        OlderTransaction older = new OlderTransaction(kind);
        beforeReading.set(older::readOrRunIntoALock);

        change(kind, SECOND);
        older.end();

        assertThat(read(kind)).isEqualTo(text(SECOND));
        assertThat(older.seen()).as("one view, its own").containsExactly(text(FIRST), text(FIRST));
    }

    @ParameterizedTest // FM-SET: the reload after the commit failed, the first retry comes from an older transaction
    @EnumSource(Kind.class)
    void olderTransactionReadingAfterAFailedReload_leavesTheNewValueInForce(Kind kind) throws Exception {
        change(kind, FIRST);
        OlderTransaction older = new OlderTransaction(kind);
        beforeReading.set(SettingsSnapshotRacesIT::fail);

        change(kind, SECOND);
        older.readOrRunIntoALock();
        String meanwhile = read(kind);
        older.end();

        assertThat(meanwhile).isEqualTo(text(SECOND));
        assertThat(read(kind)).isEqualTo(text(SECOND));
        assertThat(older.seen()).as("one view, its own").containsExactly(text(FIRST), text(FIRST));
    }

    @Test // FM-SET: after a failed reload, readers inside transactions see the change and bring it back for everybody
    void failedReload_isMadeUpForByReadersInsideTransactions() {
        change(Kind.GLOBAL, FIRST);
        beforeReading.set(SettingsSnapshotRacesIT::fail);
        change(Kind.GLOBAL, SECOND);

        String first = repeatableRead().execute(status -> {
            String value = read(Kind.GLOBAL);
            beforeReading.set(SettingsSnapshotRacesIT::fail); // the attempt after this transaction fails too
            return value;
        });
        String second = repeatableRead().execute(status -> read(Kind.GLOBAL));
        int loadsUntilThen = loads.get();
        String third = repeatableRead().execute(status -> read(Kind.GLOBAL));

        assertThat(List.of(first, second, third)).containsOnly(text(SECOND));
        assertThat(loads).as("the shared values are current again").hasValue(loadsUntilThen);
    }

    @Test // FM-SET: an older transaction that ends brings the values of the commit, not its own view
    void endOfAnOlderTransaction_loadsWhatIsCommitted() throws Exception {
        change(Kind.GLOBAL, FIRST);
        OlderTransaction older = new OlderTransaction(Kind.GLOBAL);
        beforeReading.set(SettingsSnapshotRacesIT::fail);
        change(Kind.GLOBAL, SECOND);
        older.readOrRunIntoALock();

        older.end();
        int loadsUntilThen = loads.get();

        assertThat(read(Kind.GLOBAL)).isEqualTo(text(SECOND));
        assertThat(loads).as("loaded at the end of that transaction").hasValue(loadsUntilThen);
    }

    @Test // FM-SET: a value that was never committed is not published, also when the snapshot is outdated
    void uncommittedValue_isNeverPublished() {
        change(Kind.GLOBAL, FIRST);
        beforeReading.set(SettingsSnapshotRacesIT::fail);
        change(Kind.GLOBAL, SECOND);

        repeatableRead().executeWithoutResult(status -> {
            changeInTransaction(Kind.GLOBAL, THIRD);
            assertThat(read(Kind.GLOBAL)).as("its own view").isEqualTo(text(THIRD));
            status.setRollbackOnly();
        });

        assertThat(read(Kind.GLOBAL)).isEqualTo(text(SECOND));
    }

    @Test // FM-SET: a second change committed while the first is being loaded wins, for the very next read
    void changeDuringAReload_endsAtTheNewest() throws Exception {
        change(Kind.GLOBAL, FIRST);
        AtomicReference<FutureTask<String>> next = new AtomicReference<>();
        SecurityContext user = SecurityContextHolder.getContext();
        afterReading.set(() -> {
            FutureTask<String> changeAndRead = new FutureTask<>(() -> {
                SecurityContextHolder.setContext(user);
                change(Kind.GLOBAL, THIRD);
                return read(Kind.GLOBAL);
            });
            next.set(changeAndRead);
            Thread thread = start(changeAndRead);
            awaitUntil(() -> changeAndRead.isDone() || isStoredAs(THIRD) && isWaiting(thread));
        });

        change(Kind.GLOBAL, SECOND);

        assertThat(next.get().get(WAIT_SECONDS, TimeUnit.SECONDS)).isEqualTo(text(THIRD));
        assertThat(read(Kind.GLOBAL)).isEqualTo(text(THIRD));
    }

    /** A transaction that has fixed what it sees, in a thread of its own; it reads the setting twice. */
    private final class OlderTransaction {

        private final AtomicBoolean mayRead = new AtomicBoolean();
        private final CountDownLatch hasRead = new CountDownLatch(1);
        private final CountDownLatch mayEnd = new CountDownLatch(1);
        private final FutureTask<List<String>> task;
        private final Thread thread;

        OlderTransaction(Kind kind) throws InterruptedException {
            CountDownLatch viewFixed = new CountDownLatch(1);
            task = new FutureTask<>(() -> repeatableRead().execute(status -> {
                repository.count();
                viewFixed.countDown();
                awaitUntil(mayRead::get); // stays runnable: a waiting thread is one that ran into a lock
                String first = read(kind);
                hasRead.countDown();
                await(mayEnd);
                return List.of(first, read(kind));
            }));
            thread = start(task);
            assertThat(viewFixed.await(WAIT_SECONDS, TimeUnit.SECONDS)).isTrue();
        }

        /** Returns when it has read the setting, or waits for the reload that runs meanwhile. */
        void readOrRunIntoALock() {
            mayRead.set(true);
            awaitUntil(() -> hasRead.getCount() == 0 || task.isDone() || isWaiting(thread));
        }

        void end() throws Exception {
            mayEnd.countDown();
            seen();
        }

        List<String> seen() throws Exception {
            return task.get(WAIT_SECONDS, TimeUnit.SECONDS);
        }
    }

    /** Saves the setting as the endpoint does: in one transaction, with the version it has now. */
    private void change(Kind kind, int number) {
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> changeInTransaction(kind, number));
    }

    private void changeInTransaction(Kind kind, int number) {
        long owner = kind == Kind.USER ? userId : Setting.GLOBAL_OWNER;
        Long version = repository.findByOwnerIdAndSettingKey(owner, kind.key).map(Setting::getVersion).orElse(null);
        List<SettingChange> changes = List.of(new SettingChange(kind.key, true, kind.apiValue(number), version));
        if (kind == Kind.USER) {
            administration.changeUserSettings(changes);
        } else {
            administration.changeGlobalSettings(changes);
        }
    }

    private String read(Kind kind) {
        return kind.read(settings, userId);
    }

    /** Read as a projection: an entity would come from the persistence context of the calling transaction. */
    private boolean isStoredAs(int number) {
        return repository.findAllStored(SettingsService.VIEW_PREFIX + "%").stream()
                .anyMatch(row -> row.key().equals(Kind.GLOBAL.key) && row.value().equals(text(number)));
    }

    private TransactionTemplate repeatableRead() {
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        template.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
        return template;
    }

    private void deleteRows() {
        Set<String> keys = Set.of(Kind.GLOBAL.key, Kind.USER.key, Kind.SECRET.key);
        repository.deleteAll(repository.findAll().stream().filter(row -> keys.contains(row.getSettingKey())).toList());
    }

    private static String text(int number) {
        return Integer.toString(number);
    }

    private static void fail() {
        throw new DataAccessResourceFailureException("the database does not answer");
    }

    private static Thread start(Runnable task) {
        Thread thread = new Thread(task);
        thread.setDaemon(true);
        thread.start();
        return thread;
    }

    private static boolean isWaiting(Thread thread) {
        return thread.getState() == Thread.State.BLOCKED || thread.getState() == Thread.State.WAITING;
    }

    private static void await(CountDownLatch latch) {
        try {
            assertThat(latch.await(WAIT_SECONDS, TimeUnit.SECONDS)).isTrue();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(interrupted);
        }
    }

    private static void awaitUntil(BooleanSupplier condition) {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(WAIT_SECONDS);
        while (!condition.getAsBoolean()) {
            assertThat(System.nanoTime()).as("the awaited state never came").isLessThan(deadline);
            Thread.onSpinWait();
        }
    }
}
