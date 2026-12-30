package de.tiktak.grocman.stock.api;

import static de.tiktak.grocman.stock.api.DivisionClient.DAY;
import static de.tiktak.grocman.stock.api.DivisionClient.amount;
import static de.tiktak.grocman.stock.api.StockClient.body;
import static de.tiktak.grocman.stock.api.StockClient.decimal;
import static de.tiktak.grocman.stock.api.StockClient.id;
import static de.tiktak.grocman.stock.api.StockClient.newKey;
import static de.tiktak.grocman.stock.api.TransitionClient.MERGES;
import static de.tiktak.grocman.stock.api.TransitionClient.merge;
import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.common.domain.BookingType;
import de.tiktak.grocman.key.domain.BookingKeyService;
import de.tiktak.grocman.key.domain.BookingTypeService;
import de.tiktak.grocman.key.domain.KeyDraft;
import de.tiktak.grocman.masterdata.domain.UnitService;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.TestUsers;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Entries poured together, and the preview of that (FM-BK-14, FM-CT-3, FM-CT-4). */
@IntegrationTest
class MergesIT {

    /** What the preview shows under the name the entry has it, too. */
    private static final List<String> SHOWN = List.of("stockAmount", "location", "dueDate", "chillFrom", "purchasedOn",
            "pricePerUnit", "value", "store", "productBarcodeId", "opened", "openedOn", "frozenOn", "containerType",
            "tareWeight", "note");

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
    private BookingTypeService bookingTypes;

    private DivisionClient client;
    private StockClient stock;
    private TransitionClient transitions;

    @BeforeEach
    void setUp() {
        client = new DivisionClient(mvc, json, units, users);
        stock = client.stock();
        transitions = new TransitionClient(client);
    }

    private static Map<String, Object> with(Map<String, Object> request, Object... more) {
        request.putAll(body(more));
        return request;
    }

    /**
     * Books the merge and returns the target. The preview has promised the same, the others are used up, and the
     * reversal separates all of them again (FM-BK-3).
     */
    private JsonNode merged(Map<String, Object> request, JsonNode... entries) throws Exception {
        List<Map<String, JsonNode>> before = new ArrayList<>();
        for (JsonNode entry : entries) {
            before.add(client.content(id(entry)));
        }
        JsonNode preview = preview(request);
        JsonNode booked = client.book(MERGES, request);
        JsonNode target = booked.at("/entries/0");
        for (String property : SHOWN) {
            assertThat(preview.get("result").get(property)).as(property).isEqualTo(target.get(property));
        }
        assertThat(preview.get("targetEntryId").asLong()).isEqualTo(id(target));
        assertThat(preview.get("product")).isEqualTo(target.get("product"));
        assertThat(preview.get("state")).isEqualTo(target.get("state"));
        for (JsonNode entry : entries) {
            if (id(entry) != id(target)) {
                assertThat(amount(stock.entry(id(entry)))).isEqualTo("0");
                assertThat(stock.entry(id(entry)).has("closedAt")).isTrue();
            }
        }
        stock.expect(stock.reverse(id(booked.get("transaction"))), 200);
        for (int index = 0; index < entries.length; index++) {
            assertThat(client.content(id(entries[index]))).as("entry " + index).isEqualTo(before.get(index));
        }
        return target;
    }

    private JsonNode preview(Map<String, Object> request) throws Exception {
        JsonNode answer = stock.expect(client.sendPreview(MERGES, request), 200);
        assertThat(answer.has("transaction")).isFalse();
        assertThat(answer.get("entries")).isEmpty();
        return answer.get("preview");
    }

    /** The entries as they are now, with their present versions. */
    private JsonNode[] current(JsonNode... entries) throws Exception {
        JsonNode[] current = new JsonNode[entries.length];
        for (int index = 0; index < entries.length; index++) {
            current[index] = stock.entry(id(entries[index]));
        }
        return current;
    }

    private static String text(JsonNode entry, String property) {
        return entry.has(property) ? entry.get(property).asString() : "none";
    }

