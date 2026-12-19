package de.tiktak.grocman.settings.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.tiktak.grocman.common.error.ConflictException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.security.domain.AuthenticatedUser;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.settings.persistence.SettingRepository;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.TestSettings;
import de.tiktak.grocman.testsupport.TestUsers;
import java.math.BigInteger;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * FM-SET: the in-memory snapshot (replaced after commit, not after rollback), how stored rows are interpreted at start
 * (unknown keys, invalid values, wrong scope: ignored with one WARN each), and the uniqueness of rows in the schema.
 */
@IntegrationTest
@Import(TestSettings.class)
@ExtendWith(OutputCaptureExtension.class)
class SettingsSnapshotIT {

    @Autowired
    private SettingsAdministration administration;

    @Autowired
    private SettingsService settings;

    @Autowired
    private SettingRepository repository;

    @Autowired
    private TransactionTemplate transactions;

    @Autowired
    private TestUsers users;

    @BeforeEach
    void signInAsSettingsAdministrator() {
        AuthenticatedUser admin = new AuthenticatedUser(TestUsers.SYNTHETIC_USER_ID, "settings-admin",
                Set.of(Permission.SETTINGS_ADMIN), false);
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(admin, null, admin.authorities()));
        cleanUp();
    }

    @AfterEach
    void cleanUp() {
        repository.deleteAll(repository.findAll().stream().filter(row -> row.getOwnerId() == 0L
                || row.getSettingKey().equals("general.timeZone")).toList());
        settings.loadAtStart();
    }

    @AfterEach
    void signOut() {
        SecurityContextHolder.clearContext();
    }

    @Test // FM-SET: a committed change replaces the snapshot
    void committedChange_isVisibleAtOnce() {
        administration.changeGlobalSettings(List.of(change("test.integer", BigInteger.valueOf(77), null)));

        assertThat(settings.value(TestSettings.INTEGER)).isEqualTo(77L);
    }

    @Test // FM-SET: a rolled-back change leaves the snapshot (and the database) as it was
    void rolledBackChange_isNotVisible() {
        transactions.executeWithoutResult(status -> {
            administration.changeGlobalSettings(List.of(change("test.integer", BigInteger.valueOf(88), null)));
            status.setRollbackOnly();
        });

        assertThat(settings.value(TestSettings.INTEGER)).isEqualTo(10L);
        assertThat(repository.findByOwnerIdAndSettingKey(0L, "test.integer")).isEmpty();
    }

    @Test // FM-SET: inside the writing transaction the snapshot is still the old one until the commit
    void snapshot_changesOnlyWithTheCommit() {
        transactions.executeWithoutResult(status -> {
            administration.changeGlobalSettings(List.of(change("test.integer", BigInteger.valueOf(55), null)));
            assertThat(settings.value(TestSettings.INTEGER)).isEqualTo(10L);
        });

        assertThat(settings.value(TestSettings.INTEGER)).isEqualTo(55L);
    }

    @Test // FM-SET: rows of keys no module defines are ignored with one WARN, also after several reloads
    void unknownKey_isIgnoredWithOneWarning(CapturedOutput output) {
        repository.save(Setting.global("obsolete.setting", "x"));

        settings.loadAtStart();
        settings.loadAtStart();

        assertThat(countOf(output.getOut(), "Ignoring stored setting obsolete.setting")).isEqualTo(1);
    }

    @Test // FM-SET: a stored value that no longer fits falls back to the default with a WARN without the value
    void invalidStoredValue_fallsBackToTheDefault(CapturedOutput output) {
        repository.save(Setting.global("test.integer", "4711-not-a-number"));

        settings.loadAtStart();

        assertThat(settings.value(TestSettings.INTEGER)).isEqualTo(10L);
        assertThat(output.getOut()).contains("Stored value of setting test.integer").doesNotContain("4711");
    }

    @Test // FM-SET: a row of the wrong scope is ignored
    void rowOfTheWrongScope_isIgnored() {
        long userId = users.createUser(false).id();
        repository.save(Setting.ofUser("general.timeZone", userId, "Asia/Tokyo"));

        settings.loadAtStart();

        assertThat(settings.timeZone()).isEqualTo(ZoneId.of("Europe/Berlin"));
    }

    @Test // FM-SET: the schema itself refuses a second global row of a key (user_id null), not only the code
    void secondGlobalRowOfAKey_isRefusedByTheDatabase() {
        repository.saveAndFlush(Setting.global("test.counterB", "1"));

        assertThatThrownBy(() -> repository.saveAndFlush(Setting.global("test.counterB", "2")))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test // FM-SET: one row per key and user, rows of different users side by side
    void userRows_areUniquePerUser() {
        long anna = users.createUser(false).id();
        long ben = users.createUser(false).id();
        repository.saveAndFlush(Setting.ofUser("test.userNumber", anna, "1"));
        repository.saveAndFlush(Setting.ofUser("test.userNumber", ben, "2"));

        assertThatThrownBy(() -> repository.saveAndFlush(Setting.ofUser("test.userNumber", anna, "3")))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test // Q-NF-2: the second of two transactions creating the same row waits for the first and gets 409
    void concurrentCreationOfOneRow_isAConflict() throws Exception {
        CountDownLatch firstFlushed = new CountDownLatch(1);
        CountDownLatch secondStarted = new CountDownLatch(1);
        CompletableFuture<Void> first = CompletableFuture.runAsync(() -> transactions.executeWithoutResult(status -> {
            repository.save(Setting.global("test.counterA", "1"));
            SettingRows.flush(repository);
            firstFlushed.countDown();
            await(secondStarted);
            pause();
        }));
        await(firstFlushed);

        assertThatThrownBy(() -> transactions.executeWithoutResult(status -> {
            secondStarted.countDown();
            repository.save(Setting.global("test.counterA", "2"));
            SettingRows.flush(repository);
        })).isInstanceOfSatisfying(ConflictException.class,
                conflict -> assertThat(conflict.getCode()).isEqualTo(ErrorCodes.CONCURRENT_MODIFICATION));
        first.get(30, TimeUnit.SECONDS);
        assertThat(repository.findByOwnerIdAndSettingKey(0L, "test.counterA")).get()
                .extracting(Setting::getSettingValue).isEqualTo("1");
    }

    private static SettingChange change(String key, Object value, Long version) {
        return new SettingChange(key, true, value, version);
    }

    private static int countOf(String text, String part) {
        return text.split(java.util.regex.Pattern.quote(part), -1).length - 1;
    }

    private static void await(CountDownLatch latch) {
        try {
            assertThat(latch.await(30, TimeUnit.SECONDS)).isTrue();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    /** Gives the second transaction time to run into the lock of the first. */
    private static void pause() {
        try {
            Thread.sleep(500);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }
}
