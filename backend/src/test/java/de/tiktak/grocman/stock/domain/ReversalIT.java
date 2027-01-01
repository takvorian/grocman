package de.tiktak.grocman.stock.domain;

import static de.tiktak.grocman.stock.api.StockClient.ENTRIES;
import static de.tiktak.grocman.stock.api.StockClient.TRANSACTIONS;
import static de.tiktak.grocman.stock.api.StockClient.body;
import static de.tiktak.grocman.stock.api.StockClient.decimal;
import static de.tiktak.grocman.stock.api.StockClient.id;
import static de.tiktak.grocman.stock.api.StockClient.newKey;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.tiktak.grocman.common.domain.BookingType;
import de.tiktak.grocman.common.error.BusinessRuleException;
import de.tiktak.grocman.key.domain.BookingKeyService;
import de.tiktak.grocman.key.domain.ShippedKey;
import de.tiktak.grocman.masterdata.domain.ShippedUnit;
import de.tiktak.grocman.masterdata.domain.UnitService;
import de.tiktak.grocman.stock.api.StockClient;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.TestUsers;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The ledger and the reversal of its transactions, for purchases and for the later booking types (FM-BK-1 to 3). */
@IntegrationTest
class ReversalIT {

    /** What a reversal cannot restore: the entry was written twice. */
    private static final Set<String> COUNTERS = Set.of("version");

    @Autowired
    private MockMvc mvc;
    @Autowired
    private JsonMapper json;
    @Autowired
    private UnitService units;
    @Autowired
    private TestUsers users;
    @Autowired
    private BookingKeyService keys;
    @Autowired
    private StockLedger ledger;
    @Autowired
    private EntityManager entityManager;
    @Autowired
    private PlatformTransactionManager transactionManager;

    private StockClient stock;
    private LedgerActions actions;
    private JsonNode product;

    @BeforeEach
    void setUp() throws Exception {
        stock = new StockClient(mvc, json, units, users);
        actions = new LedgerActions(ledger, entityManager, transactionManager);
        product = stock.product();
    }

    /** An entry with a value in every field a booking can change. */
    private long richEntry() throws Exception {
        return id(stock.purchase("productId", id(product), "amount", 500, "unit", "g", "price", 1.99, "dueDate",
                "2026-09-01", "chillFrom", "2026-08-01", "purchasedOn", "2026-01-15", "containerTypeId",
                id(stock.containerType(80)), "note", "as bought").get("entries").get(0));
    }

    private Map<String, JsonNode> content(long entryId) throws Exception {
        Map<String, JsonNode> content = new TreeMap<>();
        stock.entry(entryId).properties().stream().filter(property -> !COUNTERS.contains(property.getKey()))
                .forEach(property -> content.put(property.getKey(), property.getValue()));
        return content;
    }

    private JsonNode reverse(long transactionId) throws Exception {
        return stock.expect(stock.reverse(transactionId), 200);
    }

    private void assertUndone(long transactionId, Map<Long, Map<String, JsonNode>> before) throws Exception {
        reverse(transactionId);
        for (Map.Entry<Long, Map<String, JsonNode>> entry : before.entrySet()) {
            assertThat(content(entry.getKey())).isEqualTo(entry.getValue());
        }
    }

    private void assertClosed(long entryId) throws Exception {
        JsonNode entry = stock.entry(entryId);
        assertThat(decimal(entry.at("/stockAmount/amount"))).isZero();
        assertThat(entry.has("closedAt")).isTrue();
    }

