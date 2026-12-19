package de.tiktak.grocman.keys.domain;

import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.GrocmanApplication;
import de.tiktak.grocman.keys.persistence.BookingKeyRepository;
import de.tiktak.grocman.keys.persistence.KeyTypeRepository;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

/**
 * Shipped key types at the first installation and later starts (FM-K-2, FM-K-4, Q-I18N-7). Each case gets an H2
 * database of its own, so the first installation really happens and shipped data may be changed. Not an {@code *IT}:
 * H2 only; the database-specific part (constraints, shipped data) is covered by {@code ShippedKeysIT}.
 */
class KeysBootstrapStartTest {

    private static final int PARALLEL_STARTS = 4;

    @Test // FM-K-2, FM-K-4, Q-I18N-7: first installation in German
    void firstStart_createsTheShippedDataInTheInstallationLanguage() {
        try (ConfigurableApplicationContext context = start(newDatabase(), "de")) {
            KeyTypeService service = context.getBean(KeyTypeService.class);
            List<KeyTypeView> types = service.list(null, PageRequest.of(0, 50, Sort.by("id"))).getContent();

            assertThat(types).extracting(KeyTypeView::name).containsExactly("Einkaufsart", "Verbrauchsgrund",
                    "Verderbgrund", "Inventurgrund", "Umlagerungsgrund", "Zustandsgrund", "Stornogrund",
                    "Kennzeichen");
            assertThat(keyNames(context, ShippedKeyType.SPOILAGE_REASON))
                    .containsExactly("abgelaufen", "Schimmel", "heruntergefallen", "schmeckt nicht", "Sonstiges");
            assertThat(keyNames(context, ShippedKeyType.PRODUCT_TAGS))
                    .containsExactly("Grundvorrat", "Notvorrat", "Bio");
            assertThat(types).filteredOn(KeyTypeView::system).hasSize(7);
        }
    }

    @Test // FM-K-2, FM-K-4, Q-I18N-7: renamed shipped data keeps its names, deleted product tags stay deleted
    void changedShippedData_survivesARestart() {
        String database = newDatabase();
        try (ConfigurableApplicationContext context = start(database, "en")) {
            KeyTypeService service = context.getBean(KeyTypeService.class);
            KeyTypeView spoilage = view(context, ShippedKeyType.SPOILAGE_REASON);
            service.update(spoilage.id(), spoilage.version(),
                    new KeyTypeChange("Why it spoiled", spoilage.required(),
                            List.copyOf(spoilage.bookingTypes())));
            BookingKeyService keys = context.getBean(BookingKeyService.class);
            KeyView expired = keys.list(spoilage.id(), PageRequest.of(0, 50, Sort.by("sortOrder"))).getContent()
                    .getFirst();
            keys.update(spoilage.id(), expired.id(), expired.version(),
                    new KeyDraft("Too old", expired.color(), false, true));
            KeyTypeView tags = view(context, ShippedKeyType.PRODUCT_TAGS);
            service.delete(tags.id(), tags.version()); // FM-K-4: deletable
            KeyView inventoryStart = keys.findShipped(ShippedKeyType.INVENTORY_REASON, ShippedKeyType.INITIAL_STOCK)
                    .orElseThrow(); // L2: deactivated shipped keys are still found
            keys.update(inventoryStart.keyType().id(), inventoryStart.id(), inventoryStart.version(),
                    new KeyDraft(inventoryStart.name(), inventoryStart.color(), false, false));
            KeyView purchaseStart = keys.findShipped(ShippedKeyType.PURCHASE_KIND, ShippedKeyType.INITIAL_STOCK)
                    .orElseThrow(); // L2: deleted shipped keys are gone for good
            keys.delete(purchaseStart.keyType().id(), purchaseStart.id(), purchaseStart.version());
        }

        try (ConfigurableApplicationContext restarted = start(database, "de")) {
            KeyTypeRepository keyTypes = restarted.getBean(KeyTypeRepository.class);

            assertThat(view(restarted, ShippedKeyType.SPOILAGE_REASON).name()).isEqualTo("Why it spoiled");
            assertThat(keyNames(restarted, ShippedKeyType.SPOILAGE_REASON)).first().isEqualTo("Too old");
            BookingKeyService keys = restarted.getBean(BookingKeyService.class);
            assertThat(keys.findShipped(ShippedKeyType.SPOILAGE_REASON, "EXPIRED")).hasValueSatisfying(
                    renamed -> assertThat(renamed.name()).isEqualTo("Too old")); // L2: found after a rename
            assertThat(keys.findShipped(ShippedKeyType.INVENTORY_REASON, ShippedKeyType.INITIAL_STOCK))
                    .hasValueSatisfying(inactive -> assertThat(inactive.active()).isFalse());
            assertThat(keys.findShipped(ShippedKeyType.PURCHASE_KIND, ShippedKeyType.INITIAL_STOCK)).isEmpty();
            assertThat(keyNames(restarted, ShippedKeyType.PURCHASE_KIND)).doesNotContain("Initial stock");
            assertThat(keyTypes.count()).isEqualTo(ShippedKeyType.values().length - 1);
            assertThat(keyTypes.findAll()).noneMatch(type -> type.getShippedKey().orElse(null)
                    == ShippedKeyType.PRODUCT_TAGS);
        }
    }

    @Test // Q-I18N-7: several instances installing at the same time create the shipped data exactly once
    void concurrentFirstInstallation_createsTheDataOnce() throws Exception {
        try (ConfigurableApplicationContext context = start(newDatabase(), "en")) {
            KeyTypeRepository keyTypes = context.getBean(KeyTypeRepository.class);
            BookingKeyRepository keys = context.getBean(BookingKeyRepository.class);
            KeysBootstrap bootstrap = context.getBean(KeysBootstrap.class);
            keys.deleteAll();
            keyTypes.deleteAll();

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

            assertThat(keyTypes.count()).isEqualTo(ShippedKeyType.values().length);
            assertThat(keys.count()).isEqualTo(Arrays.stream(ShippedKeyType.values())
                    .mapToLong(type -> type.keys().size()).sum());
        }
    }

    private static KeyTypeView view(ConfigurableApplicationContext context, ShippedKeyType shipped) {
        long id = context.getBean(KeyTypeRepository.class).findAll().stream()
                .filter(type -> type.getShippedKey().orElse(null) == shipped).findFirst().orElseThrow().getId();
        return context.getBean(KeyTypeService.class).get(id);
    }

    private static List<String> keyNames(ConfigurableApplicationContext context, ShippedKeyType shipped) {
        return context.getBean(BookingKeyService.class)
                .list(view(context, shipped).id(), PageRequest.of(0, 50, Sort.by("sortOrder")))
                .map(KeyView::name).getContent();
    }

    private static String newDatabase() {
        return "jdbc:h2:mem:keys-" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1";
    }

    private static ConfigurableApplicationContext start(String databaseUrl, String language) {
        // Profile test: its changelog adds the tables of the test entities. Command-line arguments override the yaml.
        return new SpringApplicationBuilder(GrocmanApplication.class).profiles("test").run("--server.port=0",
                "--spring.datasource.url=" + databaseUrl,
                "--spring.datasource.username=sa",
                "--spring.datasource.password=",
                "--grocman.admin.password=first-password",
                "--grocman.installation.language=" + language);
    }
}
