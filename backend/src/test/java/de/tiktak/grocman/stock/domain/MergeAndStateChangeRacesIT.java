package de.tiktak.grocman.stock.domain;

import static de.tiktak.grocman.stock.api.StockClient.id;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.GrocmanException;
import de.tiktak.grocman.masterdata.domain.ProductBarcodeService;
import de.tiktak.grocman.masterdata.domain.RecordReferences;
import de.tiktak.grocman.masterdata.domain.UnitService;
import de.tiktak.grocman.stock.api.DivisionClient;
import de.tiktak.grocman.stock.api.StockClient;
import de.tiktak.grocman.stock.api.TransitionClient;
import de.tiktak.grocman.testsupport.HeldTransactions;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.TestUsers;
import java.math.BigDecimal;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** FM-BK-14, FM-BK-15, Q-NF-2: merges and state changes against other bookings at the same time. */
@IntegrationTest
class MergeAndStateChangeRacesIT {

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
    private MergeService merges;
    @Autowired
    private StateChangeService stateChanges;
    @Autowired
    private TransferService transfers;
    @Autowired
    private ReversalService reversals;
    @Autowired
    private RecordReferences references;
    @Autowired
    private ProductBarcodeService barcodes;
    @Autowired
    private PlatformTransactionManager transactionManager;

    private DivisionClient client;
    private StockClient stock;
    private TransitionClient transitions;
    private HeldTransactions held;
    private JsonNode product;
    private JsonNode transition;
    private JsonNode one;
    private JsonNode other;

    @BeforeEach
    void setUp() throws Exception {
        client = new DivisionClient(mvc, json, units, users);
        stock = client.stock();
        transitions = new TransitionClient(client);
        held = HeldTransactions.readCommitted(transactionManager);
        product = stock.product("purchaseUnitId", id(stock.packageUnit()));
        transition = transitions.transition(product);
        one = client.entry(product); // 500 g
        other = client.entry(product);
    }

    private void merge(JsonNode... entries) {
        merges.book(new MergeDraft(HEAD, id(entries[0]), Stream.of(entries).map(entry -> new MergeDraft.Entry(
                id(entry), entry.get("version").asLong())).toList(), null, null, null, false, true));
    }

    private static StateChangeDraft.Line line(JsonNode entry, JsonNode transition, String grams) {
        return new StateChangeDraft.Line(id(entry), TransitionClient.actionOf(transition), new BigDecimal(grams), "g",
                null, null, null, false);
    }

    private void change(StateChangeDraft.Line... lines) {
        stateChanges.book(new StateChangeDraft(HEAD, List.of(lines), true));
    }

    private String amount(JsonNode entry) throws Exception {
        return DivisionClient.amount(stock.entry(id(entry)));
    }

    private static void assertRefused(Runnable action, String code) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(GrocmanException.class,
                refused -> assertThat(refused.getCode()).isEqualTo(code));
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

    @Test // FM-BK-14, FM-S-2: nothing is poured twice
    void twoMerges_pourEveryEntryOnce() throws Exception {
        held.race(() -> merge(one, other), () -> assertRefused(() -> merge(other, one),
                ErrorCodes.STOCK_ENTRY_CLOSED));

        assertThat(amount(one)).isEqualTo("1000");
        assertThat(amount(other)).isEqualTo("0");
    }

    @Test // FM-BK-14, API-C-6: the user has seen other amounts than those there are
    void mergeAfterAnotherBooking_isRefusedAsChanged() throws Exception {
        held.race(() -> change(line(other, transition, "100")), () -> assertRefused(() -> merge(one, other),
                ErrorCodes.CONCURRENT_MODIFICATION));

        assertThat(amount(one)).isEqualTo("500");
        assertThat(amount(other)).isEqualTo("400");
    }

    @Test // FM-BK-15, FM-S-2: together more than there is
    void twoStateChanges_neverTakeMoreThanThereIs() throws Exception {
        held.race(() -> change(line(one, transition, "300")), () -> assertRefused(
                () -> change(line(one, transition, "300")), ErrorCodes.STOCK_AMOUNT_EXCEEDED));

        assertThat(amount(one)).isEqualTo("200");
    }

    @Test // FM-ST-3: the state counts that the entry has once the other booking has ended
    void stateChangeAfterAnother_findsNoTransitionFromTheNewState() throws Exception {
        held.race(() -> change(line(one, transition, "500")), () -> assertRefused(
                () -> change(line(one, transition, "500")), ErrorCodes.STATE_CHANGE_NOT_POSSIBLE));
    }