    // --- the result -----------------------------------------------------------------------------------------------

    @Test // FM-BK-14, FM-CT-3, FM-CT-4, D50, FM-BK-3: field by field; container, tare, note and place of the target
    void entries_arePouredIntoTheTarget() throws Exception {
        JsonNode product = stock.product();
        JsonNode large = client.entry(product, "dueDate", "2026-06-01", "chillFrom", "2026-05-01");
        JsonNode small = client.entry(product, "amount", 300, "price", 7, "dueDate", "2026-05-20", "chillFrom",
                "2026-05-10", "purchasedOn", "2025-12-24", "opened", true, "containerTypeId",
                id(stock.containerType(45)), "note", "the other", "locationId", id(stock.location()));
        JsonNode third = client.entry(product, "amount", 200, "price", 0, "dueDate", "2026-07-01", "purchasedOn",
                "2026-01-02", "opened", true);

        JsonNode target = merged(merge(small, large, third), small, large, third);

        assertThat(id(target)).isEqualTo(id(large));
        assertThat(amount(target)).isEqualTo("1000");
        assertThat(text(target, "dueDate")).isEqualTo("2026-05-20");
        assertThat(text(target, "chillFrom")).isEqualTo("2026-05-01");
        assertThat(text(target, "purchasedOn")).isEqualTo("2025-12-24");
        assertThat(target.get("opened").asBoolean()).isTrue();
        assertThat(text(target, "openedOn")).isEqualTo("2025-12-24");
        assertThat(decimal(target.get("value"))).isEqualByComparingTo("8.99");
        assertThat(DivisionClient.differences(large, target)).doesNotContain("containerType", "tareWeight", "note",
                "location", "product", "state");

        JsonNode asked = merged(with(merge(current(small, large, third)), "targetEntryId", id(small), "locationId",
                large.at("/location/id")), small, large, third);
        assertThat(id(asked)).isEqualTo(id(small));
        assertThat(text(asked, "note")).isEqualTo("the other");
        assertThat(asked.get("containerType")).isEqualTo(small.get("containerType"));
        assertThat(decimal(asked.get("tareWeight"))).isEqualByComparingTo("45");
        assertThat(asked.get("location")).isEqualTo(large.get("location"));
    }

    @Test // FM-BK-1, FM-BK-14: one row per entry, the target first
    void rows_sayWhatWentWhere() throws Exception {
        JsonNode product = stock.product();
        JsonNode one = client.entry(product);
        JsonNode other = client.entry(product, "amount", 120.5);

        JsonNode booked = client.book(MERGES, with(merge(other, one), "note", "one tin"));

        assertThat(booked.at("/transaction/type").asString()).isEqualTo("MERGE");
        assertThat(booked.at("/transaction/note").asString()).isEqualTo("one tin");
        JsonNode rows = booked.at("/transaction/rows");
        assertThat(rows).hasSize(2).allSatisfy(row -> {
            assertThat(row.get("entryCreated").asBoolean()).isFalse();
            assertThat(row.has("enteredAmount")).isFalse();
        });
        assertThat(rows.at("/0/stockEntryId").asLong()).isEqualTo(id(one));
        assertThat(decimal(rows.at("/0/amount"))).isEqualByComparingTo("120.5");
        assertThat(decimal(rows.at("/1/amount"))).isEqualByComparingTo("-120.5");
    }

