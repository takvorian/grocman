package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.domain.UnitKind;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import de.tiktak.grocman.common.api.Patch;
import de.tiktak.grocman.common.error.BusinessRuleException;
import de.tiktak.grocman.common.error.ConcurrencyFailures;
import de.tiktak.grocman.common.error.ConflictException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.NotFoundException;
import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.masterdata.persistence.ProductPriceRepository;
import de.tiktak.grocman.masterdata.persistence.ProductRepository;
import de.tiktak.grocman.testsupport.HeldTransactions;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.RejectedChanges;
import de.tiktak.grocman.testsupport.TestDatabaseInitializer;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/** Prices for other modules: recording (FM-PR-2, FM-PR-3) and the last price (FM-PR-5); races of prices. */
@IntegrationTest
class PriceRecordingIT {

    private static final String H2 = "h2";
    private static final LocalDate DAY = LocalDate.of(2024, 5, 10);
    private static final LocalDate FAR_FUTURE = LocalDate.of(2999, 1, 1);

    @Autowired
    private ProductPriceService prices;

    @Autowired
    private PriceHistoryService histories;

    @Autowired
    private ProductPriceRepository rows;

    @Autowired
    private ProductRepository productRows;

    @Autowired
    private PurchasePrices purchasePrices;

    @Autowired
    private ProductService products;

    @Autowired
    private ProductBarcodeService barcodes;

    @Autowired
    private UnitConversionService conversions;

    @Autowired
    private StoreService stores;

    @Autowired
    private UnitService units;

    @Autowired
    private PlatformTransactionManager transactions;

    private HeldTransactions held;
    private TransactionTemplate caller;
    private ProductView product;

    @BeforeEach
    void setUp() {
        held = HeldTransactions.readCommitted(transactions);
        caller = new TransactionTemplate(transactions);
        caller.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        product = product(ProductKind.FOOD);
    }

    private static String unique(String prefix) {
        return prefix + " " + UUID.randomUUID();
    }

    private long shipped(ShippedUnit unit) {
        return units.findShipped(unit).orElseThrow().id();
    }

    private long gram() {
        return shipped(ShippedUnit.GRAM);
    }

    private ProductView product(ProductKind kind) {
        return products.create(draft(unique("Product"), kind, gram()), false);
    }

    private static ProductDraft draft(String name, ProductKind kind, long stockUnitId) {
        return new ProductDraft(name, null, kind, null, true,
                new ProductLinks(null, null, stockUnitId, null, null, null, null, null, null),
                ProductBehaviour.DEFAULT, new ProductAmounts(null, null, null),
                new ShelfLife(DueType.BEST_BEFORE, false, null, null, null, null, ChillMode.NONE, null), null,
                List.of());
    }

    private void stockIn(ProductView changed, ShippedUnit unit) {
        products.update(changed.id(), changed.version(), draft(changed.name(), ProductKind.FOOD, shipped(unit)));
    }

    private StoreView store() {
        return stores.create(new StoreDraft(unique("Store"), null, "#336699", null, true));
    }

    private UnitView unit() {
        return units.create(new UnitDraft(unique("Scoop"), unique("Scoops"),
                UUID.randomUUID().toString().substring(0, 13), UnitKind.COUNT, 0, null, true));
    }

    private BarcodeView barcode(ProductView owner) {
        return barcodes.create(owner.id(), new BarcodeDraft("R-" + UUID.randomUUID(), null, null, null, null, null));
    }

    /** A price per gram. */
    private PriceDraft perGram(LocalDate date, String price, Long storeId) {
        return new PriceDraft(date, storeId, new BigDecimal(price), BigDecimal.ONE, gram(), null, false, null);
    }

    private PriceDraft perGram(String price) {
        return perGram(DAY, price, null);
    }

    private PriceDraft in(long unitId, Long storeId, Long barcodeId) {
        return new PriceDraft(DAY, storeId, BigDecimal.TWO, BigDecimal.ONE, unitId, barcodeId, false, null);
    }

    private PriceDraft ofBarcode(LocalDate date, String price, long storeId, long barcodeId) {
        return new PriceDraft(date, storeId, new BigDecimal(price), BigDecimal.ONE, gram(), barcodeId, false, null);
    }

    private ProductPriceView record(ProductView owner, PriceDraft draft) {
        return caller.execute(status -> prices.record(owner.id(), PriceSource.PURCHASE, draft));
    }