    @Test // FM-BK-15, D72, API-C-6: a change between reading and booking is refused, never booked over
    void entryChangedMeanwhile_isRefusedByItsVersion() throws Exception {
        long seen = one.get("version").asLong();
        long there = id(stock.location());
        held.race(() -> move(one, "100", there), () -> assertRefused(
                () -> change(new StateChangeDraft.Line(id(one), seen, TransitionClient.actionOf(transition),
                        BigDecimal.TEN, "g", null, EnteredDates.ofDueDate(null), null, false)),
                ErrorCodes.CONCURRENT_MODIFICATION));
        assertThat(amount(one)).isEqualTo("400");
    }

    @Test // FM-BK-14, FM-BK-15: poured away meanwhile
    void stateChangeAfterAMerge_isRefusedAsClosed() throws Exception {
        held.race(() -> merge(one, other), () -> assertRefused(() -> change(line(other, transition, "1")),
                ErrorCodes.STOCK_ENTRY_CLOSED));
    }

    private void move(JsonNode entry, String grams, long locationId) {
        transfers.book(new TransferDraft(HEAD, List.of(new TransferDraft.Line(id(entry), new BigDecimal(grams), "g",
                locationId, null, false)), true));
    }

    @Test // FM-BK-14, FM-BK-11, FM-S-2: nothing is moved out of an entry that was poured away, and nothing left behind
    void mergeAndTransfer_neverUseTheSameAmountTwice() throws Exception {
        long there = id(stock.location());
        held.race(() -> move(other, "100", there), () -> assertRefused(() -> merge(one, other),
                ErrorCodes.CONCURRENT_MODIFICATION));

        JsonNode left = stock.entry(id(other));
        held.race(() -> merge(one, left), () -> assertRefused(() -> move(left, "100", there),
                ErrorCodes.STOCK_ENTRY_CLOSED));
        assertThat(amount(one)).isEqualTo("900");
        assertThat(amount(other)).isEqualTo("0");
    }

    @Test // FM-BK-14, FM-BK-3: a purchase is reversed or poured in, never both
    void mergeAndReversalOfAPurchase_excludeEachOther() throws Exception {
        JsonNode reversed = stock.purchase("productId", id(product), "amount", 100, "unit", "g");
        held.race(() -> reversals.reverse(id(reversed.get("transaction")), HEAD),
                () -> assertRefused(() -> merge(one, reversed.at("/entries/0")), ErrorCodes.STOCK_ENTRY_CLOSED));
        assertThat(amount(one)).isEqualTo("500");

        JsonNode poured = stock.purchase("productId", id(product), "amount", 100, "unit", "g");
        held.race(() -> merge(one, poured.at("/entries/0")), () -> assertRefused(
                () -> reversals.reverse(id(poured.get("transaction")), HEAD), ErrorCodes.REVERSAL_BLOCKED));
        assertThat(amount(one)).isEqualTo("600");
    }

    /**
     * FM-BK-14, FM-P-4, Q-NF-2: the product is locked before its entries, as the deletion of a barcode needs them. A
     * merge that locked the entries first would hold them while it waits for the product, and neither could go on.
     */
    @Test
    void mergeDuringTheDeletionOfTheBarcode_doesNotDeadlock() throws Exception {
        long barcode = id(stock.barcode(product, 400));
        JsonNode packed = client.entry(product, "productBarcodeId", barcode);
        JsonNode alsoPacked = client.entry(product, "productBarcodeId", barcode);
        long version = barcodes.get(id(product), barcode).version(); // raised by the prices of the purchases (FM-P-4)

        held.race(() -> {
            references.lockProducts(List.of(id(product)));
            whenWaitedFor(() -> barcodes.delete(id(product), barcode, version));
        }, () -> merge(packed, alsoPacked));

        assertThat(amount(packed)).isEqualTo("1000");
        assertThat(stock.entry(id(packed)).has("productBarcodeId")).isFalse();
    }

    /**
     * FM-BK-15, Q-NF-2: the order of the lines does not decide the order of the locks: a state change that locked the
     * products as named would hold the second one while it waits for the first.
     */
    @Test
    void stateChangeOfProductsInOppositeOrder_doesNotDeadlock() throws Exception {
        JsonNode second = stock.product();
        JsonNode ofSecond = client.entry(second);
        JsonNode transitionOfSecond = transitions.transition(second);

        held.race(() -> {
            change(line(one, transition, "100"));
            whenWaitedFor(() -> change(line(ofSecond, transitionOfSecond, "100")));
        }, () -> change(line(ofSecond, transitionOfSecond, "50"), line(one, transition, "50")));

        assertThat(amount(one)).isEqualTo("350");
        assertThat(amount(ofSecond)).isEqualTo("350");
    }
}
