package de.tiktak.grocman.keys.domain;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import de.tiktak.grocman.common.domain.StartupAttempts;
import de.tiktak.grocman.common.text.InstallationLanguage;
import de.tiktak.grocman.common.text.PropertiesMessageResolver;
import de.tiktak.grocman.keys.persistence.BookingKeyRepository;
import de.tiktak.grocman.keys.persistence.KeyTypeRepository;
import org.junit.jupiter.api.Test;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

/** Q-I18N-7: instances starting at once on an empty database: a loser repeats its attempt and changes nothing. */
class KeysBootstrapTest {

    private final KeyTypeRepository keyTypes = mock(KeyTypeRepository.class);
    private final BookingKeyRepository keys = mock(BookingKeyRepository.class);
    private final PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
    private final KeysBootstrap bootstrap = new KeysBootstrap(keyTypes, keys,
            new InstallationLanguage(new PropertiesMessageResolver(), "en"),
            new StartupAttempts(transactions, StartupAttempts.MAX_ATTEMPTS, duration -> { }));

    KeysBootstrapTest() {
        when(transactions.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
    }

    @Test
    void concurrentInstallation_isRetriedOnceAndFindsTheData() {
        when(keyTypes.existsByShippedKeyIsNotNull()).thenReturn(false, true);
        when(keyTypes.save(any())).thenThrow(new DataIntegrityViolationException("duplicate shipped key"));

        bootstrap.initialize();

        verify(keyTypes, times(2)).existsByShippedKeyIsNotNull();
        verify(keyTypes, times(1)).save(any());
        verify(transactions, times(1)).rollback(any());
    }

    @Test
    void lockFailureOfTheRace_isRetriedToo() {
        when(keyTypes.existsByShippedKeyIsNotNull()).thenThrow(new CannotAcquireLockException("deadlock"))
                .thenReturn(true);

        bootstrap.initialize();

        verify(keyTypes, never()).save(any());
    }

    @Test
    void losingTwice_isRetriedUntilTheDataIsThere() {
        when(keyTypes.existsByShippedKeyIsNotNull()).thenReturn(false, false, true);
        when(keyTypes.save(any())).thenThrow(new DataIntegrityViolationException("duplicate shipped key"));

        bootstrap.initialize();

        verify(keyTypes, times(3)).existsByShippedKeyIsNotNull();
        verify(transactions, times(2)).rollback(any());
    }

    @Test
    void otherFailure_failsTheStartAtOnce() {
        when(keyTypes.existsByShippedKeyIsNotNull()).thenThrow(new IllegalArgumentException("broken"));

        assertThatThrownBy(bootstrap::initialize).isInstanceOf(IllegalArgumentException.class);
        verify(keyTypes, times(1)).existsByShippedKeyIsNotNull();
    }
}
