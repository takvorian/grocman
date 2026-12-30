package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.domain.UnitKind;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import de.tiktak.grocman.common.error.ConcurrencyFailures;
import de.tiktak.grocman.common.error.ConflictException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.NotFoundException;
import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.masterdata.persistence.ProductBarcodeRepository;
import de.tiktak.grocman.masterdata.persistence.ProductRepository;
import de.tiktak.grocman.masterdata.persistence.UnitConversionRepository;
import de.tiktak.grocman.masterdata.persistence.UnitRepository;
import de.tiktak.grocman.testsupport.HeldTransactions;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.RejectedChanges;
import de.tiktak.grocman.testsupport.TestDatabaseInitializer;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.domain.PageRequest;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/** Races of barcodes and of the conversions of products (FM-P-4, FM-U-1), and what the database itself enforces. */
@IntegrationTest
@Import(TestRecordUses.class)
class BarcodeRacesIT {

    private static final String H2 = "h2";
    private static final long UNKNOWN = -1L;

    @Autowired
    private ProductService products;

    @Autowired
    private ProductBarcodeService barcodes;

    @Autowired
    private UnitConversionService conversions;

    @Autowired
    private UnitService units;

    @Autowired
    private StoreService stores;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private ProductBarcodeRepository barcodeRepository;

    @Autowired
    private UnitConversionRepository conversionRepository;

    @Autowired
    private UnitRepository unitRepository;

    @Autowired
    private PlatformTransactionManager transactions;

    private HeldTransactions held;

    @BeforeEach
    void setUp() {
        held = HeldTransactions.readCommitted(transactions);
    }

    @Test // FM-P-4: one code for two products at once: the second one waits for the first and is refused
    void sameCodeAtTheSameTime_isNotUnique() throws Exception {
        String code = code();
        ProductView first = product();
        ProductView second = product();

        held.race(() -> barcodes.create(first.id(), plain(code)),
                () -> assertConflict(() -> barcodes.create(second.id(), plain(" " + code.toLowerCase())),
                        ErrorCodes.BARCODE_NOT_UNIQUE));

        assertThat(barcodes.findByCode(code).orElseThrow().product().id()).isEqualTo(first.id());
        assertThat(barcodesOf(second)).isEmpty();
    }

    @Test // FM-P-4: the same race with a product created together with the code: nothing of it remains
    void sameCodeOfANewProduct_isNotUnique() throws Exception {
        String code = code();
        ProductView first = product();
        String name = unique("Second");

        held.race(() -> barcodes.create(first.id(), plain(code)),
                () -> assertConflict(() -> products.create(draft(name, gram(), null), List.of(plain(code)), null,
                        false),
                        ErrorCodes.BARCODE_NOT_UNIQUE));

        products.create(draft(name, gram(), null), false);
    }

    @Test // FM-P-4: a product deleted while it gets a barcode or a conversion is gone once the lock is free
    void productDeletion_beforeANewBarcode() throws Exception {
        ProductView product = product();
        ProductView other = product();

        held.race(() -> products.delete(product.id(), product.version()),
                () -> assertThatThrownBy(() -> barcodes.create(product.id(), plain(code())))
                        .isInstanceOf(NotFoundException.class));
        held.race(() -> products.delete(other.id(), other.version()),
                () -> assertThatThrownBy(() -> conversions.createForProduct(other.id(),
                        conversion(shipped(ShippedUnit.PIECE), gram()))).isInstanceOfSatisfying(
                                ValidationException.class, refused -> assertThat(refused.getViolations())
                                        .containsExactly(new FieldViolation("productId",
                                                ErrorCodes.FIELD_UNKNOWN_ID))));
    }

    @Test // FM-P-4, FM-P-8: the other way round the deletion waits and takes the new records with it
    void newBarcodeAndConversion_beforeTheProductDeletion() throws Exception {
        String code = code();
        ProductView product = product();

        held.race(() -> {
            barcodes.create(product.id(), content(code, gram()));
            conversions.createForProduct(product.id(), conversion(shipped(ShippedUnit.PIECE), gram()));
        }, () -> products.delete(product.id(), product.version()));

        assertThat(barcodes.findByCode(code)).isEmpty();
        assertThat(conversionsOf(product)).isEmpty();
    }

    @Test // FM-P-4: a purchase unit changed at the same time as a barcode: the conversion fits in either order
    void purchaseUnitChange_racingWithANewBarcode() throws Exception {
        long can = shipped(ShippedUnit.CAN);
        ProductView changedFirst = product();
        ProductView barcodeFirst = product();

        held.race(() -> buyIn(changedFirst, can),
                () -> barcodes.create(changedFirst.id(), content(code(), gram())));
        held.race(() -> barcodes.create(barcodeFirst.id(), content(code(), gram())),
                () -> buyIn(barcodeFirst, can));

        for (ProductView product : List.of(changedFirst, barcodeFirst)) {
            assertThat(conversionsOf(product)).singleElement()
                    .satisfies(conversion -> assertThat(conversion.fromUnit().id()).isEqualTo(can));
        }
    }

