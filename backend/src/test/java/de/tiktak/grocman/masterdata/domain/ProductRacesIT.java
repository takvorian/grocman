package de.tiktak.grocman.masterdata.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import de.tiktak.grocman.common.error.ConflictException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.key.domain.BookingKeyService;
import de.tiktak.grocman.key.domain.KeyDraft;
import de.tiktak.grocman.key.domain.KeyTypeDraft;
import de.tiktak.grocman.key.domain.KeyTypeService;
import de.tiktak.grocman.key.domain.KeyTypeView;
import de.tiktak.grocman.key.domain.KeyUsage;
import de.tiktak.grocman.key.domain.KeyView;
import de.tiktak.grocman.masterdata.persistence.ProductRepository;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.RejectedChanges;
import de.tiktak.grocman.testsupport.TestDatabaseInitializer;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * What the database itself enforces for products, and races between two transactions made deterministic as in
 * {@link MasterDataRacesIT}: the first does its change and stays open for {@link #HOLD}.
 */
@IntegrationTest
@Import(TestRecordUses.class)
class ProductRacesIT {

    private static final Duration HOLD = Duration.ofMillis(1000);
    private static final long WAIT_SECONDS = 30;
    private static final String H2 = "h2";
    private static final long UNKNOWN = -1L;

    @Autowired
    private ProductService products;

    @Autowired
    private ProductRepository repository;

    @Autowired
    private UnitService units;

    @Autowired
    private LocationService locations;

    @Autowired
    private KeyTypeService keyTypes;

    @Autowired
    private BookingKeyService keys;

    @Autowired
    private PlatformTransactionManager transactions;

    private static String unique(String prefix) {
        return prefix + " " + UUID.randomUUID();
    }

    private long gram() {
        return units.findShipped(ShippedUnit.GRAM).orElseThrow().id();
    }

    private ProductDraft draft(String name, Long parentId, Long locationId) {
        return new ProductDraft(name, null, ProductKind.FOOD, null, true,
                new ProductLinks(null, parentId, gram(), null, null, null, locationId, null, null),
                ProductBehaviour.DEFAULT, new ProductAmounts(null, null, null),
                new ShelfLife(DueType.BEST_BEFORE, false, null, null, null, null, ChillMode.NONE, null), null,
                List.of());
    }

    private ProductView create(Long parentId) {
        return products.create(draft(unique("Product"), parentId, null), false);
    }

    private ProductView below(ProductView product, ProductView parent) {
        return products.update(product.id(), product.version(), draft(product.name(), parent.id(), null));
    }

    @Test // FM-P-2: A below B and B below C at once would build two levels: the second one waits and is refused
    void parentsSetAtTheSameTime_keepOneLevel() throws Exception {
        ProductView a = create(null);
        ProductView b = create(null);
        ProductView c = create(null);

        try (ExecutorService executor = Executors.newSingleThreadExecutor()) {
            Future<?> first = holdOpen(executor, () -> below(a, b));

            assertRefused(() -> below(b, c), ErrorCodes.FIELD_PRODUCT_HAS_CHILDREN);
            first.get(WAIT_SECONDS, TimeUnit.SECONDS);
        }
        assertThat(products.get(b.id()).parentProduct()).isNull();
    }

    @Test // FM-P-2: the same race the other way round, with a new child
    void newChildOfAProductThatBecomesAChild_isRefused() throws Exception {
        ProductView b = create(null);
        ProductView c = create(null);

        try (ExecutorService executor = Executors.newSingleThreadExecutor()) {
            Future<?> first = holdOpen(executor, () -> below(b, c));

            assertRefused(() -> create(b.id()), ErrorCodes.FIELD_PARENT_IS_CHILD);
            first.get(WAIT_SECONDS, TimeUnit.SECONDS);
        }
        assertThat(products.get(b.id()).uses().total()).isZero();
    }

    @Test // FM-P-8: a parent deleted while it gets a child stays and answers PRODUCT_IN_USE
    void parentDeletion_racingWithANewChild_isProductInUse() throws Exception {
        assumeForeignKeysWaitForOtherTransactions();
        ProductView parent = create(null);

        try (ExecutorService executor = Executors.newSingleThreadExecutor()) {
            Future<?> creation = holdOpen(executor, () -> create(parent.id()));

            assertConflict(() -> products.delete(parent.id(), parent.version()), ErrorCodes.PRODUCT_IN_USE);
            creation.get(WAIT_SECONDS, TimeUnit.SECONDS);
        }
        assertThat(products.get(parent.id()).uses().of(RecordUse.PRODUCT_CHILDREN)).isEqualTo(1);
    }

    @Test // FM-P-8: a location deleted while a product chooses it stays and answers LOCATION_IN_USE
    void locationDeletion_racingWithANewProduct_isLocationInUse() throws Exception {
        assumeForeignKeysWaitForOtherTransactions();
        LocationView location = locations.create(new LocationDraft(unique("Shelf"), null, LocationType.NORMAL, true));

        try (ExecutorService executor = Executors.newSingleThreadExecutor()) {
            Future<?> creation = holdOpen(executor,
                    () -> products.create(draft(unique("Rice"), null, location.id()), false));

            assertConflict(() -> locations.delete(location.id(), location.version()), ErrorCodes.LOCATION_IN_USE);
            creation.get(WAIT_SECONDS, TimeUnit.SECONDS);
        }
    }

    @Test // FM-K-3, FM-K-4: a key deleted while a product gets it stays and answers KEY_IN_USE
    void keyDeletion_racingWithANewTag_isKeyInUse() throws Exception {
        assumeForeignKeysWaitForOtherTransactions();
        KeyView key = createTag();

        try (ExecutorService executor = Executors.newSingleThreadExecutor()) {
            Future<?> creation = holdOpen(executor, () -> products.create(tagged(key), false));

            assertConflict(() -> keys.delete(key.keyType().id(), key.id(), key.version()), ErrorCodes.KEY_IN_USE);
            creation.get(WAIT_SECONDS, TimeUnit.SECONDS);
        }
        assertThat(keys.get(key.keyType().id(), key.id()).usageCount()).isEqualTo(1);
    }

    @Test // FM-K-3, FM-K-4: likewise the key type with that key: KEY_TYPE_IN_USE
    void keyTypeDeletion_racingWithANewTag_isKeyTypeInUse() throws Exception {
        assumeForeignKeysWaitForOtherTransactions();
        KeyView key = createTag();
        KeyTypeView type = keyTypes.get(key.keyType().id());

        try (ExecutorService executor = Executors.newSingleThreadExecutor()) {
            Future<?> creation = holdOpen(executor, () -> products.create(tagged(key), false));

            assertConflict(() -> keyTypes.delete(type.id(), type.version()), ErrorCodes.KEY_TYPE_IN_USE);
            creation.get(WAIT_SECONDS, TimeUnit.SECONDS);
        }
    }

    @Test // FM-K-4: the other way round: a product that gets a key while it is deleted is a concurrent change
    void newTag_racingWithTheKeyDeletion_isAConcurrentModification() throws Exception {
        assumeForeignKeysWaitForOtherTransactions();
        KeyView created = createTag();
        KeyView changed = createTag();
        ProductView product = create(null);

        assertLosesAgainst(() -> keys.delete(created.keyType().id(), created.id(), created.version()),
                () -> products.create(tagged(created), false));
        assertLosesAgainst(() -> keys.delete(changed.keyType().id(), changed.id(), changed.version()),
                () -> products.update(product.id(), product.version(), tagged(changed)));
        assertThat(products.get(product.id()).keys()).isEmpty();
    }

    @Test // FM-P-8: a product that chooses a unit or a location while it is deleted is a concurrent change
    void newReference_racingWithItsDeletion_isAConcurrentModification() throws Exception {
        assumeForeignKeysWaitForOtherTransactions();
        LocationView location = locations.create(new LocationDraft(unique("Shelf"), null, LocationType.NORMAL, true));
        UnitView unit = units.create(new UnitDraft(unique("Scoop"), unique("Scoops"),
                UUID.randomUUID().toString().substring(0, 13), UnitKind.COUNT, 0, null, true));

        assertLosesAgainst(() -> locations.delete(location.id(), location.version()),
                () -> products.create(draft(unique("Rice"), null, location.id()), false));
        assertLosesAgainst(() -> units.delete(unit.id(), unit.version()),
                () -> products.create(withStockUnit(unit.id()), false));
    }

    @Test // FM-P-2: a parent deleted while it is chosen is gone once the lock is free
    void newChild_racingWithTheDeletionOfItsParent_isAnUnknownParent() throws Exception {
        ProductView parent = create(null);

        try (ExecutorService executor = Executors.newSingleThreadExecutor()) {
            Future<?> deletion = holdOpen(executor, () -> products.delete(parent.id(), parent.version()));

            assertRefused(() -> create(parent.id()), ErrorCodes.FIELD_UNKNOWN_ID);
            deletion.get(WAIT_SECONDS, TimeUnit.SECONDS);
        }
    }

    @Test // FM-P-2: in a transaction with another isolation the hierarchy check would read old data: it refuses to run
    void changesInAnotherIsolation_areRefused() {
        ProductView product = create(null);
        TransactionTemplate defaultIsolation = new TransactionTemplate(transactions);
        TransactionTemplate readCommitted = new TransactionTemplate(transactions);
        readCommitted.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);

        for (Runnable change : List.<Runnable>of(() -> create(product.id()), () -> create(null),
                () -> below(product, product))) {
            assertThatThrownBy(() -> defaultIsolation.executeWithoutResult(status -> change.run()))
                    .isInstanceOf(IllegalStateException.class).hasMessageContaining("FM-P-2");
        }
        readCommitted.executeWithoutResult(status -> create(product.id()));
        assertThat(products.get(product.id()).uses().of(RecordUse.PRODUCT_CHILDREN)).isEqualTo(1);
    }

    /** {@code change} waits for {@code deletion}, which commits first, and is then asked to try again. */
    private void assertLosesAgainst(Runnable deletion, Runnable change) throws Exception {
        try (ExecutorService executor = Executors.newSingleThreadExecutor()) {
            Future<?> running = holdOpen(executor, deletion);

            assertConflict(change, ErrorCodes.CONCURRENT_MODIFICATION);
            running.get(WAIT_SECONDS, TimeUnit.SECONDS);
        }
    }

    private KeyView createTag() {
        KeyTypeView type = keyTypes.create(new KeyTypeDraft(unique("Tags"), KeyUsage.PRODUCT, false, List.of()));
        return keys.create(type.id(), new KeyDraft("Organic", "#11AA22", false, true));
    }

    private ProductDraft tagged(KeyView key) {
        return withTags(draft(unique("Tagged"), null, null), List.of(key.id()));
    }

    private static ProductDraft withTags(ProductDraft plain, List<Long> keyIds) {
        return new ProductDraft(plain.name(), null, plain.kind(), null, true, plain.links(), plain.behaviour(),
                plain.amounts(), plain.shelfLife(), null, keyIds);
    }

    private ProductDraft withStockUnit(long unitId) {
        return draft(unique("Flour"), null, null)
                .withLinks(new ProductLinks(null, null, unitId, null, null, null, null, null, null));
    }

    @Test // FM-P-8: a use that no counter reports is caught by the foreign key
    void uncountedUse_isProductInUse() {
        ProductView parent = create(null);
        create(parent.id());
        TestRecordUses.use(RecordUse.PRODUCT_STOCK_ENTRIES, parent.id(), -1); // undercounts by one: "unused"
        try {
            assertConflict(() -> products.delete(parent.id(), parent.version()), ErrorCodes.PRODUCT_IN_USE);
        } finally {
            TestRecordUses.use(RecordUse.PRODUCT_STOCK_ENTRIES, parent.id(), 0);
        }
    }

    @Test // D11, FM-P, FM-K-4: unique name and every foreign key are enforced by the database itself
    void schema_enforcesNameAndReferences() {
        ProductView product = create(null);

        assertViolated("uk_product_normalized_name", status -> repository.saveAndFlush(entity(product.name(), null)));
        assertViolated("fk_product_picture_file", status -> repository.findById(product.id()).orElseThrow()
                .setPictureFileId(UNKNOWN));
        assertViolated("fk_product_key_booking_key", status -> repository.saveAndFlush(
                entity(unique("Tagged"), UNKNOWN)));
    }

    private Product entity(String name, Long keyId) {
        ProductDraft plain = draft(name, null, null);
        ProductDraft tagged = withTags(plain, keyId == null ? List.of() : List.of(keyId));
        Unit unit = repository.findAll().getFirst().getStockUnit();
        return new Product(tagged, new ProductReferences(null, null, unit, null, null, null, null, null, null, null));
    }

    private void assertViolated(String constraint, Consumer<TransactionStatus> change) {
        RejectedChanges.assertViolates(
                () -> new TransactionTemplate(transactions).executeWithoutResult(change), constraint);
    }

    private static void assertRefused(Runnable change, String code) {
        assertThatThrownBy(change::run).isInstanceOfSatisfying(ValidationException.class,
                refused -> assertThat(refused.getViolations()).singleElement()
                        .satisfies(violation -> assertThat(violation.code()).isEqualTo(code)));
    }

    private static void assertConflict(Runnable change, String code) {
        assertThatThrownBy(change::run).isInstanceOfSatisfying(ConflictException.class,
                conflict -> assertThat(conflict.getCode()).isEqualTo(code));
    }

    /** Runs {@code change} in its own transaction and returns once it is done; it commits {@link #HOLD} later. */
    private Future<?> holdOpen(ExecutorService executor, Runnable change) throws InterruptedException {
        TransactionTemplate transaction = new TransactionTemplate(transactions);
        transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        CountDownLatch changed = new CountDownLatch(1);
        Future<?> running = executor.submit(() -> transaction.executeWithoutResult(status -> {
            change.run();
            changed.countDown();
            sleep();
        }));
        if (!changed.await(WAIT_SECONDS, TimeUnit.SECONDS)) {
            throw new IllegalStateException("The first transaction did not get to its change");
        }
        return running;
    }

    private static void sleep() {
        try {
            Thread.sleep(HOLD);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(interrupted);
        }
    }

    private static void assumeForeignKeysWaitForOtherTransactions() {
        assumeFalse(H2.equals(System.getProperty(TestDatabaseInitializer.DATABASE_PROPERTY, H2)),
                "The foreign keys of H2 do not see uncommitted rows of other transactions");
    }
}
