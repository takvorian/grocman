package de.tiktak.grocman.key.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.tiktak.grocman.common.domain.UniqueViolations;
import de.tiktak.grocman.common.text.MessageResolver;
import de.tiktak.grocman.key.persistence.BookingKeyRepository;
import de.tiktak.grocman.key.persistence.KeyTypeRepository;
import de.tiktak.grocman.testsupport.IntegrationTest;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The shipped key types in the shared test database (installation language English) and the database constraints of
 * the keys tables on H2, MariaDB and PostgreSQL. Never changes shipped data.
 */
@IntegrationTest
class ShippedKeysIT {

    @Autowired
    private KeyTypeRepository keyTypes;

    @Autowired
    private BookingKeyRepository keys;

    @Autowired
    private KeysBootstrap bootstrap;

    @Autowired
    private MessageResolver messages;

    @Autowired
    private BookingKeyService keyService;

    @Autowired
    private PlatformTransactionManager transactionManager;

    /** Eight starters lose races in turn; with the former single retry this failed in every run on MariaDB. */
    private static final int PARALLEL_STARTS = 8;
    private static final int INSTALLATION_ROUNDS = 5;

    @Test // FM-K-2, FM-K-4, Q-I18N-7: every shipped key type with its keys in the installation language (en)
    @Transactional(readOnly = true)
    void shippedData_isCompleteInTheInstallationLanguage() {
        assertShippedDataComplete();
        Map<ShippedKeyType, KeyType> shipped = shippedTypes();
        assertThat(shipped.get(ShippedKeyType.SPOILAGE_REASON).getName()).isEqualTo("Spoilage reason");
        assertThat(shipped.get(ShippedKeyType.PRODUCT_TAGS).getName()).isEqualTo("Tags");
    }

    private void assertShippedDataComplete() {
        Map<ShippedKeyType, KeyType> shipped = shippedTypes();

        assertThat(shipped).containsOnlyKeys(EnumSet.allOf(ShippedKeyType.class));
        shipped.forEach((key, type) -> {
            assertThat(type.getName()).isEqualTo(messages.resolve(key.textKey(), Locale.ENGLISH));
            assertThat(type.getUsage()).isEqualTo(key.usage());
            assertThat(type.isSystem()).as("system %s", key).isEqualTo(key != ShippedKeyType.PRODUCT_TAGS);
            assertThat(type.isRequired()).isEqualTo(key.required());
            assertThat(type.getBookingTypes()).isEqualTo(key.bookingTypes());
            assertThat(type.getCreatedBy()).as("created by the system").isNull();
            List<BookingKey> shippedKeys = keys.findByKeyTypeIdOrderBySortOrderAscIdAsc(type.getId());
            assertThat(shippedKeys).extracting(BookingKey::getName).containsExactlyElementsOf(key.keys().stream()
                    .map(shippedKey -> messages.resolve(shippedKey.textKey(), Locale.ENGLISH)).toList());
            assertThat(shippedKeys).extracting(BookingKey::getColor).containsExactlyElementsOf(key.keys().stream()
                    .map(ShippedKey::color).toList());
            assertThat(shippedKeys).extracting(shippedKey -> shippedKey.getShippedKey().orElseThrow())
                    .containsExactlyElementsOf(key.keys().stream().map(ShippedKey::code).toList());
            assertThat(shippedKeys).allSatisfy(shippedKey -> {
                assertThat(shippedKey.isActive()).isTrue();
                assertThat(shippedKey.isDefaultKey()).as("the specification marks no default").isFalse();
            });
        });
    }

    /** Deletes the shipped key types with their keys, as if the database were new (only inside this class). */
    private void removeShippedData() {
        transactions().executeWithoutResult(status -> {
            List<KeyType> shipped = List.copyOf(shippedTypes().values());
            shipped.forEach(type -> keys.deleteAll(keys.findByKeyTypeIdOrderBySortOrderAscIdAsc(type.getId())));
            keyTypes.deleteAll(shipped);
        });
    }

    private void parallelInitialize() throws Exception {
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

    @Test // Q-I18N-7: a later start creates nothing
    void laterStart_changesNothing() {
        long typeCount = keyTypes.count();
        long keyCount = keys.count();

        bootstrap.initialize();

        assertThat(keyTypes.count()).isEqualTo(typeCount);
        assertThat(keys.count()).isEqualTo(keyCount);
    }

    @Test // L1, Q-I18N-7, FM-K-2: instances installing at the same time create the shipped data exactly once
    void concurrentFirstInstallation_createsTheDataOnce() throws Exception {
        try {
            for (int round = 0; round < INSTALLATION_ROUNDS; round++) {
                removeShippedData();
                parallelInitialize();
                transactions().executeWithoutResult(status -> assertShippedDataComplete());
            }
        } finally {
            bootstrap.initialize(); // never leave the shared database without its shipped data
        }
    }

    @Test // L2, FM-P-6, FM-K-2: every shipped key carries its stable code and can be found by it
    void shippedKeys_canBeFoundByTheirCode() {
        assertThat(keyService.findShipped(ShippedKey.INVENTORY_REASON_INITIAL_STOCK))
                .hasValueSatisfying(view -> assertThat(view.name()).isEqualTo("Initial stock"));
        assertThat(keyService.findShipped(ShippedKey.PURCHASE_KIND_INITIAL_STOCK))
                .hasValueSatisfying(view -> assertThat(view.keyType().name()).isEqualTo("Purchase kind"));
        assertThat(ShippedKey.values()).allSatisfy(shipped -> assertThat(keyService.findShipped(shipped))
                .as(shipped.name()).hasValueSatisfying(view -> assertThat(view.color()).isEqualTo(shipped.color())));
    }

    @Test // FM-BK-4: the database refuses a second key type for a booking type even without the service's check
    void constraint_refusesASecondKeyTypeForABookingType() {
        KeyType second = new KeyType("Second spoilage " + UUID.randomUUID(), KeyUsage.BOOKING);
        second.assignBookingTypes(EnumSet.of(BookingType.SPOIL));

        assertThatThrownBy(() -> keyTypes.saveAndFlush(second))
                .isInstanceOfSatisfying(DataIntegrityViolationException.class, rejected -> assertThat(
                        UniqueViolations.isViolated(rejected, UniqueConstraints.BOOKING_TYPE)).isTrue());
    }

    @Test // D11: the database refuses equal key type names and equal key names within a key type
    void constraints_refuseEqualNames() {
        String name = "Same " + UUID.randomUUID();
        KeyType type = keyTypes.saveAndFlush(new KeyType(name, KeyUsage.BOOKING));

        assertThatThrownBy(() -> keyTypes.saveAndFlush(new KeyType(name.toUpperCase(Locale.ROOT), KeyUsage.PRODUCT)))
                .isInstanceOfSatisfying(DataIntegrityViolationException.class, rejected -> assertThat(
                        UniqueViolations.isViolated(rejected, UniqueConstraints.KEY_TYPE_NAME)).isTrue());
        keys.saveAndFlush(new BookingKey(type, "Kühl", "#000000", 1));
        assertThatThrownBy(() -> keys.saveAndFlush(new BookingKey(type, "KUHL", "#000000", 2)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    private Map<ShippedKeyType, KeyType> shippedTypes() {
        return keyTypes.findAll().stream().filter(type -> type.getShippedKey().isPresent())
                .collect(Collectors.toMap(type -> type.getShippedKey().orElseThrow(), Function.identity()));
    }
}