    @Test // FM-P-4, W07.4: a unit or store deleted while a barcode or conversion chooses it: try again
    void newReference_racingWithItsDeletion_isAConcurrentModification() throws Exception {
        assumeForeignKeysWaitForOtherTransactions();
        ProductView product = product();
        UnitView content = unit();
        UnitView from = unit();
        UnitView global = unit();
        StoreView store = store();

        held.race(() -> units.delete(content.id(), content.version()),
                () -> assertConflict(() -> barcodes.create(product.id(), content(code(), content.id())),
                        ErrorCodes.CONCURRENT_MODIFICATION));
        held.race(() -> units.delete(from.id(), from.version()),
                () -> assertConflict(() -> conversions.createForProduct(product.id(), conversion(from.id(), gram())),
                        ErrorCodes.CONCURRENT_MODIFICATION));
        held.race(() -> units.delete(global.id(), global.version()),
                () -> assertConflict(() -> conversions.createGlobal(conversion(global.id(), gram())),
                        ErrorCodes.CONCURRENT_MODIFICATION));
        held.race(() -> stores.delete(store.id(), store.version()),
                () -> assertConflict(() -> barcodes.create(product.id(), soldAt(code(), store.id())),
                        ErrorCodes.CONCURRENT_MODIFICATION));
        assertThat(barcodesOf(product)).isEmpty();
    }

    @Test // W07.4, W10.1: the other way round the unit and the store are in use
    void deletion_racingWithANewReference_isInUse() throws Exception {
        assumeForeignKeysWaitForOtherTransactions();
        ProductView product = product();
        UnitView content = unit();
        StoreView store = store();

        held.race(() -> barcodes.create(product.id(), content(code(), content.id())),
                () -> assertConflict(() -> units.delete(content.id(), content.version()), ErrorCodes.UNIT_IN_USE));
        held.race(() -> barcodes.create(product.id(), soldAt(code(), store.id())),
                () -> assertConflict(() -> stores.delete(store.id(), store.version()), ErrorCodes.STORE_IN_USE));
    }

    @Test // FM-U-1: one pair of a product in opposite directions at once: one conversion
    void opposedConversionsOfAProduct_createOne() throws Exception {
        ProductView product = product();
        long piece = shipped(ShippedUnit.PIECE);

        held.race(() -> conversions.createForProduct(product.id(), conversion(piece, gram())),
                () -> assertConflict(() -> conversions.createForProduct(product.id(), conversion(gram(), piece)),
                        ErrorCodes.CONVERSION_EXISTS));

        assertThat(conversionsOf(product)).hasSize(1);
    }

    @Test // FM-P-4: in another isolation the changes would not see what they waited for: they refuse to run
    void changesInAnotherIsolation_areRefused() {
        ProductView product = product();
        BarcodeView barcode = barcodes.create(product.id(), plain(code()));
        TransactionTemplate defaultIsolation = new TransactionTemplate(transactions);

        for (Runnable change : List.<Runnable>of(() -> barcodes.create(product.id(), plain(code())),
                () -> barcodes.update(product.id(), barcode.id(), barcode.version(), plain(code())),
                () -> barcodes.delete(product.id(), barcode.id(), barcode.version()),
                () -> products.delete(product.id(), product.version()))) {
            assertThatThrownBy(() -> defaultIsolation.executeWithoutResult(status -> change.run()))
                    .isInstanceOf(IllegalStateException.class).hasMessageContaining("FM-P-4");
        }
        assertThat(barcodesOf(product)).containsExactly(barcode);
    }

    @Test // FM-P-4: a caller that read the product before a concurrent change of its purchase unit gets a conflict
    void productReadBeforeAConcurrentChange_isAConcurrentModification() {
        ProductView product = product();
        TransactionTemplate readCommitted = new TransactionTemplate(transactions);
        readCommitted.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);