    @Test // FM-BK-14, FM-BK-18, FM-BK-3: the stock is worth the same before and after, so the rows add up to 0
    void rowValues_ofAMergeAndItsReversal_addUpToNothing() throws Exception {
        JsonNode product = stock.product();
        JsonNode large = client.entry(product); // 500 g for 1.99
        JsonNode small = client.entry(product, "amount", 100, "price", 7);
        JsonNode merge = client.book(MERGES, merge(large, small)).get("transaction");
        JsonNode reversal = stock.expect(stock.reverse(id(merge)), 200).get("transaction");

        assertThat(decimal(merge.at("/rows/0/value"))).isEqualByComparingTo("7"); // the target: 8.99 instead of 1.99
        assertThat(decimal(merge.at("/rows/1/value"))).isEqualByComparingTo("-7");
        assertThat(DivisionClient.valueOfRows(merge)).isZero();
        assertThat(reversal.get("rows")).hasSize(2);
        assertThat(DivisionClient.valueOfRows(reversal)).isZero();

        JsonNode unpriced = client.entry(product, "price", null);
        JsonNode mixed = client.book(MERGES, with(merge(current(large, unpriced)), "targetEntryId", id(large)))
                .get("transaction");
        assertThat(mixed.at("/rows/0").has("value")).isFalse(); // nobody knows what it is worth now
        assertThat(mixed.at("/rows/1").has("value")).isFalse();
    }

    @Test // FM-BK-14: of equal amounts the oldest
    void proposedTarget_isTheLargestThenTheOldest() throws Exception {
        JsonNode product = stock.product();
        JsonNode small = client.entry(product, "amount", 1);
        JsonNode first = client.entry(product);
        JsonNode second = client.entry(product);

        assertThat(preview(merge(second, small, first)).get("targetEntryId").asLong()).isEqualTo(id(first));
    }

    @Test // FM-BK-14: the user chooses among the earliest, the latest and a date of their own
    void dueDate_isChosen() throws Exception {
        JsonNode product = stock.product("chillMode", "DAYS_BEFORE_DUE", "chillDays", 10);
        JsonNode one = client.entry(product, "dueDate", "2026-06-01", "chillFrom", "2026-04-04");
        JsonNode other = client.entry(product, "dueDate", "2026-08-01");

        JsonNode earliest = merged(with(merge(one, other), "dueDateRule", "EARLIEST"), one, other);
        assertThat(text(earliest, "dueDate")).isEqualTo("2026-06-01");
        assertThat(text(earliest, "chillFrom")).isEqualTo("2026-04-04"); // the earliest of both, as it was

        JsonNode latest = merged(with(merge(current(one, other)), "dueDateRule", "LATEST"), one, other);
        assertThat(text(latest, "dueDate")).isEqualTo("2026-08-01");
        assertThat(text(latest, "chillFrom")).isEqualTo("2026-07-22"); // D57: it follows the date that changed

        JsonNode own = merged(with(merge(current(one, other)), "dueDate", "2026-07-01"), one, other);
        assertThat(text(own, "dueDate")).isEqualTo("2026-07-01");
        assertThat(text(own, "chillFrom")).isEqualTo("2026-06-21");

        JsonNode preview = preview(with(merge(current(one, other)), "dueDate", "2026-07-01"));
        assertThat(text(preview, "dueDateEarliest")).isEqualTo("2026-06-01");
        assertThat(text(preview, "dueDateLatest")).isEqualTo("2026-08-01");
        stock.assertViolations(client.refused(MERGES, with(merge(current(one, other)), "dueDate", "2026-07-01",
                "dueDateRule", "LATEST")), "dueDate:INVALID");
    }

    @Test // FM-BK-14, FM-CH-1: a rule that does not count from the due date leaves the earliest day
    void chillFrom_isTheEarliestOtherwise() throws Exception {
        JsonNode product = stock.product();
        JsonNode one = client.entry(product, "dueDate", "2026-06-01", "chillFrom", "2026-05-05");
        JsonNode other = client.entry(product, "dueDate", "2026-08-01");

        assertThat(text(merged(with(merge(one, other), "dueDateRule", "LATEST"), one, other), "chillFrom"))
                .isEqualTo("2026-05-05");
    }