    private static PriceChanges exclusion() {
        return new PriceChanges(Patch.absent(), Patch.absent(), Patch.absent(), Patch.absent(), Patch.absent(),
                Patch.absent(), Patch.absent(), Patch.absent(), Patch.of(true));
    }

    private void exclude(ProductPriceView price) {
        prices.change(product.id(), price.id(), price.version(), exclusion());
    }

    private void assertLast(Long storeId, ProductPriceView expected, String pricePerUnit) {
        assertThat(histories.lastPrice(product.id(), storeId)).hasValueSatisfying(last -> {
            assertThat(last.priceId()).isEqualTo(expected.id());
            assertThat(last.pricePerUnit()).isEqualByComparingTo(pricePerUnit);
            if (storeId != null) {
                assertThat(histories.lastPricesAtStores(List.of(product.id()), List.of(storeId)))
                        .isEqualTo(Map.of(new StoreProduct(storeId, product.id()), last));
            }
        });
    }

    @Test // FM-PR-2, FM-PR-3: an entry belongs to the transaction of its caller, whatever its source
    void record_joinsTheCaller() {
        for (PriceSource source : List.of(PriceSource.PURCHASE, PriceSource.RECEIPT, PriceSource.IMPORT)) {
            assertThat(caller.<ProductPriceView>execute(status -> prices.record(product.id(), source,
                    perGram("2"))).source()).isEqualTo(source);
        }
        caller.executeWithoutResult(status -> {
            prices.record(product.id(), PriceSource.PURCHASE, perGram("3"));
            status.setRollbackOnly();
        });

        assertThat(rows.findByProductId(product.id())).extracting(ProductPrice::getSource)
                .containsExactlyInAnyOrder(PriceSource.PURCHASE, PriceSource.RECEIPT, PriceSource.IMPORT);
    }

    @Test // FM-PR-3: without a transaction, in another isolation or as MANUAL it refuses to run
    void record_refusesAWrongCaller() {
        assertThatThrownBy(() -> prices.record(product.id(), PriceSource.PURCHASE, perGram("2")))
                .isInstanceOf(IllegalTransactionStateException.class);
        assertThatThrownBy(() -> new TransactionTemplate(transactions).execute(status -> prices.record(product.id(),
                PriceSource.PURCHASE, perGram("2")))).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("FM-PR-3");
        assertThatThrownBy(() -> caller.execute(status -> prices.record(product.id(), PriceSource.MANUAL,
                perGram("2")))).isInstanceOf(IllegalArgumentException.class);
        assertThat(rows.findByProductId(product.id())).isEmpty();
    }

    @Test // FM-PR-2: a booking may name an inactive store and unit and any date; unknown records are refused
    void record_acceptsInactiveReferences() {
        StoreView store = store();
        UnitView unit = unit();
        conversions.createForProduct(product.id(), new ConversionDraft(unit.id(), gram(), BigDecimal.TEN, null));
        stores.update(store.id(), store.version(), new StoreDraft(store.name(), null, "#336699", null, false));
        units.update(unit.id(), unit.version(), new UnitDraft(unit.name(), unit.namePlural(), unit.abbreviation(),
                UnitKind.COUNT, 0, null, false));

        ProductPriceView recorded = record(product, new PriceDraft(FAR_FUTURE, store.id(), BigDecimal.TWO,
                BigDecimal.ONE, unit.id(), null, true, null));

        assertThat(recorded.pricePerUnit()).isEqualByComparingTo("0.2");
        assertThatThrownBy(() -> record(product, in(-1, -1L, null))).isInstanceOfSatisfying(
                ValidationException.class, refused -> assertThat(refused.getViolations()).containsExactlyInAnyOrder(
                        new FieldViolation("storeId", ErrorCodes.FIELD_UNKNOWN_ID),
                        new FieldViolation("packUnitId", ErrorCodes.FIELD_UNIT_UNKNOWN)));
    }

    @Test // FM-PR-8
    void record_refusesDishes() {
        ProductView dish = product(ProductKind.DISH);

        assertThatThrownBy(() -> record(dish, perGram("2"))).isInstanceOfSatisfying(BusinessRuleException.class,
                refused -> assertThat(refused.getCode()).isEqualTo(ErrorCodes.DISH_HAS_NO_PRICES));
        assertThat(histories.lastPrice(dish.id(), null)).isEmpty();
    }

