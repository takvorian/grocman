package de.tiktak.grocman.barcode.domain;

import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.barcode.persistence.BarcodeProviderRepository;
import de.tiktak.grocman.testsupport.ParallelRequests;
import de.tiktak.grocman.testsupport.TestDatabaseInitializer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;

/** FM-BC-1, FM-BC-5: the shipped services, on a database of its own because it deletes them. */
@SpringBootTest
@ActiveProfiles("test")
@ContextConfiguration(initializers = BarcodeProvidersFirstStartIT.BarcodeFirstStartDatabase.class)
class BarcodeProvidersFirstStartIT {

    private static final int PARALLEL_STARTS = 6;

    /** The database of this test only. */
    public static class BarcodeFirstStartDatabase extends TestDatabaseInitializer {

        public BarcodeFirstStartDatabase() {
            super("grocman_barcode_first_start");
        }
    }

    @Autowired
    private BarcodeProvidersBootstrap bootstrap;

    @Autowired
    private BarcodeProviderRepository providers;

    @Test // instances starting at once on an empty database
    void concurrentFirstInstallations_createEveryServiceOnce() throws Exception {
        providers.deleteAll();

        ParallelRequests.run(PARALLEL_STARTS, () -> {
            bootstrap.initialize();
            return null;
        });

        assertThat(providers.findAllByOrderBySortOrderAscIdAsc()).extracting(BarcodeProvider::getService)
                .containsExactly("openFoodFacts", "openBeautyFacts", "openProductsFacts", "openPetFoodFacts");
    }

    @Test // FM-BC-1: an update brings a service; the user already has one of its name
    void aMissingService_isAddedLastUnderAFreeName() {
        BarcodeProvider beauty = providers.findAll().stream()
                .filter(provider -> "openBeautyFacts".equals(provider.getService())).findFirst().orElseThrow();
        providers.delete(beauty);
        BarcodeProvider own = BarcodeProvider.configured("open beauty facts", 9);
        providers.save(own);

        bootstrap.initialize();

        BarcodeProvider added = providers.findAllByOrderBySortOrderAscIdAsc().getLast();
        assertThat(added.getName()).isEqualTo("Open Beauty Facts (openBeautyFacts)");
        assertThat(added.getSortOrder()).isEqualTo(10);
        providers.delete(own);
    }
}