    @Test // FM-BK-14, FM-CH-1, D57: the earliest of all entries, and not that of the target or a day counted anew
    void chillFrom_isNotThatOfTheTarget() throws Exception {
        JsonNode plain = stock.product();
        JsonNode large = client.entry(plain, "dueDate", "2026-06-01", "chillFrom", "2026-05-10");
        JsonNode small = client.entry(plain, "amount", 1, "dueDate", "2026-06-01", "chillFrom", "2026-05-01");
        assertThat(text(merged(merge(large, small), large, small), "chillFrom")).isEqualTo("2026-05-01");

        JsonNode counted = stock.product("chillMode", "DAYS_BEFORE_DUE", "chillDays", 10);
        JsonNode late = client.entry(counted, "dueDate", "2026-08-01", "chillFrom", "2026-07-01");
        JsonNode early = client.entry(counted, "amount", 1, "dueDate", "2026-06-01", "chillFrom", "2026-05-20");
        JsonNode target = merged(merge(late, early), late, early);
        assertThat(id(target)).isEqualTo(id(late));
        assertThat(text(target, "dueDate")).isEqualTo("2026-06-01");
        assertThat(text(target, "chillFrom")).isEqualTo("2026-05-20"); // no date has changed: not 22 May
    }

    @Test // FM-BK-14, FM-CH-1, D61: the day of the user's own, or none, whatever the due date does to it
    void chillFrom_canBeGivenOrLeftEmpty() throws Exception {
        JsonNode product = stock.product("chillMode", "DAYS_BEFORE_DUE", "chillDays", 10);
        JsonNode one = client.entry(product, "dueDate", "2026-06-01", "chillFrom", "2026-05-01");
        JsonNode other = client.entry(product, "dueDate", "2026-07-01");

        assertThat(text(merged(with(merge(one, other), "chillFrom", "2026-05-05", "dueDateRule", "LATEST"), one,
                other), "chillFrom")).isEqualTo("2026-05-05");
        assertThat(text(merged(with(merge(current(one, other)), "leaveEmpty", List.of("CHILL_FROM")), one, other),
                "chillFrom")).isEqualTo("none");
        stock.assertViolations(client.refused(MERGES, with(merge(current(one, other)), "chillFrom", "2026-05-05",
                "leaveEmpty", List.of("DUE_DATE", "CHILL_FROM"))), "leaveEmpty[0]:NOT_APPLICABLE",
                "leaveEmpty[1]:NOT_APPLICABLE");
    }

    @Test // FM-BK-14, FM-BK-10, D61: opened by being poured together is what an opening gives; else as the entries are
    void opened_canBeChosenWhereNothingIsOpened() throws Exception {
        JsonNode product = stock.product("dueDaysAfterOpen", 3);
        JsonNode one = client.entry(product, "dueDate", "2026-06-01");
        JsonNode other = client.entry(product, "dueDate", "2026-07-01");

        JsonNode opened = merged(with(merge(one, other), "opened", true), one, other);
        assertThat(opened.get("opened").asBoolean()).isTrue();
        assertThat(text(opened, "openedOn")).isEqualTo(DAY.toString());
        assertThat(text(opened, "dueDate")).isEqualTo(DAY.plusDays(3).toString());
        JsonNode kept = merged(with(merge(current(one, other)), "opened", true, "useDefaults", false), one, other);
        assertThat(text(kept, "dueDate")).isEqualTo("2026-06-01");
        JsonNode closed = merged(with(merge(current(one, other)), "opened", false), one, other);
        assertThat(closed.get("opened").asBoolean()).isFalse();
        assertThat(closed.has("openedOn")).isFalse();
    }

    @Test // FM-BK-14, D61: a mixture with an opened share is opened, whatever is asked for
    void openedShare_opensTheMixture() throws Exception {
        JsonNode product = stock.product("dueDaysAfterOpen", 3);
        JsonNode one = client.entry(product, "dueDate", "2026-06-01");
        JsonNode open = client.entry(product, "dueDate", "2026-07-01", "opened", true);

        JsonNode merged = merged(with(merge(one, open), "opened", true), one, open);
        assertThat(text(merged, "openedOn")).isEqualTo("2026-01-15"); // not opened again
        assertThat(text(merged, "dueDate")).isEqualTo("2026-06-01");
        stock.assertViolations(client.refused(MERGES, with(merge(current(one, open)), "opened", false, "locationId",
                Long.MAX_VALUE)), "opened:MERGE_HAS_OPENED", "locationId:UNKNOWN_ID");
    }

