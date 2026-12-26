package de.tiktak.grocman.masterdata.domain;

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
import de.tiktak.grocman.masterdata.persistence.ShippedDataRepository;
import de.tiktak.grocman.masterdata.persistence.UnitConversionRepository;
import de.tiktak.grocman.masterdata.persistence.UnitRepository;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

/** Q-I18N-7, FM-U-7: instances starting at once on an empty database: a loser repeats its attempt, changes nothing. */
class UnitsBootstrapTest {

    private final ShippedDataRepository shippedData = mock(ShippedDataRepository.class);
    private final UnitRepository units = mock(UnitRepository.class);
    private final UnitConversionRepository conversions = mock(UnitConversionRepository.class);
    private final PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
    private final UnitsBootstrap bootstrap = new UnitsBootstrap(shippedData, units, conversions,
            new InstallationLanguage(new PropertiesMessageResolver(), "en"),
            new StartupAttempts(transactions, StartupAttempts.MAX_ATTEMPTS, duration -> { }));

    UnitsBootstrapTest() {
        when(transactions.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
    }

    @Test
    void lostRace_isRepeatedAndFindsTheData() {
        when(shippedData.existsByDataSet(ShippedDataSet.UNITS)).thenReturn(false, true);
        when(shippedData.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("duplicate data set"));

        bootstrap.initialize();

        verify(shippedData, times(2)).existsByDataSet(ShippedDataSet.UNITS);
        verify(units, never()).save(any());
        verify(transactions, times(1)).rollback(any());
    }

    @Test
    void otherFailure_failsTheStartAtOnce() {
        when(shippedData.existsByDataSet(ShippedDataSet.UNITS)).thenThrow(new IllegalArgumentException("broken"));

        assertThatThrownBy(bootstrap::initialize).isInstanceOf(IllegalArgumentException.class);
        verify(shippedData, times(1)).existsByDataSet(ShippedDataSet.UNITS);
    }
}
