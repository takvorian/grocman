package de.tiktak.grocman.common.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.tiktak.grocman.i18n.api.TextFixtures;
import de.tiktak.grocman.i18n.domain.DatabaseMessageResolver;
import de.tiktak.grocman.i18n.domain.TextChange;
import de.tiktak.grocman.i18n.domain.TextMaintenanceService;
import de.tiktak.grocman.i18n.persistence.UiTextRepository;
import de.tiktak.grocman.security.domain.AuthenticatedUser;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.setting.domain.Setting;
import de.tiktak.grocman.setting.domain.SettingChange;
import de.tiktak.grocman.setting.domain.SettingsAdministration;
import de.tiktak.grocman.setting.domain.SettingsService;
import de.tiktak.grocman.setting.persistence.SettingRepository;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.LostCommitAnswers;
import de.tiktak.grocman.testsupport.TestSettings;
import de.tiktak.grocman.testsupport.TestUsers;
import java.math.BigInteger;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.UnexpectedRollbackException;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * FM-SET, Q-NF-5, W25.5: whatever becomes of the answer to a commit, a change the database has stored is read by
 * everybody from then on. With the real transaction manager, whose verdict about a lost answer is "rolled back".
 */
@IntegrationTest
@Import({TestSettings.class, TextFixtures.class, LostCommitAnswers.class})
class CommitOutcomesIT {

    private static final long OLD = 41;
    private static final long NEW = 42;
    private static final String TEXT_KEY = "server.error.TEST_RULE";
    private static final String NEW_TEXT = "Neu {0} {1}";

    @Autowired
    private SettingRepository rows;
    @Autowired
    private SettingsService settings;
    @Autowired
    private SettingsAdministration administration;
    @Autowired
    private UiTextRepository textRows;
    @Autowired
    private TextMaintenanceService maintenance;
    @Autowired
    private DatabaseMessageResolver texts;
    @Autowired
    private TextFixtures fixtures;
    @Autowired
    private TransactionTemplate transaction;
    @Autowired
    private TestUsers users;

    @BeforeEach
    void signIn() {
        AuthenticatedUser admin = new AuthenticatedUser(users.createUser(false).id(), "settings-admin",
                Set.of(Permission.SETTINGS_ADMIN), false);
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(admin, null, admin.authorities()));
        deleteRow();
        saveSetting(OLD);
        assertThat(settings.value(TestSettings.INTEGER)).isEqualTo(OLD);
    }

    @AfterEach
    void restore() {
        SecurityContextHolder.clearContext();
        deleteRow();
        settings.loadAtStart();
        fixtures.restore();
    }

    @Test // FM-SET, Q-NF-5: the change is stored although the transaction manager reports a rollback
    void lostAnswer_appliesTheStoredSetting() {
        AtomicInteger reported = new AtomicInteger();

        assertThatThrownBy(() -> transaction.executeWithoutResult(status -> {
            saveSetting(NEW);
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int outcome) {
                    reported.set(outcome);
                }
            });
            LostCommitAnswers.loseNext();
        })).isInstanceOf(DataAccessException.class);

        assertThat(reported).as("what makes this case special").hasValue(TransactionSynchronization.STATUS_ROLLED_BACK);
        assertThat(settings.value(TestSettings.INTEGER)).isEqualTo(NEW);
    }

    @Test // W25.5: the same for a text
    void lostAnswer_showsTheStoredText() {
        assertThatThrownBy(() -> transaction.executeWithoutResult(status -> {
            saveText();
            LostCommitAnswers.loseNext();
        })).isInstanceOf(DataAccessException.class);

        assertThat(text()).isEqualTo(NEW_TEXT);
    }

    @Test // FM-SET: something else that fails after the commit keeps the change from nobody
    void otherFailureAfterTheCommit_appliesTheSetting() {
        assertThatThrownBy(() -> transaction.executeWithoutResult(status -> {
            failAfterCommit();
            saveSetting(NEW);
        })).hasMessage("other");

        assertThat(settings.value(TestSettings.INTEGER)).isEqualTo(NEW);
    }

    @Test // W25.5: the same for a text
    void otherFailureAfterTheCommit_showsTheText() {
        assertThatThrownBy(() -> transaction.executeWithoutResult(status -> {
            failAfterCommit();
            saveText();
        })).hasMessage("other");

        assertThat(text()).isEqualTo(NEW_TEXT);
    }

    @Test // W25.5: JPA begins the commit of a transaction that a joined one has marked, and rolls it back only then
    void commitOfAMarkedTransaction_keepsTheStoredText() {
        String before = text();

        assertThatThrownBy(() -> transaction.executeWithoutResult(status -> {
            saveText();
            assertThatThrownBy(() -> transaction.executeWithoutResult(joined -> {
                throw new IllegalArgumentException("marks the whole transaction");
            })).isInstanceOf(IllegalArgumentException.class);
        })).isInstanceOf(UnexpectedRollbackException.class);

        assertThat(text()).isEqualTo(before).isNotEqualTo(NEW_TEXT);
    }

    private static void failAfterCommit() {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                throw new IllegalStateException("other");
            }
        });
    }

    private void saveSetting(long value) {
        String key = TestSettings.INTEGER.key();
        Long version = rows.findByOwnerIdAndSettingKey(0, key).map(Setting::getVersion).orElse(null);
        administration.changeGlobalSettings(
                List.of(new SettingChange(key, true, BigInteger.valueOf(value), version)));
    }

    private void saveText() {
        long version = textRows.findAllWithLanguage().stream()
                .filter(row -> row.getTextKey().equals(TEXT_KEY) && row.getLanguage().getCode().equals("de"))
                .findFirst().orElseThrow().getVersion();
        maintenance.save(List.of(new TextChange(TEXT_KEY, "de", NEW_TEXT, version)));
    }

    private String text() {
        return texts.snapshot().text(TEXT_KEY, Locale.GERMAN).orElseThrow();
    }

    private void deleteRow() {
        rows.findByOwnerIdAndSettingKey(0, TestSettings.INTEGER.key()).ifPresent(rows::delete);
    }
}
