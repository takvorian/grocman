package de.tiktak.grocman.settings.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;

import de.tiktak.grocman.settings.persistence.SettingRepository;
import java.time.ZoneId;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** FM-SET: the snapshot is loaded at the first read if needed and survives a failing reload after a commit. */
class SettingsServiceTest {

    private static final StoredSetting TOKYO = new StoredSetting("general.timeZone", "Asia/Tokyo",
            SettingScope.GLOBAL, null);
    private static final StoredSetting LIMA = new StoredSetting("general.timeZone", "America/Lima",
            SettingScope.GLOBAL, null);

    private final SettingRepository repository = mock(SettingRepository.class);
    private final SettingsService settings = new SettingsService(repository,
            new SettingRegistry(List.of(GeneralSettings.TIME_ZONE)),
            SecretCipher.forConfiguredKey("unit-test-key-0123456789abcdefghij", false));

    @AfterEach
    void clearSynchronization() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test // a bean that reads a setting before the start-up load gets the stored value, not the default
    void readBeforeTheFirstLoad_loadsTheStoredValue() {
        doReturn(List.of(TOKYO)).when(repository).findAllStored(anyString());

        assertThat(settings.timeZone()).isEqualTo(ZoneId.of("Asia/Tokyo"));
    }

    @Test // without any loaded snapshot a failing load is an error, never silently the default
    void failingFirstLoad_isAnError() {
        doThrow(new DataAccessResourceFailureException("down")).when(repository).findAllStored(anyString());

        assertThatThrownBy(settings::timeZone).isInstanceOf(DataAccessResourceFailureException.class);
    }

    @Test // a failing reload after the commit neither fails the committed change nor keeps the old values for good
    void failingReloadAfterCommit_isRetriedAtTheNextRead() {
        doReturn(List.of(TOKYO)).when(repository).findAllStored(anyString());
        settings.loadAtStart();
        TransactionSynchronizationManager.initSynchronization();
        settings.reloadAfterCommit();
        doThrow(new DataAccessResourceFailureException("down")).when(repository).findAllStored(anyString());

        assertThatNoException().isThrownBy(() -> TransactionSynchronizationManager.getSynchronizations()
                .forEach(TransactionSynchronization::afterCommit));
        assertThat(settings.timeZone()).isEqualTo(ZoneId.of("Asia/Tokyo"));

        doReturn(List.of(LIMA)).when(repository).findAllStored(anyString());
        assertThat(settings.timeZone()).isEqualTo(ZoneId.of("America/Lima"));
    }
}
