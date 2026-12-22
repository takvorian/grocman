package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.text.MessageResolver;
import de.tiktak.grocman.masterdata.persistence.ContainerTypeRepository;
import de.tiktak.grocman.masterdata.persistence.ShippedDataRepository;
import de.tiktak.grocman.masterdata.persistence.UnitConversionRepository;
import de.tiktak.grocman.masterdata.persistence.UnitRepository;
import de.tiktak.grocman.testsupport.TestDatabaseInitializer;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Q-I18N-7, FM-U-7: instances installing at the same time on an empty database create the shipped units and global
 * conversions exactly once, on H2, MariaDB and PostgreSQL. Runs on a database of its own, because it deletes and
 * re-creates the shipped units, which other tests of the shared database reference (like {@code SecurityFirstStartIT};
 * the database of {@code OwnDatabaseIntegrationTest} belongs to the last-administrator tests).
 */
@SpringBootTest
@ActiveProfiles("test")
@ContextConfiguration(initializers = UnitsFirstStartIT.UnitsFirstStartDatabase.class)
class UnitsFirstStartIT {

    private static final int PARALLEL_STARTS = 8;
    private static final int ROUNDS = 3;

    /** The database of this test only. */
    public static class UnitsFirstStartDatabase extends TestDatabaseInitializer {

        public UnitsFirstStartDatabase() {
            super("grocman_units_first_start");
        }
    }

    @Autowired
    private UnitsBootstrap bootstrap;

    @Autowired
    private UnitRepository units;

    @Autowired
    private UnitConversionRepository conversions;

    @Autowired
    private ContainerTypeRepository containerTypes;

    @Autowired
    private ShippedDataRepository shippedData;

    @Autowired
    private MessageResolver messages;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Test // Q-I18N-7, FM-U-7
    void concurrentFirstInstallations_createTheShippedDataOnce() throws Exception {
        for (int round = 0; round < ROUNDS; round++) {
            emptyMasterData();
            parallelStarts();

            transactions().executeWithoutResult(status ->
                    ShippedUnitsCheck.assertComplete(units, conversions, shippedData, messages));
        }
    }

    /** Deletes every container type, conversion and unit and the marker, as if the database were new. */
    private void emptyMasterData() {
        transactions().executeWithoutResult(status -> {
            containerTypes.deleteAll();
            conversions.deleteAll();
            containerTypes.flush();
            conversions.flush();
            units.deleteAll();
            shippedData.deleteAll();
        });
    }

    private void parallelStarts() throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        try (ExecutorService executor = Executors.newFixedThreadPool(PARALLEL_STARTS)) {
            List<Future<?>> starts = IntStream.range(0, PARALLEL_STARTS).<Future<?>>mapToObj(index ->
                    executor.submit(() -> {
                        start.await();
                        bootstrap.initialize();
                        return null;
                    })).toList();
            start.countDown();
            for (Future<?> finished : starts) {
                finished.get();
            }
        }
    }

    private TransactionTemplate transactions() {
        return new TransactionTemplate(transactionManager);
    }
}