    @Test // FM-BK-3: the entry of a purchase is closed, never deleted; both transactions name each other
    void purchase_isReversedByClosingItsEntry() throws Exception {
        JsonNode purchase = stock.purchase("productId", id(product), "amount", 500, "unit", "g", "price", 1.99);
        long transactionId = id(purchase.get("transaction"));
        long reason = keys.findShipped(ShippedKey.REVERSAL_REASON_WRONG_ENTRY).orElseThrow().id();

        JsonNode answer = stock.expect(stock.post(TRANSACTIONS + "/" + transactionId + "/reversal",
                body("keyId", reason, "note", "typo"), newKey(), stock.user()), 200);

        assertClosed(id(purchase.get("entries").get(0)));
        JsonNode reversal = answer.get("transaction");
        assertThat(reversal.get("type").asString()).isEqualTo("REVERSAL");
        assertThat(reversal.at("/key/id").asLong()).isEqualTo(reason);
        assertThat(reversal.get("note").asString()).isEqualTo("typo");
        assertThat(reversal.get("reversesTransactionId").asLong()).isEqualTo(transactionId);
        assertThat(decimal(reversal.at("/rows/0/amount"))).isEqualByComparingTo("-500");
        assertThat(decimal(reversal.at("/rows/0/value"))).isEqualByComparingTo("-1.99");
        assertThat(decimal(answer.at("/entries/0/stockAmount/amount"))).isZero();
        assertThat(stock.transaction(transactionId).get("reversedByTransactionId").asLong()).isEqualTo(id(reversal));
    }

    @Test // FM-BK-3, FM-S-2: an entry used up is open again, exactly as it was
    void consumption_reopensAClosedEntry() throws Exception {
        long entry = richEntry();
        Map<String, JsonNode> before = content(entry);

        long consumption = actions.consume(entry, "500");

        assertClosed(entry);
        assertUndone(consumption, Map.of(entry, before));
    }

    @Test // FM-BK-3, FM-BK-10, FM-BK-11: every field comes back
    void openingAndMoving_restoresEveryField() throws Exception {
        long entry = richEntry();
        Map<String, JsonNode> before = content(entry);

        long booking = actions.openAndMove(entry, id(stock.location()));

        assertThat(content(entry)).doesNotContainEntry("dueDate", before.get("dueDate"))
                .containsKeys("openedOn", "frozenOn").doesNotContainKey("containerType");
        assertUndone(booking, Map.of(entry, before));
    }

    @Test // FM-BK-3, FM-BK-13, FM-BK-15: the rest gets its part back, the part split off is closed
    void split_returnsThePartToItsOrigin() throws Exception {
        long entry = richEntry();
        Map<String, JsonNode> before = content(entry);
        JsonNode state = stock.state();

        long booking = actions.splitOff(entry, "120.5", id(state));

        JsonNode rows = stock.transaction(booking).get("rows");
        assertThat(rows).hasSize(2);
        JsonNode created = rows.get(1);
        assertThat(created.get("entryCreated").asBoolean()).isTrue();
        assertThat(created.at("/locationFrom/id")).isEqualTo(created.at("/locationTo/id"));
        assertThat(created.has("stateFrom")).isFalse();
        assertThat(created.at("/stateTo/id").asLong()).isEqualTo(id(state));
        assertThat(decimal(rows.get(0).get("amount"))).isEqualByComparingTo("-120.5");
        assertThat(decimal(created.get("amount"))).isEqualByComparingTo("120.5");
        assertUndone(booking, Map.of(entry, before));
        assertClosed(created.get("stockEntryId").asLong());
        assertThat(stock.expect(stock.deleteMaster("/api/v1/states", state), 409).get("code").asString())
                .isEqualTo("STATE_IN_USE"); // FM-ST-1: the row and the closed entry still name it
    }

    @Test // FM-BK-3, FM-BK-14: both entries, amounts, prices and all
    void merge_separatesTheEntriesAgain() throws Exception {
        long target = richEntry();
        long source = id(stock.entryOf(product, 300, 7));
        Map<Long, Map<String, JsonNode>> before = Map.of(target, content(target), source, content(source));

        long booking = actions.merge(target, source);

        assertThat(decimal(stock.entry(target).get("value"))).isEqualByComparingTo("8.99");
        assertClosed(source);
        assertUndone(booking, before);
    }

    @Test // FM-BK-3, FM-S-2: a container type or tare changed since stays, unless the booking changed it itself
    void detailsChangedSince_stayWhereTheBookingLeftThemAlone() throws Exception {
        long untouched = richEntry();
        long consumption = actions.consume(untouched, "100");
        long tin = id(stock.containerType(33));
        changeContainer(untouched, tin);
        reverse(consumption);
        assertThat(stock.entry(untouched).at("/containerType/id").asLong()).isEqualTo(tin);
        assertThat(decimal(stock.entry(untouched).get("tareWeight"))).isEqualByComparingTo("33");

        long refilled = richEntry();
        Map<String, JsonNode> before = content(refilled);
        long booking = actions.openAndMove(refilled, id(stock.location()));
        changeContainer(refilled, tin);
        assertUndone(booking, Map.of(refilled, before));
    }