    @Test // FM-BK-14, D35: no due date means it never expires, which a mixture must not claim
    void missingDueDate_neverDisplacesOne() throws Exception {
        JsonNode product = stock.product();
        JsonNode without = client.entry(product);
        JsonNode with = client.entry(product, "amount", 1, "dueDate", "2026-06-01");

        for (String rule : List.of("EARLIEST", "LATEST")) {
            assertThat(text(merged(with(merge(current(without, with)), "dueDateRule", rule), without, with),
                    "dueDate")).isEqualTo("2026-06-01");
        }
        JsonNode neither = client.entry(product);
        assertThat(text(merged(merge(current(without, neither)), without, neither), "dueDate")).isEqualTo("none");
        assertThat(preview(merge(current(without, neither))).has("dueDateEarliest")).isFalse();
    }

    @Test // FM-BK-14, D35: what never expires takes only a date one of its entries has from earlier
    void productThatNeverExpires_getsNoNewDueDate() throws Exception {
        JsonNode product = stock.product();
        JsonNode dated = client.entry(product, "dueDate", "2026-06-01");
        stock.patchMaster(StockClient.PRODUCTS, body("products", List.of(body("id", id(product), "version",
                product.get("version"), "neverExpires", true))));
        JsonNode other = client.entry(product);

        stock.assertViolations(client.refused(MERGES, with(merge(dated, other), "dueDate", "2026-07-01")),
                "dueDate:NEVER_EXPIRES");
        assertThat(text(merged(with(merge(dated, other), "dueDate", "2026-06-01"), dated, other), "dueDate"))
                .isEqualTo("2026-06-01");
    }

    // --- price, store and barcode -----------------------------------------------------------------------------------

    @Test // FM-BK-14, D50: a mean would invent a price for what has none; the preview says that it is lost
    void entryWithoutPrice_leavesTheResultWithoutOne() throws Exception {
        JsonNode product = stock.product();
        JsonNode priced = client.entry(product);
        JsonNode unpriced = client.entry(product, "price", null);
        JsonNode alsoUnpriced = client.entry(product, "price", null);

        assertThat(merged(merge(priced, unpriced), priced, unpriced).has("value")).isFalse();
        assertThat(preview(merge(current(priced, unpriced))).at("/result/priceMissing").asBoolean()).isTrue();
        assertThat(preview(merge(current(unpriced, alsoUnpriced))).at("/result/priceMissing").asBoolean()).isFalse();
        assertThat(preview(merge(current(priced, client.entry(product)))).at("/result/priceMissing").asBoolean())
                .isFalse();
    }

    @Test // FM-BK-14, FM-P-4, FM-BK-3: kept where all agree, else nobody can say where the mixture was bought
    void storeAndBarcode_areKeptOnlyIfAllAgree() throws Exception {
        JsonNode product = stock.product("purchaseUnitId", id(stock.packageUnit()));
        long store = id(stock.store());
        long barcode = id(stock.barcode(product, 250));
        Object[] same = {"storeId", store, "productBarcodeId", barcode};
        JsonNode one = client.entry(product, same);
        JsonNode two = client.entry(product, same);
        JsonNode elsewhere = client.entry(product, "productBarcodeId", id(stock.barcode(product, 100)));
        JsonNode without = client.entry(product, "storeId", null);

        JsonNode agreed = merged(merge(one, two), one, two);
        assertThat(agreed.at("/store/id").asLong()).isEqualTo(store);
        assertThat(agreed.get("productBarcodeId").asLong()).isEqualTo(barcode);
        for (JsonNode other : List.of(elsewhere, without)) {
            JsonNode mixed = merged(merge(current(one, two, other)), one, two, other);
            assertThat(mixed.has("store")).isFalse();
            assertThat(mixed.has("productBarcodeId")).isFalse();
        }
        // The store of an entry that has given it up is still in its row, so it stays.
        client.book(MERGES, merge(current(one, elsewhere)));
        stock.assertProblem(stock.deleteMaster("/api/v1/stores", stock.master("/api/v1/stores/" + store)), 409,
                "STORE_IN_USE");
    }