        assertThatThrownBy(() -> readCommitted.executeWithoutResult(status -> {
            assertThat(productRepository.findById(product.id()).orElseThrow().getPurchaseUnit()).isNotNull();
            elsewhere(() -> buyIn(product, shipped(ShippedUnit.CAN)));
            barcodes.create(product.id(), content(code(), gram()));
        })).isInstanceOf(OptimisticLockingFailureException.class);
        assertThat(barcodesOf(product)).isEmpty();
    }

    @Test // FM-P-4, FM-U-1: uniqueness and every reference are enforced by the database, at every level
    void schema_enforcesUniquenessAndReferences() {
        ProductView product = product();
        String code = code();
        BarcodeView barcode = barcodes.create(product.id(), content(code, gram()));
        conversions.createForProduct(product.id(), conversion(shipped(ShippedUnit.PIECE), gram()));

        RejectedChanges.assertViolates(() -> barcodeRepository.saveAndFlush(
                entity(product, plain(code.toLowerCase()))), ProductBarcodes.BARCODE_CONSTRAINT);
        for (boolean turned : List.of(false, true)) {
            RejectedChanges.assertViolates(() -> inTransaction(() -> conversionRepository.saveAndFlush(
                    productConversion(product, ShippedUnit.PIECE, ShippedUnit.GRAM, turned))),
                    UnitConstraints.CONVERSION_PAIR);
        }
        RejectedChanges.assertViolates(() -> inTransaction(() -> conversionRepository.saveAndFlush(
                UnitConversion.ofBarcode(barcodeRepository.findById(barcode.id()).orElseThrow(),
                        productRepository.findById(product.id()).orElseThrow().getPurchaseUnit()))),
                UnitConstraints.CONVERSION_PAIR);
        RejectedChanges.assertViolates(() -> inTransaction(() -> {
            barcodeRepository.deleteById(barcode.id());
            barcodeRepository.flush();
        }), "fk_unit_conversion_product_barcode");
    }

    private ProductBarcode entity(ProductView product, BarcodeDraft draft) {
        return new ProductBarcode(productRepository.findById(product.id()).orElseThrow(), draft, null, null,
                LocalDate.EPOCH);
    }

    private UnitConversion productConversion(ProductView product, ShippedUnit from, ShippedUnit to, boolean turned) {
        Unit first = unitRepository.findById(shipped(turned ? to : from)).orElseThrow();
        Unit second = unitRepository.findById(shipped(turned ? from : to)).orElseThrow();
        return UnitConversion.ofProduct(productRepository.findById(product.id()).orElseThrow(), first, second,
                BigDecimal.TEN, null);
    }

    private void inTransaction(Runnable change) {
        new TransactionTemplate(transactions).executeWithoutResult(status -> change.run());
    }

    private static void elsewhere(Runnable change) {
        try (ExecutorService executor = Executors.newSingleThreadExecutor()) {
            executor.submit(change).get();
        } catch (InterruptedException | ExecutionException failed) {
            throw new IllegalStateException(failed);
        }
    }

    private static String unique(String prefix) {
        return prefix + " " + UUID.randomUUID();
    }

    private static String code() {
        return "T-" + UUID.randomUUID().toString().toUpperCase();
    }

    private long shipped(ShippedUnit unit) {
        return units.findShipped(unit).orElseThrow().id();
    }

    private long gram() {
        return shipped(ShippedUnit.GRAM);
    }

    private UnitView unit() {
        return units.create(new UnitDraft(unique("Scoop"), unique("Scoops"),
                UUID.randomUUID().toString().substring(0, 13), UnitKind.COUNT, 0, null, true));
    }

    private StoreView store() {
        return stores.create(new StoreDraft(unique("Store"), null, "#336699", null, true));
    }

    /** A product in grams, bought in packages. */
    private ProductView product() {
        return products.create(draft(unique("Product"), gram(), shipped(ShippedUnit.PACKAGE)), false);
    }

    private void buyIn(ProductView product, long purchaseUnitId) {
        products.update(product.id(), product.version(), draft(product.name(), gram(), purchaseUnitId));
    }

    private static ProductDraft draft(String name, long stockUnitId, Long purchaseUnitId) {
        return new ProductDraft(name, null, ProductKind.FOOD, null, true,
                new ProductLinks(null, null, stockUnitId, purchaseUnitId, null, null, null, null, null),
                ProductBehaviour.DEFAULT, new ProductAmounts(null, null, null),
                new ShelfLife(DueType.BEST_BEFORE, false, null, null, null, null, ChillMode.NONE, null), null,
                List.of());
    }

    private static BarcodeDraft plain(String code) {
        return new BarcodeDraft(code, null, null, null, null, null);
    }

    private static BarcodeDraft content(String code, long unitId) {
        return new BarcodeDraft(code, new BigDecimal("500"), unitId, null, null, null);
    }

    private static BarcodeDraft soldAt(String code, long storeId) {
        return new BarcodeDraft(code, null, null, storeId, null, null);
    }

    private static ConversionDraft conversion(long from, long to) {
        return new ConversionDraft(from, to, new BigDecimal("60"), null);
    }

    private List<BarcodeView> barcodesOf(ProductView product) {
        return barcodes.list(product.id(), PageRequest.of(0, 10)).getContent();
    }

    private List<ConversionView> conversionsOf(ProductView product) {
        return conversions.list(new ConversionFilter(null, null, product.id(), null), PageRequest.of(0, 10))
                .getContent();
    }

    private static void assertConflict(Runnable change, String code) {
        assertThatThrownBy(change::run).satisfies(refused -> assertThat(errorCode(refused)).isEqualTo(code));
    }

    /**
     * The code the API answers with: a locking failure of the database becomes CONCURRENT_MODIFICATION there. In
     * REPEATABLE_READ MariaDB reports the deleted unit of a conversion that way instead of the violated foreign key.
     */
    private static String errorCode(Throwable refused) {
        return refused instanceof ConflictException conflict ? conflict.getCode()
                : ConcurrencyFailures.classify(refused).map(lost -> ErrorCodes.CONCURRENT_MODIFICATION)
                        .orElseThrow(() -> new AssertionError("Not a concurrency failure", refused));
    }

    private static void assumeForeignKeysWaitForOtherTransactions() {
        assumeFalse(H2.equals(System.getProperty(TestDatabaseInitializer.DATABASE_PROPERTY, H2)),
                "The foreign keys of H2 do not see uncommitted rows of other transactions");
    }
}