    @Test // FM-PR-5, FM-PR-4: the latest date that counts; an excluded entry gives way to the one before
    void lastPrice_isTheLatestThatCounts() {
        assertThat(histories.lastPrice(product.id(), null)).isEmpty();
        ProductPriceView latest = record(product, perGram(DAY.plusDays(1), "3", null));
        ProductPriceView earlier = record(product, perGram(DAY, "2", null));
        assertLast(null, latest, "3");

        exclude(latest);
        assertLast(null, earlier, "2");
        exclude(earlier);
        assertThat(histories.lastPrice(product.id(), null)).isEmpty();
    }

    @Test // FM-PR-5: of several prices of one day the one recorded last
    void lastPrice_ofOneDay() {
        ProductPriceView first = record(product, perGram("3"));
        ProductPriceView second = record(product, perGram("2"));

        assertLast(null, second, "2");
        exclude(second);
        assertLast(null, first, "3");
    }

    @Test // FM-PR-5: per store; without a store of every store and of none
    void lastPrice_perStore() {
        StoreView here = store();
        StoreView there = store();
        ProductPriceView inStore = record(product, perGram(DAY, "1", here.id()));
        ProductPriceView elsewhere = record(product, perGram(DAY.plusDays(1), "2", there.id()));
        ProductPriceView unknown = record(product, perGram(DAY.plusDays(2), "3", null));

        assertLast(here.id(), inStore, "1");
        assertLast(there.id(), elsewhere, "2");
        assertLast(null, unknown, "3");
        assertThat(histories.lastPrice(product.id(), store().id())).isEmpty();
        assertThat(histories.lastPrice(product.id(), here.id()).orElseThrow().store()).isNotNull()
                .extracting(RecordRef::id).isEqualTo(here.id());
    }

    @Test // FM-PR-5, FM-PR-6: per present stock unit; an entry that cannot be converted is passed over
    void lastPrice_afterAChangeOfTheStockUnit() {
        ProductPriceView inGrams = record(product, perGram(DAY.plusDays(1), "0.01", null));
        stockIn(product, ShippedUnit.PIECE);
        assertThat(histories.lastPrice(product.id(), null)).isEmpty();
        ProductPriceView inPieces = record(product, in(shipped(ShippedUnit.PIECE), null, null));
        assertLast(null, inPieces, "2");

        conversions.createForProduct(product.id(), new ConversionDraft(shipped(ShippedUnit.PIECE), gram(),
                new BigDecimal("50"), null));
        assertLast(null, inGrams, "0.5");
    }

    @Test // FM-PR-5, FM-PR-4: the same rules among the prices of one store: tie, outliers, the one before
    void lastPrice_perStore_countsLikeTheOthers() {
        long store = store().id();
        ProductPriceView before = record(product, perGram(DAY.minusDays(1), "1", store));
        ProductPriceView first = record(product, perGram(DAY, "3", store));
        ProductPriceView second = record(product, perGram(DAY, "2", store));
        record(product, perGram(DAY.plusDays(1), "9", null));

        assertLast(store, second, "2");
        exclude(second);
        assertLast(store, first, "3");
        exclude(first);
        assertLast(store, before, "1");
        exclude(before);
        assertThat(histories.lastPrice(product.id(), store)).isEmpty();
    }

    @Test // FM-PR-5, FM-PR-8: also per store a product that became a dish has none
    void lastPrice_perStore_ofADish() {
        long store = store().id();
        record(product, perGram(DAY, "1", store));
        products.update(product.id(), product.version(), draft(product.name(), ProductKind.DISH, gram()));

        assertThat(histories.lastPrice(product.id(), store)).isEmpty();
        assertThat(histories.lastPrice(product.id(), null)).isEmpty();
    }

    @Test // FM-PR-5, FM-PR-6: a latest price that vanishes in the present stock unit gives way to the one before
    void lastPrice_passesOverAPriceThatBecomesZero() {
        long store = store().id();
        ProductPriceView usable = record(product, perGram(DAY, "5", store));
        record(product, perGram(DAY.plusDays(1), "0.0002", store));
        ProductView other = product(ProductKind.FOOD);
        ProductPriceView ofOther = record(other, perGram(DAY, "7", store));
        conversions.createForProduct(product.id(), new ConversionDraft(shipped(ShippedUnit.PIECE), gram(),
                new BigDecimal("0.01"), null));
        stockIn(product, ShippedUnit.PIECE);

        for (Long asked : new Long[] {store, null}) {
            assertLast(asked, usable, "0.05");
            assertThat(histories.lastPrices(List.of(product.id(), other.id()), asked))
                    .hasEntrySatisfying(other.id(), last -> assertThat(last.priceId()).isEqualTo(ofOther.id()))
                    .hasEntrySatisfying(product.id(), last -> assertThat(last.priceId()).isEqualTo(usable.id()));
        }
    }