    // --- places -----------------------------------------------------------------------------------------------------

    @Test // FM-BK-12, FM-BK-14, Q-NF-5: what gets in or out of a freezer gets its date before the earliest counts
    void freezer_changesTheDatesOfWhatGetsInOrOut() throws Exception {
        JsonNode product = stock.product("dueDaysAfterFreezing", 90, "dueDaysAfterThawing", 5, "dueDaysAfterOpen", 2);
        long freezer = id(client.location("FREEZER"));
        long shelf = id(stock.location());
        JsonNode frozen = client.entry(product, "locationId", freezer, "dueDate", "2027-03-01");
        JsonNode fresh = client.entry(product, "amount", 100, "locationId", shelf, "dueDate", "2026-04-01");

        JsonNode inside = merged(merge(frozen, fresh), frozen, fresh);
        assertThat(text(inside, "dueDate")).isEqualTo(DAY.plusDays(90).toString());
        assertThat(text(inside, "frozenOn")).isEqualTo(DAY.toString()); // the earlier of the two days
        JsonNode shown = preview(merge(current(frozen, fresh)));
        assertThat(shown.at("/result/freezing").asBoolean()).isTrue();
        assertThat(shown.at("/result/thawing").asBoolean()).isFalse();
        assertThat(text(shown, "dueDateLatest")).isEqualTo("2027-03-01");

        JsonNode takenOut = preview(with(merge(current(frozen, fresh)), "locationId", shelf)).get("result");
        assertThat(takenOut.get("thawing").asBoolean()).isTrue();
        assertThat(takenOut.get("freezing").asBoolean()).isFalse();

        JsonNode outside = merged(with(merge(current(frozen, fresh)), "locationId", shelf, "dueDateRule", "LATEST"),
                frozen, fresh);
        assertThat(text(outside, "dueDate")).isEqualTo("2026-04-01"); // later than five days after thawing
        assertThat(text(outside, "frozenOn")).isEqualTo("none");

        JsonNode opened = client.entry(product, "amount", 1, "locationId", shelf, "opened", true, "dueDate",
                "2026-05-01");
        JsonNode thawed = merged(with(merge(current(frozen, opened)), "locationId", shelf), frozen, opened);
        assertThat(text(thawed, "dueDate")).isEqualTo(DAY.plusDays(2).toString()); // thawed among opened stock

        assertThat(text(merged(with(merge(current(frozen, fresh)), "locationId", shelf, "useDefaults", false),
                frozen, fresh), "dueDate")).isEqualTo("2026-04-01");
    }

    @Test // FM-BK-12, FM-BK-14: the preview warns, the booking wants the confirmation
    void notFreezable_needsAConfirmation() throws Exception {
        JsonNode product = stock.product("freezable", false);
        JsonNode one = client.entry(product);
        JsonNode other = client.entry(product);
        Map<String, Object> request = with(merge(one, other), "locationId", id(client.location("FREEZER")));

        assertThat(preview(request).at("/result/notFreezable").asBoolean()).isTrue();
        stock.assertViolations(client.send(MERGES, request), "confirmNotFreezable:NOT_FREEZABLE");
        merged(with(request, "confirmNotFreezable", true), one, other);
    }