    private void changeContainer(long entryId, long containerTypeId) throws Exception {
        stock.expect(stock.patchJson(ENTRIES + "/" + entryId, body("version", stock.entry(entryId).get("version"),
                "containerTypeId", containerTypeId), stock.user()), 200);
    }

    @Test // FM-BK-3: blocked by the later transactions that still count, which the answer lists, oldest first
    void laterBookings_blockTheReversalUntilTheyAreReversed() throws Exception {
        JsonNode purchase = stock.purchase("productId", id(product), "amount", 500, "unit", "g");
        long purchaseId = id(purchase.get("transaction"));
        long entry = id(purchase.get("entries").get(0));
        long first = actions.consume(entry, "100");
        long second = actions.consume(entry, "50");

        JsonNode problem = stock.assertProblem(stock.reverse(purchaseId), 422, "REVERSAL_BLOCKED");
        assertThat(problem.get("blockedBy")).hasSize(2);
        assertThat(problem.at("/blockedBy/0/id").asLong()).isEqualTo(first);
        assertThat(problem.at("/blockedBy/0/type").asString()).isEqualTo("CONSUME");
        assertThat(problem.at("/blockedBy/0/occurredAt").asString()).isEqualTo("2026-02-03T10:00:00Z");
        assertThat(problem.at("/blockedBy/1/id").asLong()).isEqualTo(second);
        assertThat(problem.at("/blockedBy/1/type").asString()).isEqualTo(BookingType.CONSUME.name());
        assertThat(problem.has("errors")).isFalse();
        stock.assertProblem(stock.reverse(first), 422, "REVERSAL_BLOCKED");

        reverse(second);
        reverse(first);
        reverse(purchaseId);
        assertClosed(entry);
    }

    @Test // FM-BK-3
    void reversal_isNotReversibleAndHappensOnce() throws Exception {
        long purchase = id(stock.purchase("productId", id(product), "amount", 5, "unit", "g").get("transaction"));
        long reversal = id(reverse(purchase).get("transaction"));

        stock.assertProblem(stock.reverse(reversal), 422, "REVERSAL_NOT_REVERSIBLE");
        stock.assertProblem(stock.reverse(purchase), 409, "ALREADY_REVERSED");
        long other = id(stock.purchase("productId", id(product), "amount", 5, "unit", "g").get("transaction"));
        stock.assertViolations(stock.post(TRANSACTIONS + "/" + other + "/reversal", body("keyId", Long.MAX_VALUE),
                newKey(), stock.user()), "keyId:UNKNOWN_ID");
    }

    @Test // FM-BK-3, FM-U-6: amounts of another stock unit cannot be put back
    void changedStockUnit_refusesTheReversal() throws Exception {
        long purchase = id(stock.purchase("productId", id(product), "amount", 5, "unit", "g").get("transaction"));
        stock.patchMaster(StockClient.PRODUCTS, body("products", List.of(body("id", id(product), "version",
                product.get("version"), "stockUnitId", stock.unit(ShippedUnit.KILOGRAM)))));

        assertThat(stock.assertProblem(stock.reverse(purchase), 422, "REVERSAL_UNIT_CHANGED").get("detail")
                .asString()).contains(product.get("name").asString());
    }

    @Test // FM-BK-3, FM-S-1: every field there is; one added to EntryContent fails here until a booking changes it
    void everyFieldOfTheContent_isRestored() throws Exception {
        long entry = richEntry();
        Map<String, Object> before = actions.fields(entry);

        long booking = actions.changeEverything(entry, id(stock.state()), id(stock.location()),
                id(stock.containerType(90)), id(stock.store()), id(stock.barcode(product, 100)));

        assertThat(actions.fields(entry)).hasSameSizeAs(before)
                .allSatisfy((field, value) -> assertThat(value).as(field).isNotEqualTo(before.get(field)));
        reverse(booking);
        assertThat(actions.fields(entry)).isEqualTo(before);
    }