    @Test // FM-PR-5, FM-PR-6: the same among the prices of a barcode at a store, whatever others have usable later
    void lastPriceOfABarcode_passesOverAPriceThatBecomesZero() {
        long store = store().id();
        long barcode = barcode(product).id();
        ProductPriceView usable = record(product, ofBarcode(DAY, "5", store, barcode));
        record(product, ofBarcode(DAY.plusDays(1), "0.0002", store, barcode));
        record(product, ofBarcode(DAY.plusDays(1), "7", store().id(), barcode));
        record(product, perGram(DAY.plusDays(1), "8", store));
        conversions.createForProduct(product.id(), new ConversionDraft(shipped(ShippedUnit.PIECE), gram(),
                new BigDecimal("0.01"), null));
        stockIn(product, ShippedUnit.PIECE);

        assertThat(histories.lastPricesOfBarcodes(List.of(barcode), List.of(store)))
                .containsOnlyKeys(new StoreBarcode(store, barcode))
                .hasEntrySatisfying(new StoreBarcode(store, barcode), last -> {
                    assertThat(last.priceId()).isEqualTo(usable.id());
                    assertThat(last.pricePerUnit()).isEqualByComparingTo("0.05");
                });
    }

    @Test // FM-PR-5: the price of the store asked for, whatever another one recorded later or has usable
    void lastPrice_isNeverThatOfAnotherStore() {
        long here = store().id();
        long there = store().id();
        ProductPriceView older = record(product, perGram(DAY.minusDays(1), "5", here));
        ProductPriceView latest = record(product, perGram(DAY, "4", here));
        ProductPriceView elsewhere = record(product, perGram(DAY, "3", there));
        assertLast(here, latest, "4");
        assertLast(there, elsewhere, "3");

        record(product, perGram(DAY.plusDays(1), "0.0002", here));
        exclude(latest);
        conversions.createForProduct(product.id(), new ConversionDraft(shipped(ShippedUnit.PIECE), gram(),
                new BigDecimal("0.01"), null));
        stockIn(product, ShippedUnit.PIECE);
        assertLast(here, older, "0.05");
        assertLast(there, elsewhere, "0.03");
        assertLast(null, elsewhere, "0.03");
    }

    @Test // FM-PR-5, FM-S-7: a value and a proposal come from the package, not from the rounded price per unit
    void lastPrice_ofAnAmount() {
        for (String packPrice : List.of("1.29", "0.19")) {
            record(product, new PriceDraft(DAY, null, new BigDecimal(packPrice), new BigDecimal("0.5"),
                    shipped(ShippedUnit.KILOGRAM), null, false, null));

            LastPrice last = histories.lastPrice(product.id(), null).orElseThrow();

            assertThat(last.packPrice()).isEqualByComparingTo(packPrice);
            assertThat(last.packAmount()).isEqualByComparingTo("0.5");
            assertThat(last.packUnit().id()).isEqualTo(shipped(ShippedUnit.KILOGRAM));
            assertThat(last.stockAmount()).isEqualByComparingTo("500");
            assertThat(last.priceOf(new BigDecimal("500"))).isEqualByComparingTo(packPrice);
        }
        LastPrice last = histories.lastPrice(product.id(), null).orElseThrow();
        assertThat(last.pricePerUnit()).isEqualByComparingTo("0.0004");
        assertThat(last.priceOf(new BigDecimal("250"))).isEqualByComparingTo("0.095");
        assertThat(last.priceOf(BigDecimal.ZERO)).isEqualByComparingTo("0");
    }

    @Test // FM-PR-5: the same after a change of the stock unit
    void lastPrice_ofAnAmount_inTheNewStockUnit() {
        record(product, new PriceDraft(DAY, null, new BigDecimal("1.29"), new BigDecimal("500"), gram(), null, false,
                null));
        stockIn(product, ShippedUnit.KILOGRAM);

        LastPrice last = histories.lastPrice(product.id(), null).orElseThrow();

        assertThat(last.stockAmount()).isEqualByComparingTo("0.5");
        assertThat(last.pricePerUnit()).isEqualByComparingTo("2.58");
        assertThat(last.priceOf(new BigDecimal("0.25"))).isEqualByComparingTo("0.645");
    }

