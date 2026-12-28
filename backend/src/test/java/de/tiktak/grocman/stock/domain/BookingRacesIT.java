package de.tiktak.grocman.stock.domain;

import static de.tiktak.grocman.stock.api.StockClient.ENTRIES;
import static de.tiktak.grocman.stock.api.StockClient.body;
import static de.tiktak.grocman.stock.api.StockClient.decimal;
import static de.tiktak.grocman.stock.api.StockClient.id;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import de.tiktak.grocman.common.api.Patch;
import de.tiktak.grocman.common.error.BusinessRuleException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.GrocmanException;
import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.key.domain.BookingKeyService;
import de.tiktak.grocman.key.domain.BookingType;
import de.tiktak.grocman.key.domain.BookingTypeService;
import de.tiktak.grocman.key.domain.KeyDraft;
import de.tiktak.grocman.key.domain.KeyView;
import de.tiktak.grocman.key.domain.ShippedKey;
import de.tiktak.grocman.masterdata.domain.ChillMode;
import de.tiktak.grocman.masterdata.domain.DueType;
import de.tiktak.grocman.masterdata.domain.LocationService;
import de.tiktak.grocman.masterdata.domain.ProductAmounts;
import de.tiktak.grocman.masterdata.domain.ProductBarcodeService;
import de.tiktak.grocman.masterdata.domain.ProductBehaviour;
import de.tiktak.grocman.masterdata.domain.ProductDraft;
import de.tiktak.grocman.masterdata.domain.ProductKind;
import de.tiktak.grocman.masterdata.domain.ProductLinks;
import de.tiktak.grocman.masterdata.domain.ProductService;
import de.tiktak.grocman.masterdata.domain.RecordReferences;
import de.tiktak.grocman.masterdata.domain.ShelfLife;
import de.tiktak.grocman.masterdata.domain.ShippedUnit;
import de.tiktak.grocman.masterdata.domain.UnitService;
import de.tiktak.grocman.stock.api.StockClient;
import de.tiktak.grocman.testsupport.HeldTransactions;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.ParallelRequests;
import de.tiktak.grocman.testsupport.TestDatabaseInitializer;
import de.tiktak.grocman.testsupport.TestUsers;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Bookings on the same entry at the same time (Q-NF-2, FM-S-2, FM-BK-3). */
@IntegrationTest
class BookingRacesIT {

    private static final String H2 = "h2";
    private static final BookingHead HEAD = new BookingHead(null, null, null, BookingSource.SYSTEM);

    @Autowired
    private MockMvc mvc;
    @Autowired
    private JsonMapper json;
    @Autowired
    private UnitService units;
    @Autowired
    private TestUsers users;
    @Autowired
    private StockLedger ledger;
    @Autowired
    private ReversalService reversals;
    @Autowired
    private PurchaseService purchases;
    @Autowired
    private CorrectionService corrections;
    @Autowired
    private WithdrawalService withdrawals;
    @Autowired
    private ProductService products;
    @Autowired
    private LocationService locations;
    @Autowired
    private ProductBarcodeService barcodes;
    @Autowired
    private RecordReferences references;
    @Autowired
    private StockEntryDetails details;
    @Autowired
    private BookingKeyService keys;
    @Autowired
    private BookingTypeService bookingTypes;
    @Autowired
    private EntityManager entityManager;
    @Autowired
    private PlatformTransactionManager transactionManager;

    private StockClient stock;
    private LedgerActions actions;
    private HeldTransactions held;
    private long purchase;
    private long entry;

    @BeforeEach
    void setUp() throws Exception {
        stock = new StockClient(mvc, json, units, users);
        actions = new LedgerActions(ledger, entityManager, transactionManager);
        held = HeldTransactions.readCommitted(transactionManager);
        JsonNode booked = stock.purchase("productId", id(stock.product()), "amount", 100, "unit", "g");
        purchase = id(booked.get("transaction"));
        entry = id(booked.get("entries").get(0));
    }

    private void assertAmount(String expected) throws Exception {
        assertThat(decimal(stock.entry(entry).at("/stockAmount/amount"))).isEqualByComparingTo(expected);
    }

