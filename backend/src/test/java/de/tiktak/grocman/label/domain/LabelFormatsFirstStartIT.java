package de.tiktak.grocman.label.domain;

import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.label.persistence.LabelFormatRepository;
import de.tiktak.grocman.masterdata.persistence.ShippedDataRepository;
import de.tiktak.grocman.testsupport.ParallelRequests;
import de.tiktak.grocman.testsupport.TestDatabaseInitializer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;

/**
 * Q-I18N-7, FM-QR-5: instances installing at the same time create the shipped label formats exactly once, on H2,
 * MariaDB and PostgreSQL. A database of its own, because it deletes the shipped formats.
 */
@SpringBootTest
@ActiveProfiles("test")
@ContextConfiguration(initializers = LabelFormatsFirstStartIT.LabelFormatsFirstStartDatabase.class)
class LabelFormatsFirstStartIT {

    private static final int PARALLEL_STARTS = 8;
    private static final int ROUNDS = 3;

    /** The database of this test only. */
    public static class LabelFormatsFirstStartDatabase extends TestDatabaseInitializer {

        public LabelFormatsFirstStartDatabase() {
            super("grocman_label_formats_first_start");
        }
    }

    @Autowired
    private LabelFormatsBootstrap bootstrap;

    @Autowired
    private LabelFormatRepository formats;

    @Autowired
    private ShippedDataRepository shippedData;

    @Test // Q-I18N-7, FM-QR-5
    void concurrentFirstInstallations_createTheFormatsOnce() throws Exception {
        for (int round = 0; round < ROUNDS; round++) {
            formats.deleteAll();
            shippedData.deleteAll();

            ParallelRequests.run(PARALLEL_STARTS, () -> {
                bootstrap.initialize();
                return true;
            });

            assertThat(formats.count()).isEqualTo(ShippedLabelFormat.values().length);
        }
    }
}