    @Test // FM-PR-1: a package whose price per stock unit cannot be stored is a business error for every source
    void record_refusesWhatTheStockUnitCannotExpress() {
        PriceDraft vanishing = new PriceDraft(DAY, null, new BigDecimal("0.01"), new BigDecimal("1000"), gram(), null,
                false, null);
        assertThatThrownBy(() -> record(product, vanishing)).isInstanceOfSatisfying(ValidationException.class,
                refused -> assertThat(refused.getViolations()).containsExactly(
                        new FieldViolation("packPrice", ErrorCodes.FIELD_PRICE_OUT_OF_RANGE)));
        assertThatThrownBy(() -> record(product, in(shipped(ShippedUnit.PIECE), null, null)))
                .isInstanceOfSatisfying(BusinessRuleException.class, refused -> assertThat(refused.getCode())
                        .isEqualTo(ErrorCodes.CONVERSION_NOT_FOUND));
    }

    @Test // FM-PR-5: many products at once; unknown ones and dishes are missing
    void lastPrices_ofManyProducts() {
        ProductView other = product(ProductKind.FOOD);
        ProductView becameDish = product(ProductKind.FOOD);
        ProductPriceView first = record(product, perGram("1"));
        ProductPriceView second = record(other, perGram("2"));
        record(becameDish, perGram("3"));
        products.update(becameDish.id(), becameDish.version(), draft(becameDish.name(), ProductKind.DISH, gram()));

        Map<Long, LastPrice> last = histories.lastPrices(List.of(product.id(), other.id(), becameDish.id(), -1L),
                null);

        assertThat(last).containsOnlyKeys(product.id(), other.id());
        assertThat(last.get(product.id()).priceId()).isEqualTo(first.id());
        assertThat(last.get(other.id()).priceId()).isEqualTo(second.id());
        assertThat(histories.lastPrices(List.of(), null)).isEmpty();
    }

    @Test // FM-PR-5: many products at several stores at once, each with a latest day of its own
    void lastPrices_ofManyProductsAtSeveralStores() {
        ProductView other = product(ProductKind.FOOD);
        long here = store().id();
        long there = store().id();
        record(product, perGram(DAY.minusDays(1), "9", here));
        ProductPriceView productHere = record(product, perGram(DAY, "1", here));
        ProductPriceView productThere = record(product, perGram(DAY.minusDays(1), "2", there));
        ProductPriceView otherHere = record(other, perGram(DAY.minusDays(1), "3", here));
        record(other, perGram(DAY, "4", null));

        Map<StoreProduct, LastPrice> last = histories.lastPricesAtStores(List.of(product.id(), other.id()),
                List.of(here, there));

        assertThat(last).hasSize(3);
        assertThat(last.get(new StoreProduct(here, product.id())).priceId()).isEqualTo(productHere.id());
        assertThat(last.get(new StoreProduct(there, product.id())).priceId()).isEqualTo(productThere.id());
        assertThat(last.get(new StoreProduct(here, other.id())).priceId()).isEqualTo(otherHere.id());
        assertThat(histories.lastPricesAtStores(List.of(product.id()), List.of())).isEmpty();
        assertThat(histories.lastPricesAtStores(List.of(), List.of(here))).isEmpty();
    }

    @Test // FM-PR-8: a product deleted while it gets a price: no product, or the price goes with it
    void productDeletion_racingWithANewPrice() throws Exception {
        held.race(() -> products.delete(product.id(), product.version()),
                () -> assertThatThrownBy(() -> prices.create(product.id(), perGram("2")))
                        .isInstanceOf(NotFoundException.class));

        ProductView other = product(ProductKind.FOOD);
        held.race(() -> prices.create(other.id(), perGram("2")),
                () -> products.delete(other.id(), other.version()));
        assertThat(rows.findByProductId(other.id())).isEmpty();
    }

    @Test // FM-PR-1: the stock unit changed while a price is entered: the price is one per new stock unit
    void stockUnitChange_racingWithANewPrice() throws Exception {
        held.race(() -> stockIn(product, ShippedUnit.KILOGRAM), () -> {
            ProductPriceView price = prices.create(product.id(), perGram("2"));
            assertThat(price.unit().id()).isEqualTo(shipped(ShippedUnit.KILOGRAM));
            assertThat(price.pricePerUnit()).isEqualByComparingTo("2000");
        });
    }