    @Test // FM-BK-14: the place of the target may be inactive, any other may not
    void location_isActiveOrThatOfTheTarget() throws Exception {
        JsonNode product = stock.product();
        JsonNode home = stock.location();
        JsonNode target = client.entry(product, "locationId", id(home));
        JsonNode other = client.entry(product, "amount", 1);
        client.deactivateLocation(home);

        assertThat(merged(with(merge(target, other), "locationId", id(home)), target, other).get("location"))
                .isEqualTo(target.get("location"));
        stock.assertViolations(client.refused(MERGES, with(merge(current(target, other)), "targetEntryId", id(other),
                "locationId", id(home))), "locationId:REFERENCE_INACTIVE");
    }

    // --- refusals ---------------------------------------------------------------------------------------------------

    private void assertNotPossible(Map<String, Object> request, String... expected) throws Exception {
        JsonNode problem = stock.assertProblem(client.refused(MERGES, request), 422, "MERGE_NOT_POSSIBLE");
        assertThat(errors(problem)).containsExactly(expected);
    }

    private static List<String> errors(JsonNode problem) {
        return Stream.of(problem.get("errors")).flatMap(errors -> errors.values().stream()).map(error -> {
            assertThat(error.get("message").asString()).isNotBlank();
            return error.get("field").asString() + ":" + error.get("code").asString();
        }).toList();
    }

    @Test // FM-BK-14: the same product and the same state, which may be none
    void differentProductsOrStates_areRefused() throws Exception {
        JsonNode product = stock.product();
        JsonNode fresh = client.entry(product);
        JsonNode stranger = client.entry(stock.product());
        JsonNode cooking = transitions.transition(product);
        JsonNode cooked = transitions.changed(client.entry(product), cooking);
        JsonNode alsoCooked = transitions.changed(client.entry(product), cooking);

        assertNotPossible(merge(fresh, stranger, cooked), "entries[1].stockEntryId:MERGE_PRODUCT_DIFFERS",
                "entries[2].stockEntryId:MERGE_STATE_DIFFERS");
        assertNotPossible(with(merge(fresh, cooked), "targetEntryId", id(cooked)),
                "entries[0].stockEntryId:MERGE_STATE_DIFFERS");
        assertThat(merged(merge(cooked, alsoCooked), cooked, alsoCooked).at("/state/id"))
                .isEqualTo(cooking.at("/toState/id"));
    }

    @Test // FM-BK-14: at least two different entries, the target one of them; every violated rule at its field
    void violations_areNamedTogether() throws Exception {
        JsonNode product = stock.product();
        JsonNode one = client.entry(product);
        JsonNode other = client.entry(product);

        stock.assertViolations(client.refused(MERGES, merge(one)), "entries:SIZE");
        stock.assertViolations(client.refused(MERGES, body("entries", List.of(body(), body("stockEntryId", 1,
                "version", 0)))), "entries[0].stockEntryId:NOT_NULL", "entries[0].version:NOT_NULL");
        stock.assertViolations(client.refused(MERGES, body()), "entries:NOT_NULL");
        stock.assertViolations(client.refused(MERGES, merge(one, one)), "entries[1].stockEntryId:DUPLICATE");
        Map<String, Object> unknown = body("stockEntryId", Long.MAX_VALUE, "version", 0);
        stock.assertViolations(client.refused(MERGES, body("entries", List.of(unknown, unknown))),
                "entries[0].stockEntryId:UNKNOWN_ID", "entries[1].stockEntryId:UNKNOWN_ID");
        stock.assertViolations(client.refused(MERGES, body("entries", List.of(body("stockEntryId", id(one),
                "version", one.get("version")), unknown), "targetEntryId", id(other), "locationId", Long.MAX_VALUE,
                "keyId", Long.MAX_VALUE)), "keyId:UNKNOWN_ID", "entries[1].stockEntryId:UNKNOWN_ID",
                "targetEntryId:MERGE_TARGET_UNKNOWN", "locationId:UNKNOWN_ID");
    }