    private static void assertRefused(Runnable action, String code) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(GrocmanException.class,
                refused -> assertThat(refused.getCode()).isEqualTo(code));
    }

    @Test // Q-NF-2: the second booking sees what the first left
    void twoBookings_loseNoUpdate() throws Exception {
        held.race(() -> actions.consume(entry, "60"), () -> actions.consume(entry, "40"));

        assertAmount("0");
    }

    @Test // FM-S-2: never negative
    void twoBookings_neverTakeMoreThanThereIs() throws Exception {
        held.race(() -> actions.consume(entry, "60"),
                () -> assertRefused(() -> actions.consume(entry, "60"), ErrorCodes.STOCK_AMOUNT_EXCEEDED));

        assertAmount("40");
    }

    /**
     * FM-S-2: many bookings of one entry. Two at once: a booking waits at most 3 s for the lock of its product
     * ({@code StoreRepository.LOCK_TIMEOUT_MILLIS}), so of two the later one waits for a single other booking, while in
     * a longer queue the waits add up and a slow machine alone could reach the limit.
     */
    @Test
    void manyBookings_addUp() throws Exception {
        List<Boolean> booked = new ArrayList<>();
        for (int round = 0; round < 3; round++) {
            booked.addAll(ParallelRequests.run(2, () -> {
                try {
                    actions.consume(entry, "30");
                    return true;
                } catch (BusinessRuleException refused) {
                    return false;
                }
            }));
        }

        assertThat(booked).filteredOn(done -> done).hasSize(3);
        assertAmount("10");
    }

    @Test // FM-BK-3: a booking that came first blocks the reversal
    void reversalAfterABooking_isBlocked() throws Exception {
        held.race(() -> actions.consume(entry, "10"),
                () -> assertRefused(() -> reversals.reverse(purchase, HEAD), ErrorCodes.REVERSAL_BLOCKED));

        assertAmount("90");
    }

    @Test // FM-BK-3: a reversal that came first leaves nothing to book
    void bookingAfterAReversal_isRefused() throws Exception {
        held.race(() -> reversals.reverse(purchase, HEAD),
                () -> assertRefused(() -> actions.consume(entry, "10"), ErrorCodes.STOCK_ENTRY_CLOSED));

        assertAmount("0");
    }

    @Test // FM-BK-3: at most once
    void twoReversals_happenOnce() throws Exception {
        held.race(() -> reversals.reverse(purchase, HEAD),
                () -> assertRefused(() -> reversals.reverse(purchase, HEAD), ErrorCodes.ALREADY_REVERSED));

        assertAmount("0");
    }

    @Test // Q-NF-2, FM-S-2: a note changed on an entry read before the booking does not undo the booking
    void changedDetails_neverOverwriteABooking() throws Exception {
        long version = stock.entry(entry).get("version").asLong();
        AtomicReference<Integer> status = new AtomicReference<>();
        held.race(() -> actions.consume(entry, "25"), () -> status.set(patchStatus(version)));

        assertThat(status.get()).isEqualTo(409);
        assertAmount("75");
        assertThat(stock.entry(entry).has("note")).isFalse();
    }

    private int patchStatus(long version) {
        try {
            return stock.patchJson(ENTRIES + "/" + entry, body("version", version, "note", "late"), stock.user())
                    .andReturn().getResponse().getStatus();
        } catch (Exception failed) {
            throw new IllegalStateException(failed);
        }
    }

    private void buy(JsonNode product, @Nullable Long locationId) {
        purchases.book(new PurchaseDraft(HEAD, List.of(line(product, locationId)), true));
    }

    private static PurchaseDraft.Line line(JsonNode product, @Nullable Long locationId) {
        return new PurchaseDraft.Line(id(product), null, BigDecimal.ONE, "g", locationId, null, null, null, null,
                null, false, null, null, null, false);
    }

    @Test // FM-P-8: the purchase locks its products, so either the purchase or the deletion sees the other
    void productDeletion_racingWithAPurchase() throws Exception {
        JsonNode deleted = stock.product();
        held.race(() -> products.delete(id(deleted), 0), () -> assertThatThrownBy(() -> buy(deleted, (Long) null))
                .isInstanceOfSatisfying(ValidationException.class, refused -> assertThat(refused.getViolations())
                        .extracting(FieldViolation::code).containsExactly(ErrorCodes.FIELD_UNKNOWN_ID)));

        JsonNode bought = stock.product();
        held.race(() -> buy(bought, (Long) null),
                () -> assertRefused(() -> products.delete(id(bought), 0), ErrorCodes.PRODUCT_IN_USE));
    }

    @Test // FM-L-1, Q-NF-2: a location is not locked; its foreign key decides
    void locationDeletion_racingWithAPurchase() throws Exception {
        assumeFalse(H2.equals(System.getProperty(TestDatabaseInitializer.DATABASE_PROPERTY, H2)),
                "The foreign keys of H2 do not see uncommitted rows of other transactions");
        JsonNode product = stock.product();
        long deleted = id(stock.location());
        held.race(() -> locations.delete(deleted, 0),
                () -> assertRefused(() -> buy(product, deleted), ErrorCodes.CONCURRENT_MODIFICATION));

        long used = id(stock.location());
        held.race(() -> buy(product, used),
                () -> assertRefused(() -> locations.delete(used, 0), ErrorCodes.LOCATION_IN_USE));
    }

    /** What the first transaction still does once the second one waits for it. */
    private static void whenWaitedFor(Runnable action) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void beforeCommit(boolean readOnly) {
                action.run();
            }
        });
    }

    private static Runnable unchecked(ThrowingCallable action) {
        return () -> {
            try {
                action.call();
            } catch (Throwable failed) {
                throw new IllegalStateException(failed);
            }
        };
    }

    @Test // FM-BK-3, Q-NF-2: a reversal waits for the change of a product and answers with what it left
    void reversalDuringAChangeOfItsProduct_seesTheChange() throws Exception {
        JsonNode product = stock.product();
        long booked = id(stock.purchase("productId", id(product), "amount", 5, "unit", "g").get("transaction"));
        String renamed = StockClient.unique("Renamed");
        AtomicReference<BookingView> reversal = new AtomicReference<>();

        held.race(unchecked(() -> stock.patchMaster(StockClient.PRODUCTS, body("products", List.of(body("id",
                        id(product), "version", product.get("version"), "name", renamed))))),
                () -> reversal.set(reversals.reverse(booked, HEAD)));

        assertThat(reversal.get().entries().getFirst().product().name()).isEqualTo(renamed);
    }

    @Test // FM-BK-3, FM-P-4, Q-NF-2: products are locked before entries, as the deletion of a barcode needs them
    void reversalDuringTheDeletionOfItsBarcode_doesNotDeadlock() throws Exception {
        JsonNode product = stock.product("purchaseUnitId", id(stock.packageUnit()));
        long barcode = id(stock.barcode(product, 400));
        JsonNode booked = stock.purchase("productId", id(product), "productBarcodeId", barcode, "amount", 2);
        long deletedFrom = id(booked.get("entries").get(0));

        held.race(() -> {
            references.lockProducts(List.of(id(product))); // as the deletion begins
            whenWaitedFor(() -> barcodes.delete(id(product), barcode, 0));
        }, () -> reversals.reverse(id(booked.get("transaction")), HEAD));

        assertThat(stock.entry(deletedFrom).has("closedAt")).isTrue();
        assertThat(stock.entry(deletedFrom).has("productBarcodeId")).isFalse();
    }

    @Test // FM-P-4, FM-CT-2, Q-NF-2: a change without a booking writes no barcode back that is deleted meanwhile
    void changedDetailsDuringTheDeletionOfTheBarcode_loseNothing() throws Exception {
        JsonNode product = stock.product("purchaseUnitId", id(stock.packageUnit()));
        long barcode = id(stock.barcode(product, 400));
        JsonNode bought = stock.purchase("productId", id(product), "productBarcodeId", barcode, "amount", 2)
                .at("/entries/0");

        held.race(() -> barcodes.delete(id(product), barcode, 0),
                () -> details.change(id(bought), bought.get("version").asLong(), new StockEntryChanges(
                        Patch.of("kept"), Patch.absent(), Patch.absent())));

        assertThat(stock.entry(id(bought)).get("note").asString()).isEqualTo("kept");
        assertThat(stock.entry(id(bought)).has("productBarcodeId")).isFalse();
    }

    /**
     * FM-BK-7, Q-NF-2: the order of the lines does not decide the order of the locks. The first transaction holds the
     * first product and takes the second one, the order of every booking, once the purchase that names them the other
     * way round waits for it: a purchase that locked them as named would hold the second one by then. One purchase
     * against one transaction, and nothing but that lock while it waits: a lock of a product is waited for at most 3 s
     * ({@code StoreRepository.LOCK_TIMEOUT_MILLIS}), which many purchases in a queue reach on a slow machine without
     * any deadlock.
     */
    @Test
    void purchasesOfTheSameProductsInOppositeOrder_doNotDeadlock() throws Exception {
        JsonNode first = stock.product();
        JsonNode second = stock.product();

        held.race(() -> {
            buy(first, (Long) null);
            whenWaitedFor(() -> references.lockProducts(List.of(id(second))));
        }, () -> buy(second, first));

        assertThat(entriesOf(first)).isEqualTo(2);
        assertThat(entriesOf(second)).isEqualTo(1);
    }

    private int entriesOf(JsonNode product) throws Exception {
        return stock.expect(stock.getAs(ENTRIES + "?productId=" + id(product), stock.user()), 200)
                .get("totalElements").asInt();
    }

    private void buy(JsonNode one, JsonNode other) {
        purchases.book(new PurchaseDraft(HEAD, List.of(line(one, null), line(other, null)), true));
    }

    @Test // FM-BK-3, FM-S-2, Q-NF-2: neither the reversal nor the change without a booking is lost
    void reversalAndChangedDetails_overwriteNothingOfEachOther() throws Exception {
        long version = stock.entry(entry).get("version").asLong();
        AtomicReference<Integer> status = new AtomicReference<>();
        held.race(() -> reversals.reverse(purchase, HEAD), () -> status.set(patchStatus(version)));
        assertThat(status.get()).isEqualTo(409);
        assertAmount("0");
        assertThat(stock.entry(entry).has("note")).isFalse();

        JsonNode other = stock.purchase("productId", id(stock.product()), "amount", 100, "unit", "g");
        long changed = id(other.get("entries").get(0));
        held.race(() -> details.change(changed, 0, new StockEntryChanges(Patch.of("kept"), Patch.absent(),
                        Patch.of(new BigDecimal("12")))),
                () -> reversals.reverse(id(other.get("transaction")), HEAD));
        JsonNode reversed = stock.entry(changed);
        assertThat(reversed.has("closedAt")).isTrue();
        assertThat(reversed.get("note").asString()).isEqualTo("kept");
        assertThat(decimal(reversed.get("tareWeight"))).isEqualByComparingTo("12");
    }

    @Test // FM-K-3, FM-BK-4, Q-NF-2: a key is not locked; its foreign key decides
    void keyDeletion_racingWithABooking() throws Exception {
        assumeFalse(H2.equals(System.getProperty(TestDatabaseInitializer.DATABASE_PROPERTY, H2)),
                "The foreign keys of H2 do not see uncommitted rows of other transactions");
        JsonNode product = stock.product();
        KeyView deleted = purchaseKey();
        held.race(() -> keys.delete(deleted.keyType().id(), deleted.id(), deleted.version()),
                () -> assertRefused(() -> buyWithKey(product, deleted.id()), ErrorCodes.CONCURRENT_MODIFICATION));

        KeyView used = purchaseKey();
        held.race(() -> buyWithKey(product, used.id()), () -> assertRefused(
                () -> keys.delete(used.keyType().id(), used.id(), used.version()), ErrorCodes.KEY_IN_USE));
    }

    private KeyView purchaseKey() {
        return keys.create(bookingTypes.setup(BookingType.PURCHASE).keyType().id(),
                new KeyDraft(StockClient.unique("Kind"), "#123456", false, true));
    }

    private void buyWithKey(JsonNode product, long keyId) {
        purchases.book(new PurchaseDraft(new BookingHead(keyId, null, null, BookingSource.SYSTEM),
                List.of(line(product, null)), true));
    }

    /** FM-U-6: the product gets the stock unit kilogram. */
    private void restock(JsonNode product) {
        products.update(id(product), product.get("version").asLong(), new ProductDraft(
                product.get("name").asString(), null, ProductKind.FOOD, null, true, new ProductLinks(null, null,
                        stock.unit(ShippedUnit.KILOGRAM), null, null, null, product.at("/defaultLocation/id").asLong(),
                        null, null), ProductBehaviour.DEFAULT, new ProductAmounts(null, null, null),
                new ShelfLife(DueType.BEST_BEFORE, false, null, null, null, null, ChillMode.NONE, null), null,
                List.of()));
    }

    private List<String> amountsOf(JsonNode product) throws Exception {
        List<String> amounts = new ArrayList<>();
        stock.expect(stock.getAs(ENTRIES + "?sort=id&productId=" + id(product), stock.user()), 200).get("content")
                .forEach(read -> amounts.add(decimal(read.at("/stockAmount/amount")).stripTrailingZeros()
                        .toPlainString()));
        return amounts;
    }

    @Test // FM-U-6, Q-NF-2: a purchase in grams and another stock unit: the second one sees the first
    void changedStockUnit_racingWithAPurchase() throws Exception {
        JsonNode bought = stock.product();
        held.race(() -> buy(bought, (Long) null), () -> restock(bought));
        assertThat(amountsOf(bought)).containsExactly("0.001");

        JsonNode changed = stock.product();
        stock.entryOf(changed, 100, 1);
        held.race(() -> restock(changed), () -> buy(changed, (Long) null));
        assertThat(amountsOf(changed)).containsExactly("0.1", "0.001");
    }

    private void consumeGrams(JsonNode product, String amount) {
        withdrawals.book(new WithdrawalDraft(BookingType.CONSUME, HEAD, null, null, List.of(new WithdrawalDraft.Line(
                null, id(product), null, null, new BigDecimal(amount), Long.toString(stock.unit(ShippedUnit.GRAM))))));
    }

    @Test // FM-U-6, FM-BK-8, Q-NF-2: grams stay grams, whether they are taken before or after the change
    void changedStockUnit_racingWithAConsumption() throws Exception {
        JsonNode consumed = stock.product();
        stock.entryOf(consumed, 100, 1);
        held.race(() -> consumeGrams(consumed, "40"), () -> restock(consumed));
        assertThat(amountsOf(consumed)).containsExactly("0.06");

        JsonNode changed = stock.product();
        stock.entryOf(changed, 100, 1);
        held.race(() -> restock(changed), () -> consumeGrams(changed, "40"));
        assertThat(amountsOf(changed)).containsExactly("0.06");
    }

    @Test // FM-U-6, FM-BK-3, Q-NF-2: a reversal that waits for the change is refused; one that came first counts
    void changedStockUnit_racingWithAReversal() throws Exception {
        JsonNode product = stock.product();
        long booked = id(stock.purchase("productId", id(product), "amount", 5, "unit", "g").get("transaction"));
        held.race(() -> restock(product),
                () -> assertRefused(() -> reversals.reverse(booked, HEAD), ErrorCodes.REVERSAL_UNIT_CHANGED));
        assertThat(amountsOf(product)).containsExactly("0.005");

        JsonNode reversed = stock.product();
        long undone = id(stock.purchase("productId", id(reversed), "amount", 5, "unit", "g").get("transaction"));
        held.race(() -> reversals.reverse(undone, HEAD), () -> restock(reversed));
        assertThat(amountsOf(reversed)).isEmpty();
    }

    /**
     * FM-U-6, Q-NF-2: the change locks the product before its entries, as every booking does. One that took the entries
     * first would hold them while it waits for the product, and the first transaction could not go on.
     */
    @Test
    void changedStockUnit_waitingForTheProduct_holdsNoEntry() throws Exception {
        JsonNode product = stock.product();
        long waiting = id(stock.entryOf(product, 100, 1));

        held.race(() -> {
            references.lockProducts(List.of(id(product)));
            whenWaitedFor(() -> actions.consume(waiting, "40"));
        }, () -> restock(product));

        assertThat(amountsOf(product)).containsExactly("0.06");
    }

    /** Another way to the stock unit kilogram than the single save (FM-P-7). */
    private interface Restocking {

        void restock(JsonNode product);
    }

    private void restockInBulk(JsonNode product) {
        expectSaved(() -> stock.patchJson(StockClient.PRODUCTS, body("products", List.of(body("id", id(product),
                "version", product.get("version"), "stockUnitId", stock.unit(ShippedUnit.KILOGRAM)))),
                StockClient.MASTER));
    }

    private void restockByImport(JsonNode product) {
        expectSaved(() -> stock.importProducts(false, "id,stockUnit", id(product) + ",kg"));
    }

    private void expectSaved(Callable<ResultActions> request) {
        try {
            stock.expect(request.call(), 200);
        } catch (Exception failed) {
            throw new IllegalStateException(failed);
        }
    }

    @Test // FM-U-6, FM-P-7, Q-NF-2
    void changedStockUnit_ofABulkChange_racingWithBookings() throws Exception {
        assertRacesWithBookings(this::restockInBulk);
    }

    @Test // FM-U-6, W06.5, Q-NF-2
    void changedStockUnit_ofAnImport_racingWithBookings() throws Exception {
        assertRacesWithBookings(this::restockByImport);
    }

    private void assertRacesWithBookings(Restocking change) throws Exception {
        JsonNode consumed = stock.product();
        stock.entryOf(consumed, 100, 1);
        held.race(() -> consumeGrams(consumed, "40"), () -> change.restock(consumed));
        assertThat(amountsOf(consumed)).containsExactly("0.06");

        JsonNode changed = stock.product();
        stock.entryOf(changed, 100, 1);
        held.race(() -> change.restock(changed), () -> buy(changed, (Long) null));
        assertThat(amountsOf(changed)).containsExactly("0.1", "0.001");
    }

    @Test // FM-U-6, FM-P-7, Q-NF-2: products before entries here too, or this is a deadlock
    void changedStockUnitOfSeveral_waitingForTheProduct_holdsNoEntry() throws Exception {
        for (Restocking change : List.<Restocking>of(this::restockInBulk, this::restockByImport)) {
            JsonNode product = stock.product();
            long waiting = id(stock.entryOf(product, 100, 1));

            held.race(() -> {
                references.lockProducts(List.of(id(product)));
                whenWaitedFor(() -> actions.consume(waiting, "40"));
            }, () -> change.restock(product));

            assertThat(amountsOf(product)).containsExactly("0.06");
        }
    }

    /** FM-BK-16: the entry of this test has {@code amount} g, as somebody saw who read it with this version. */
    private void correct(String amount, long version) {
        long reason = keys.findShipped(ShippedKey.INVENTORY_REASON_COUNT_CORRECTION).orElseThrow().id();
        corrections.book(new CorrectionDraft(new BookingHead(reason, null, null, BookingSource.SYSTEM),
                List.of(new CorrectionDraft.OfEntry(entry, version, new BigDecimal(amount), "g", null, false, null,
                        false)), true));
    }

    @Test // FM-BK-16, Q-NF-2: the second correction was made for an amount that is no longer there
    void twoCorrections_areNotBothBooked() throws Exception {
        held.race(() -> correct("80", 0),
                () -> assertRefused(() -> correct("90", 0), ErrorCodes.CONCURRENT_MODIFICATION));

        assertAmount("80");
        correct("90", stock.entry(entry).get("version").asLong());
        assertAmount("90");
    }

    @Test // FM-BK-3, FM-BK-16, Q-NF-2: whichever comes first refuses the other
    void correctionAndReversalOfThePurchase_excludeEachOther() throws Exception {
        held.race(() -> correct("80", 0),
                () -> assertRefused(() -> reversals.reverse(purchase, HEAD), ErrorCodes.REVERSAL_BLOCKED));
        assertAmount("80");

        JsonNode other = stock.purchase("productId", id(stock.product()), "amount", 100, "unit", "g");
        entry = id(other.get("entries").get(0));
        held.race(() -> reversals.reverse(id(other.get("transaction")), HEAD),
                () -> assertRefused(() -> correct("80", 0), ErrorCodes.STOCK_ENTRY_CLOSED));
        assertAmount("0");
    }

    @Test // FM-BK-16, Q-NF-2: products of corrected and of found entries are locked at once, in the order of their ids
    void correctionWaitingForAProduct_holdsNoOther() throws Exception {
        JsonNode first = stock.product();
        JsonNode second = stock.product();
        long ofFirst = id(stock.entryOf(first, 1, 1));
        long ofSecond = id(stock.entryOf(second, 1, 1));

        whileItWaitsForTheFirst(first, second, () -> correctAndFind(ofFirst, second));
        whileItWaitsForTheFirst(first, second, () -> correctAndFind(ofSecond, first));

        for (long corrected : List.of(ofFirst, ofSecond)) {
            assertThat(decimal(stock.entry(corrected).at("/stockAmount/amount"))).isEqualByComparingTo("10");
        }
    }

    /** Would be a deadlock if {@code correction} had locked the second product before it waits for the first one. */
    private void whileItWaitsForTheFirst(JsonNode first, JsonNode second, Runnable correction) throws Exception {
        held.race(() -> {
            references.lockProducts(List.of(id(first)));
            whenWaitedFor(() -> references.lockProducts(List.of(id(second))));
        }, correction);
    }

    private void correctAndFind(long corrected, JsonNode found) {
        long reason = keys.findShipped(ShippedKey.INVENTORY_REASON_FOUND).orElseThrow().id();
        corrections.book(new CorrectionDraft(new BookingHead(reason, null, null, BookingSource.SYSTEM), List.of(
                new CorrectionDraft.OfEntry(corrected, 0, BigDecimal.TEN, "g", null, false, null, false),
                new CorrectionDraft.Found(line(found, null), null)), true));
    }
}