    @Test // FM-PR-8: a barcode deleted while a price names it, in both orders
    void barcodeDeletion_racingWithANewPrice() throws Exception {
        BarcodeView gone = barcode(product);
        held.race(() -> barcodes.delete(product.id(), gone.id(), gone.version()),
                () -> assertThatThrownBy(() -> prices.create(product.id(), in(gram(), null, gone.id())))
                        .isInstanceOfSatisfying(ValidationException.class, refused -> assertThat(
                                refused.getViolations()).containsExactly(new FieldViolation("productBarcodeId",
                                        ErrorCodes.FIELD_UNKNOWN_ID))));

        BarcodeView used = barcode(product);
        held.race(() -> prices.create(product.id(), in(gram(), null, used.id())),
                () -> barcodes.delete(product.id(), used.id(), used.version()));
        assertThat(rows.findByProductId(product.id())).singleElement()
                .satisfies(price -> assertThat(price.getProductBarcode()).isNull());
    }

    @Test // FM-PR-4: two changes of one entry at once: the second one is refused
    void changesOfOneEntry_atTheSameTime() throws Exception {
        ProductPriceView price = prices.create(product.id(), perGram("2"));

        held.race(() -> exclude(price), () -> assertConflict(() -> exclude(price),
                ErrorCodes.CONCURRENT_MODIFICATION));
        ProductPriceView current = prices.get(product.id(), price.id());
        held.race(() -> prices.delete(product.id(), current.id(), current.version()),
                () -> assertThatThrownBy(() -> exclude(current)).isInstanceOf(NotFoundException.class));
    }

    /** A unit has no such race of its own: a conversion or the product keeps every unit a price can name. */
    @Test // FM-PR-1: a store deleted while a price names it, in both orders
    void storeDeletion_racingWithANewPrice() throws Exception {
        assumeFalse(H2.equals(System.getProperty(TestDatabaseInitializer.DATABASE_PROPERTY, H2)),
                "The foreign keys of H2 do not see uncommitted rows of other transactions");
        StoreView store = store();
        held.race(() -> stores.delete(store.id(), store.version()), () -> assertConflict(
                () -> prices.create(product.id(), in(gram(), store.id(), null)),
                ErrorCodes.CONCURRENT_MODIFICATION));
        StoreView used = store();
        held.race(() -> prices.create(product.id(), in(gram(), used.id(), null)),
                () -> assertConflict(() -> stores.delete(used.id(), used.version()), ErrorCodes.STORE_IN_USE));
    }

    @Test // FM-PR-3: in another isolation the changes would not see what they waited for: they refuse to run
    void changesInAnotherIsolation_areRefused() {
        ProductPriceView price = prices.create(product.id(), perGram("2"));
        TransactionTemplate defaultIsolation = new TransactionTemplate(transactions);

        for (Supplier<?> change : List.<Supplier<?>>of(() -> prices.create(product.id(), perGram("2")),
                () -> prices.change(product.id(), price.id(), price.version(), exclusion()), () -> {
                    prices.delete(product.id(), price.id(), price.version());
                    return null;
                })) {
            assertThatThrownBy(() -> defaultIsolation.executeWithoutResult(status -> change.get()))
                    .isInstanceOf(IllegalStateException.class).hasMessageContaining("FM-PR-3");
        }
    }

    /** The code the API answers with: a locking failure of the database becomes CONCURRENT_MODIFICATION there. */
    private static void assertConflict(Runnable change, String code) {
        assertThatThrownBy(change::run).satisfies(refused -> assertThat(refused instanceof ConflictException conflict
                ? conflict.getCode() : ConcurrencyFailures.classify(refused)
                        .map(lost -> ErrorCodes.CONCURRENT_MODIFICATION).orElse("no conflict")).isEqualTo(code));
    }

    @Test // FM-PR-2, FM-BK-3: a price names a booking that exists, by the foreign key and not only by the service
    void priceOfAnUnknownBooking_isRefusedByTheDatabase() {
        RejectedChanges.assertViolates(() -> caller.executeWithoutResult(status -> {
            Product bought = productRows.findById(product.id()).orElseThrow();
            purchasePrices.record(Long.MAX_VALUE, List.of(new ObservedPrice(bought, DAY, null, BigDecimal.TWO,
                    BigDecimal.ONE, bought.getStockUnit(), null)));
        }), "fk_product_price_stock_transaction");
        assertThat(rows.findByProductId(product.id())).isEmpty();
    }
}