    @Test // FM-BK-14: more than can be stored
    void amountBeyondTheColumn_isRefused() throws Exception {
        JsonNode product = stock.product();
        JsonNode one = client.entry(product, "amount", 60_000_000_000L);
        JsonNode other = client.entry(product, "amount", 40_000_000_000L);

        stock.assertViolations(client.refused(MERGES, merge(one, other)), "entries:RESULT_AMOUNT_OUT_OF_RANGE");
        JsonNode less = client.entry(product, "amount", 39_999_999_999.9999);
        assertThat(amount(merged(merge(current(one, less)), one, less))).isEqualTo("99999999999.9999");
    }

    @Test // FM-BK-14, API-C-6, FM-S-2: an old state before the user is said first, a used-up entry before a changed one
    void changedAndClosedEntries_areRefusedFirst() throws Exception {
        JsonNode product = stock.product();
        JsonNode one = client.entry(product);
        JsonNode other = client.entry(product);
        JsonNode stranger = client.entry(stock.product());
        stock.expect(stock.patchJson(StockClient.ENTRIES + "/" + id(other), body("version", other.get("version"),
                "tareWeight", 12), stock.user()), 200);

        JsonNode stale = stock.assertProblem(client.refused(MERGES, with(merge(one, other, stranger), "locationId",
                Long.MAX_VALUE)), 409, "CONCURRENT_MODIFICATION");
        assertThat(errors(stale)).containsExactly("entries[1].version:CONCURRENT_MODIFICATION");

        JsonNode[] now = current(one, other);
        client.book(MERGES, merge(now));
        JsonNode closed = stock.assertProblem(client.refused(MERGES, merge(now[1], now[0], stranger)), 422,
                "STOCK_ENTRY_CLOSED");
        assertThat(errors(closed)).containsExactly("entries[0].stockEntryId:STOCK_ENTRY_CLOSED");
    }

    // --- what every booking has in common ---------------------------------------------------------------------------

    @Test // FM-BK-4, FM-BK-5, API-STOCK: key and time are checked in the preview, too, which books nothing
    void preview_showsTheHeadAndBooksNothing() throws Exception {
        JsonNode product = stock.product();
        JsonNode one = client.entry(product);
        JsonNode other = client.entry(product);
        long reason = keys.create(bookingTypes.setup(BookingType.MERGE).keyType().id(),
                new KeyDraft(StockClient.unique("Reason"), "#123456", false, true)).id();

        JsonNode preview = preview(with(merge(one, other), "keyId", reason));

        assertThat(preview.at("/key/id").asLong()).isEqualTo(reason);
        assertThat(preview.get("occurredAt").asString()).isEqualTo(DivisionClient.BOOKED_AT.toString());
        assertThat(preview.get("keyRequired").asBoolean()).isFalse();
        assertThat(stock.entry(id(one))).isEqualTo(one);
        assertThat(stock.entry(id(other))).isEqualTo(other);
        stock.assertViolations(client.refused(MERGES, with(merge(one, other), "occurredAt",
                "9999-01-01T00:00:00Z")), "occurredAt:DATE_IN_FUTURE");
    }

    @Test // FM-BK-6, FM-BK-3: once; a later booking of the target blocks the reversal
    void repetition_booksOnce() throws Exception {
        JsonNode product = stock.product();
        JsonNode one = client.entry(product);
        JsonNode other = client.entry(product);
        Map<String, Object> request = merge(one, other);
        String key = newKey();

        JsonNode first = stock.expect(stock.post(MERGES, request, key, stock.user()), 200);
        assertThat(stock.expect(stock.post(MERGES, request, key, stock.user()), 200)).isEqualTo(first);
        stock.assertViolations(stock.post(MERGES, request, null, stock.user()), "Idempotency-Key:REQUIRED");
        stock.assertProblem(stock.post(MERGES, with(request, "note", "again"), key, stock.user()), 409,
                "IDEMPOTENCY_KEY_REUSED");

        assertThat(amount(stock.entry(id(one)))).isEqualTo("1000");
        client.book(DivisionClient.OPENINGS, DivisionClient.at("stockEntryId", id(one)));
        stock.assertProblem(stock.reverse(id(first.get("transaction"))), 422, "REVERSAL_BLOCKED");
    }
}