    @Test // FM-BK-3, FM-CT-2: container type and tare belong together, also where the tares are equal
    void containerTypeAndTare_areRestoredTogether() throws Exception {
        long entry = richEntry(); // tare 80
        Map<String, JsonNode> before = content(entry);
        long booking = actions.refill(entry, id(stock.containerType(80)), "80");
        stock.expect(stock.patchJson(ENTRIES + "/" + entry, body("version", stock.entry(entry).get("version"),
                "tareWeight", 95), stock.user()), 200);

        assertUndone(booking, Map.of(entry, before));
    }

    @Test // FM-S-2: an entry without an amount would stand there open; a defect of the booking type, no user error
    void ledger_refusesANewEntryWithoutAmount() throws Exception {
        long origin = richEntry();

        for (String amount : List.of("0", "-1")) {
            assertThatThrownBy(() -> actions.createWith(origin, amount)).as(amount)
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Test // FM-S-2: the ledger itself refuses what must never happen, whatever a booking type forgets
    void ledger_refusesNegativeClosedAndUnlockedEntries() throws Exception {
        long entry = richEntry();

        assertRefused(() -> actions.consume(entry, "500.0001"), "STOCK_AMOUNT_EXCEEDED");
        actions.consume(entry, "500");
        assertRefused(() -> actions.consume(entry, "0"), "STOCK_ENTRY_CLOSED");
        assertThatThrownBy(() -> actions.inTransaction(() -> {
            StockEntry unlocked = entityManager.find(StockEntry.class, entry);
            return ledger.book(new TransactionDraft(BookingType.SPOIL, null,
                    Instant.EPOCH, BookingSource.SYSTEM, null, null, null),
                    List.of(new EntryChange.Change(unlocked, unlocked.getContent(), null)));
        })).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> actions.inTransaction(() -> ledger.book(null, List.of())))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(actions.inTransaction(() -> ledger.lock(List.of()))).isEmpty();
    }

    @Test // FM-U-6, FM-S-2: another unit neither opens nor closes an entry, and only of one that is locked
    void ledger_restatesOnlyLockedOpenEntries() throws Exception {
        long open = richEntry();
        long closed = richEntry();
        actions.consume(closed, "500");

        assertThatThrownBy(() -> actions.restate(open, true, "0")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> actions.restate(closed, true, "1")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> actions.restate(open, false, "1")).isInstanceOf(IllegalStateException.class);
        actions.restate(open, true, "1");
        assertThat(decimal(stock.entry(open).at("/stockAmount/amount"))).isEqualByComparingTo("1");
    }

    private static void assertRefused(Runnable booking, String code) {
        assertThatThrownBy(booking::run).isInstanceOfSatisfying(BusinessRuleException.class,
                refused -> assertThat(refused.getCode()).isEqualTo(code));
    }

    @Test // FM-IMP-3, FM-BK-3: what an import booked is set right with a correction, also when later bookings block it
    void importedBookings_areNotReversed() throws Exception {
        for (BookingSource source : List.of(BookingSource.IMPORT, BookingSource.IMPORT_STOCK)) {
            long booking = actions.bookedFrom(source, richEntry());
            JsonNode row = stock.expect(stock.getAs(TRANSACTIONS + "?transactionId=" + booking, stock.user()), 200)
                    .at("/content/0");
            assertThat(row.get("source").asString()).isEqualTo(source.name());
            assertThat(row.get("reversible").asBoolean()).isFalse();

            stock.assertProblem(stock.reverse(booking), 422, "REVERSAL_IMPORTED");
            actions.consume(row.at("/booking/stockEntryId").asLong(), "1");
            stock.assertProblem(stock.reverse(booking), 422, "REVERSAL_IMPORTED");
        }
    }

    @Test // FM-BK-1: the reference of a later module and the system as source are kept
    void referenceAndSource_areReturned() throws Exception {
        long booking = actions.consume(richEntry(), "1");

        JsonNode transaction = stock.transaction(booking);

        assertThat(transaction.get("source").asString()).isEqualTo("SYSTEM");
        assertThat(transaction.get("referenceType").asString()).isEqualTo("COOKING");
        assertThat(transaction.get("referenceId").asInt()).isEqualTo(7);
        assertThat(transaction.has("userId")).isFalse();
    }
}
