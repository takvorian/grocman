package de.tiktak.grocman.stock.api;

import static de.tiktak.grocman.stock.api.DivisionClient.DAY;
import static de.tiktak.grocman.stock.api.DivisionClient.TRANSFERS;
import static de.tiktak.grocman.stock.api.DivisionClient.amount;
import static de.tiktak.grocman.stock.api.DivisionClient.at;
import static de.tiktak.grocman.stock.api.DivisionClient.differences;
import static de.tiktak.grocman.stock.api.DivisionClient.transfer;
import static de.tiktak.grocman.stock.api.StockClient.ENTRIES;
import static de.tiktak.grocman.stock.api.StockClient.body;
import static de.tiktak.grocman.stock.api.StockClient.decimal;
import static de.tiktak.grocman.stock.api.StockClient.id;
import static de.tiktak.grocman.stock.api.StockClient.newKey;
import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.common.domain.BookingType;
import de.tiktak.grocman.key.domain.BookingKeyService;
import de.tiktak.grocman.key.domain.BookingTypeService;
import de.tiktak.grocman.key.domain.KeyDraft;
import de.tiktak.grocman.masterdata.domain.UnitService;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.TestUsers;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Transfers, their freezer rules and their preview (FM-BK-11, FM-BK-12, FM-CH-3, FM-CT-4). */
@IntegrationTest
class TransfersIT {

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

    @BeforeEach
    void setUp() {
        client = new DivisionClient(mvc, json, units, users);
        stock = client.stock();
    }

    @Test // FM-BK-11, FM-BK-3: the whole amount moves the entry itself; everything else stays
    void wholeEntry_movesItself() throws Exception {
        JsonNode entry = client.entry(stock.product(), "dueDate", "2026-09-01", "chillFrom", "2026-08-01");
        Map<String, JsonNode> before = client.content(id(entry));
        JsonNode shelf = stock.location();

        for (Map<String, Object> amount : List.of(body(), body("amount", 0.5, "unit", "kg"))) { // FM-U-5
            Map<String, Object> line = body("stockEntryId", id(entry), "locationId", id(shelf));
            line.putAll(amount);
            JsonNode booked = client.book(TRANSFERS, at("lines", List.of(line)));

            assertThat(booked.at("/transaction/type").asString()).isEqualTo("TRANSFER");
            assertThat(booked.get("entries")).hasSize(1);
            assertThat(differences(entry, booked.at("/entries/0"))).containsExactly("location");
            assertThat(booked.at("/entries/0/location/id").asLong()).isEqualTo(id(shelf));
            JsonNode row = booked.at("/transaction/rows/0");
            assertThat(decimal(row.get("amount"))).isZero();
            assertThat(row.at("/locationFrom/id")).isEqualTo(entry.at("/location/id"));
            assertThat(row.has("enteredAmount")).isEqualTo(!amount.isEmpty());
            client.assertReversible(booked, id(entry), before);
        }
    }

    @Test // FM-BK-11, FM-CT-4, D50, FM-BK-3: a part becomes an entry that inherits everything else
    void part_becomesAnEntryOfItsOwn() throws Exception {
        JsonNode entry = client.entry(stock.product(), "dueDate", "2026-09-01", "chillFrom", "2026-08-01", "opened",
                true);
        Map<String, JsonNode> before = client.content(id(entry));

        JsonNode booked = client.book(TRANSFERS, transfer("stockEntryId", id(entry), "amount", 0.1205, "unit", "kg",
                "locationId", id(stock.location())));

        JsonNode rest = booked.at("/entries/0");
        JsonNode part = booked.at("/entries/1");
        assertThat(id(rest)).isEqualTo(id(entry));
        assertThat(amount(rest)).isEqualTo("379.5");
        assertThat(amount(part)).isEqualTo("120.5");
        assertThat(differences(entry, rest)).containsExactly("stockAmount", "value");
        assertThat(differences(entry, part)).containsExactly("location", "stockAmount", "value");
        assertThat(decimal(part.get("value")).add(decimal(rest.get("value")))).isEqualByComparingTo("1.99");
        JsonNode created = booked.at("/transaction/rows/1");
        assertThat(booked.at("/transaction/rows/0").has("enteredAmount")).isFalse();
        assertThat(decimal(created.get("enteredAmount"))).isEqualByComparingTo("0.1205");
        assertThat(created.at("/enteredUnit/abbreviation").asString()).isEqualTo("kg");
        assertThat(created.at("/locationFrom/id")).isEqualTo(entry.at("/location/id"));
        client.assertReversible(booked, id(entry), before);
    }

    @Test // FM-U-3, FM-P-4: the package of the barcode the entry was bought with, which the part keeps
    void packages_areThoseOfTheEntry() throws Exception {
        JsonNode product = stock.product("purchaseUnitId", id(stock.packageUnit()));
        JsonNode barcode = stock.barcode(product, 250);
        stock.barcode(product, 1000);
        JsonNode entry = stock.purchase("productId", id(product), "productBarcodeId", id(barcode), "amount", 3)
                .at("/entries/0");

        JsonNode booked = client.book(TRANSFERS, transfer("stockEntryId", id(entry), "amount", 1, "unit",
                product.at("/purchaseUnit/id").asString(), "locationId", id(stock.location())));

        assertThat(amount(booked.at("/entries/1"))).isEqualTo("250");
        assertThat(booked.at("/entries/1/productBarcodeId").asLong()).isEqualTo(id(barcode));
    }

    @Test // FM-BK-11: an equal entry at the target stays apart
    void equalEntryAtTheTarget_isNotMerged() throws Exception {
        JsonNode product = stock.product();
        JsonNode entry = stock.entryOf(product, 500, 2);
        JsonNode there = stock.location();
        for (int time = 0; time < 2; time++) {
            client.book(TRANSFERS, transfer("stockEntryId", id(entry), "amount", 100, "unit", "g", "locationId",
                    id(there)));
        }

        JsonNode moved = stock.expect(stock.getAs(ENTRIES + "?locationId=" + id(there), stock.user()), 200);

        assertThat(moved.get("content")).hasSize(2).allSatisfy(part -> assertThat(amount(part)).isEqualTo("100"));
    }

    private JsonNode moved(JsonNode product, JsonNode from, JsonNode to, Object... line) throws Exception {
        return moved(client.entry(product, "locationId", id(from), "dueDate", "2026-06-01"), to, line);
    }

    /** The entry moved as a whole; the preview promises the same and a reversal undoes it. */
    private JsonNode moved(JsonNode entry, JsonNode to, Object... line) throws Exception {
        Map<String, JsonNode> before = client.content(id(entry));
        Map<String, Object> request = body("stockEntryId", id(entry), "locationId", id(to));
        request.putAll(body(line));
        JsonNode part = client.previewLine(TRANSFERS, at("lines", List.of(request))).at("/parts/0");
        JsonNode booked = client.book(TRANSFERS, at("lines", List.of(request)));
        JsonNode after = booked.at("/entries/0");
        for (String property : List.of("dueDate", "frozenOn", "location", "stockAmount", "chillFrom", "value")) {
            assertThat(part.get(property)).as(property).isEqualTo(after.get(property));
        }
        assertThat(part.get("dueDateOld")).isEqualTo(before.get("dueDate"));
        assertThat(part.get("chillFromOld")).isEqualTo(before.get("chillFrom"));
        client.assertReversible(booked, id(entry), before);
        return after;
    }

    @Test // FM-CH-1, FM-CH-3, FM-BK-12, FM-BK-3: to be chilled so many days before the date it has now
    void chillFrom_followsAChangedDueDate() throws Exception {
        JsonNode product = stock.product("dueDaysAfterFreezing", 90, "dueDaysAfterThawing", 5, "chillMode",
                "DAYS_BEFORE_DUE", "chillDays", 2);
        JsonNode freezer = client.location("FREEZER");
        JsonNode shelf = client.location("NORMAL");

        assertThat(chillFrom(moved(product, freezer, shelf))).isEqualTo(DAY.plusDays(3).toString());
        assertThat(chillFrom(moved(product, shelf, freezer))).isEqualTo(DAY.plusDays(88).toString());
        assertThat(chillFrom(moved(product, shelf, stock.location(), "dueDate", "2027-01-10")))
                .isEqualTo("2027-01-08");
    }

    @Test // FM-CH-1, FM-CH-3: whatever it was, as long as the date stays or the rule does not count from it
    void chillFrom_staysOtherwise() throws Exception {
        JsonNode freezer = client.location("FREEZER");
        JsonNode shelf = client.location("NORMAL");
        Object[] own = {"locationId", id(freezer), "dueDate", "2026-06-01", "chillFrom", "2026-04-04"};

        JsonNode beforeDue = stock.product("dueDaysAfterThawing", 5, "chillMode", "DAYS_BEFORE_DUE", "chillDays", 2);
        assertThat(chillFrom(moved(client.entry(beforeDue, own), client.location("FREEZER"))))
                .isEqualTo("2026-04-04");
        assertThat(chillFrom(moved(client.entry(beforeDue, own), shelf, "dueDate", "2026-06-01")))
                .isEqualTo("2026-04-04");
        JsonNode afterPurchase = stock.product("dueDaysAfterThawing", 5, "chillMode", "DAYS_AFTER_PURCHASE",
                "chillDays", 2);
        assertThat(chillFrom(moved(client.entry(afterPurchase, own), shelf))).isEqualTo("2026-04-04");
        JsonNode without = stock.product("dueDaysAfterThawing", 5);
        assertThat(chillFrom(moved(client.entry(without, own), shelf))).isEqualTo("2026-04-04");
    }

    @Test // FM-BK-11, FM-CH-1, D57: the user's own day wins over the rule, or there is none
    void chillFrom_canBeGivenOrLeftEmpty() throws Exception {
        JsonNode product = stock.product("dueDaysAfterThawing", 5, "chillMode", "DAYS_BEFORE_DUE", "chillDays", 2);
        JsonNode freezer = client.location("FREEZER");
        JsonNode shelf = client.location("NORMAL");

        assertThat(chillFrom(moved(product, freezer, shelf, "chillFrom", "2026-03-30"))).isEqualTo("2026-03-30");
        assertThat(chillFrom(moved(product, freezer, shelf, "leaveEmpty", List.of("CHILL_FROM")))).isEqualTo("none");
        assertThat(chillFrom(moved(product, shelf, stock.location(), "amount", 500, "unit", "g", "leaveEmpty",
                List.of("CHILL_FROM", "CHILL_FROM")))).isEqualTo("none");
        assertThat(chillFrom(moved(product, freezer, shelf, "leaveEmpty", List.of())))
                .isEqualTo(DAY.plusDays(3).toString());
    }

    @Test // FM-BK-11, D57: only a day to chill from is taken away here, and none that is given
    void fieldsThatCannotBeLeftEmpty_areNamed() throws Exception {
        JsonNode entry = client.entry(stock.product());
        long shelf = id(stock.location());

        stock.assertViolations(client.refused(TRANSFERS, transfer("stockEntryId", id(entry), "locationId", shelf,
                "chillFrom", "2026-03-30", "leaveEmpty", List.of("CHILL_FROM", "DUE_DATE", "TARE_WEIGHT"))),
                "lines[0].leaveEmpty[0]:NOT_APPLICABLE", "lines[0].leaveEmpty[1]:NOT_APPLICABLE",
                "lines[0].leaveEmpty[2]:NOT_APPLICABLE");
        stock.assertViolations(client.refused(TRANSFERS, transfer("stockEntryId", id(entry), "locationId", shelf,
                "leaveEmpty", Arrays.asList("CHILL_FROM", null))), "lines[0].leaveEmpty[1]:NOT_NULL");
    }

    @Test // FM-BK-6, FM-CH-1: another day, an empty one or another version is another request
    void repetitionWithOtherDates_isAnotherRequest() throws Exception {
        JsonNode entry = client.entry(stock.product());
        String key = newKey();
        Map<String, Object> line = body("stockEntryId", id(entry), "version", entry.get("version"), "locationId",
                id(stock.location()), "chillFrom", "2026-03-30");
        Map<String, Object> request = at("lines", List.of(line));
        JsonNode first = stock.expect(stock.post(TRANSFERS, request, key, stock.user()), 200);
        assertThat(stock.expect(stock.post(TRANSFERS, request, key, stock.user()), 200)).isEqualTo(first);

        line.put("chillFrom", "2026-03-31");
        stock.assertProblem(stock.post(TRANSFERS, request, key, stock.user()), 409, "IDEMPOTENCY_KEY_REUSED");
        line.remove("chillFrom");
        line.put("leaveEmpty", List.of("CHILL_FROM"));
        stock.assertProblem(stock.post(TRANSFERS, request, key, stock.user()), 409, "IDEMPOTENCY_KEY_REUSED");
        line.putAll(body("chillFrom", "2026-03-30", "version", 77));
        line.remove("leaveEmpty");
        stock.assertProblem(stock.post(TRANSFERS, request, key, stock.user()), 409, "IDEMPOTENCY_KEY_REUSED");
    }

    private static String chillFrom(JsonNode entry) {
        return entry.has("chillFrom") ? entry.get("chillFrom").asString() : "none";
    }

    @Test // FM-BK-10, FM-BK-12: freezing stopped the clock of what is open; from the thawing on it runs
    void openedStock_isThawedWithTheEarlierLimit() throws Exception {
        JsonNode freezer = client.location("FREEZER");
        JsonNode shelf = client.location("NORMAL");
        JsonNode product = stock.product("dueDaysAfterOpen", 3, "dueDaysAfterThawing", 5);
        JsonNode entry = client.entry(product, "locationId", id(freezer), "dueDate", "2026-12-01", "opened", true);

        assertThat(moved(entry, client.location("FREEZER")).get("dueDate").asString()).isEqualTo("2026-12-01");
        assertThat(moved(entry, shelf).get("dueDate").asString()).isEqualTo(DAY.plusDays(3).toString());
        assertThat(moved(product, freezer, shelf).get("dueDate").asString()).isEqualTo(DAY.plusDays(5).toString());
    }

    @Test // FM-BK-12, FM-BK-3, Q-NF-5: in, out and between, with the day of the booking for the household
    void freezer_changesDueDateAndFrozenOn() throws Exception {
        JsonNode product = stock.product("dueDaysAfterFreezing", 90, "dueDaysAfterThawing", 2);
        JsonNode freezer = client.location("FREEZER");
        JsonNode shelf = client.location("NORMAL");

        JsonNode frozen = moved(product, shelf, freezer);
        assertThat(frozen.get("dueDate").asString()).isEqualTo(DAY.plusDays(90).toString());
        assertThat(frozen.get("frozenOn").asString()).isEqualTo(DAY.toString());

        JsonNode thawed = moved(product, freezer, client.location("COOLING"));
        assertThat(thawed.get("dueDate").asString()).isEqualTo(DAY.plusDays(2).toString());
        assertThat(thawed.has("frozenOn")).isFalse();

        JsonNode stillFrozen = moved(product, freezer, client.location("FREEZER"));
        assertThat(stillFrozen.get("dueDate").asString()).isEqualTo("2026-06-01");
        assertThat(stillFrozen.get("frozenOn").asString()).isNotEqualTo(DAY.toString());
    }

    @Test // FM-BK-12: a date given wins; useDefaults=false leaves the present one; frozenOn is a fact either way
    void freezerProposal_canBeOverridden() throws Exception {
        JsonNode product = stock.product("dueDaysAfterFreezing", 90);
        JsonNode freezer = client.location("FREEZER");
        JsonNode shelf = client.location("NORMAL");

        assertThat(moved(product, shelf, freezer, "dueDate", "2027-01-01").get("dueDate").asString())
                .isEqualTo("2027-01-01");
        assertThat(moved(stock.product(), shelf, freezer).get("dueDate").asString()).isEqualTo("2026-06-01");

        JsonNode entry = client.entry(product, "locationId", id(shelf));
        Map<String, Object> request = transfer("stockEntryId", id(entry), "locationId", id(freezer));
        request.put("useDefaults", false);
        JsonNode after = client.book(TRANSFERS, request).at("/entries/0");
        assertThat(after.has("dueDate")).isFalse();
        assertThat(after.get("frozenOn").asString()).isEqualTo(DAY.toString());
    }

    @Test // D35: no due date from the freezer, none accepted, but the one an old entry has may stay
    void productThatNeverExpires_getsNoDueDate() throws Exception {
        JsonNode freezer = client.location("FREEZER");
        JsonNode entry = client.entry(stock.product("neverExpires", true));
        Map<String, Object> line = body("stockEntryId", id(entry), "locationId", id(freezer), "dueDate",
                "2027-01-01");

        stock.assertViolations(client.refused(TRANSFERS, at("lines", List.of(line))), "lines[0].dueDate:NEVER_EXPIRES");
        line.remove("dueDate");
        assertThat(client.book(TRANSFERS, at("lines", List.of(line))).at("/entries/0").has("dueDate")).isFalse();

        JsonNode product = stock.product();
        JsonNode old = client.entry(product, "dueDate", "2026-06-01");
        stock.patchMaster(StockClient.PRODUCTS, body("products", List.of(body("id", id(product), "version",
                product.get("version"), "neverExpires", true))));
        assertThat(client.book(TRANSFERS, transfer("stockEntryId", id(old), "locationId", id(freezer), "dueDate",
                "2026-06-01")).at("/entries/0/dueDate").asString()).isEqualTo("2026-06-01");
    }

    @Test // FM-BK-12: the preview warns, the booking wants the confirmation
    void notFreezable_needsAConfirmation() throws Exception {
        JsonNode product = stock.product("freezable", false);
        JsonNode entry = client.entry(product);
        Map<String, Object> line = body("stockEntryId", id(entry), "locationId", id(client.location("FREEZER")));
        Map<String, Object> request = at("lines", List.of(line));

        JsonNode part = client.previewLine(TRANSFERS, request).at("/parts/0");
        assertThat(part.get("notFreezable").asBoolean()).isTrue();
        assertThat(part.get("freezing").asBoolean()).isTrue();
        stock.assertViolations(client.send(TRANSFERS, request), "lines[0].confirmNotFreezable:NOT_FREEZABLE");
        assertThat(stock.expect(client.send(TRANSFERS, request), 400).at("/errors/0/message").asString())
                .contains(product.get("name").asString());
        line.put("confirmNotFreezable", true);
        client.book(TRANSFERS, request);

        line.put("locationId", id(stock.location()));
        line.remove("confirmNotFreezable");
        client.book(TRANSFERS, request); // out of the freezer there is nothing to confirm
    }

    @Test // FM-BK-11, FM-BK-1: all lines or none, every violated rule at its line
    void violations_areNamedPerLine() throws Exception {
        JsonNode inactive = stock.location();
        client.deactivateLocation(inactive);
        long shelf = id(stock.location());
        long good = id(client.entry(stock.product()));
        long same = id(client.entry(stock.product()));
        long other = id(client.entry(stock.product()));
        long another = id(client.entry(stock.product()));

        stock.assertViolations(client.refused(TRANSFERS, body("lines", List.of(
                body("stockEntryId", good, "locationId", shelf),
                body("stockEntryId", good, "locationId", shelf),
                body("stockEntryId", Long.MAX_VALUE, "locationId", shelf),
                body("stockEntryId", same, "locationId", stock.entry(same).at("/location/id")),
                body("stockEntryId", other, "locationId", id(inactive), "amount", 1, "unit", "ml"),
                body("stockEntryId", another, "locationId", Long.MAX_VALUE, "amount", 1)),
                "keyId", Long.MAX_VALUE)), "keyId:UNKNOWN_ID", "lines[1].stockEntryId:DUPLICATE",
                "lines[2].stockEntryId:UNKNOWN_ID", "lines[3].locationId:SAME_LOCATION",
                "lines[4].locationId:REFERENCE_INACTIVE", "lines[4].unit:CONVERSION_NOT_FOUND",
                "lines[5].locationId:UNKNOWN_ID", "lines[5].unit:REQUIRED");
        stock.assertViolations(client.refused(TRANSFERS, transfer("stockEntryId", good, "locationId", shelf, "unit",
                "g")), "lines[0].amount:REQUIRED");
        stock.assertViolations(client.refused(TRANSFERS, transfer("stockEntryId", good, "locationId", shelf, "unit",
                "no such unit", "amount", 1)), "lines[0].unit:UNIT_UNKNOWN");
        stock.assertViolations(client.refused(TRANSFERS, body("lines", List.of( // both are wrong, both are named
                body("stockEntryId", good, "locationId", shelf, "unit", "no such unit"),
                body("stockEntryId", other, "locationId", shelf, "unit", client.inactiveUnit())))),
                "lines[0].amount:REQUIRED", "lines[0].unit:UNIT_UNKNOWN", "lines[1].amount:REQUIRED",
                "lines[1].unit:REFERENCE_INACTIVE");
        stock.assertViolations(client.refused(TRANSFERS, transfer("stockEntryId", good, "amount", 0, "unit", "g")),
                "lines[0].amount:POSITIVE", "lines[0].locationId:NOT_NULL");
        assertThat(stock.entry(good).at("/location/id").asLong()).isNotEqualTo(shelf);
    }

    @Test // FM-S-2: not more than there is, to the fourth decimal; nothing of a used-up entry
    void amountAboveTheEntryAndClosedEntries_areRefused() throws Exception {
        long shelf = id(stock.location());
        long entry = id(client.entry(stock.product()));
        long other = id(client.entry(stock.product()));
        Map<String, Object> request = at("lines", List.of(
                body("stockEntryId", other, "locationId", shelf),
                body("stockEntryId", entry, "amount", 500.0001, "unit", "g", "locationId", shelf)));

        JsonNode problem = stock.assertProblem(client.refused(TRANSFERS, request), 422, "STOCK_AMOUNT_EXCEEDED");
        assertThat(problem.get("errors")).hasSize(1);
        assertThat(problem.at("/errors/0/field").asString()).isEqualTo("lines[1].amount");
        JsonNode shortage = problem.at("/shortages/0"); // FM-BK-8: the same member at every endpoint
        assertThat(shortage.get("field").asString()).isEqualTo("lines[1].amount");
        assertThat(decimal(shortage.at("/requested/amount"))).isEqualByComparingTo("500.0001");
        assertThat(decimal(shortage.at("/available/amount"))).isEqualByComparingTo("500");
        assertThat(decimal(shortage.at("/availableAsEntered/amount"))).isEqualByComparingTo("500");
        assertThat(shortage.at("/availableAsEntered/unit/abbreviation").asString()).isEqualTo("g");
        assertThat(shortage.has("inOtherStates")).isFalse();
        assertThat(stock.entry(other).at("/location/id").asLong()).isNotEqualTo(shelf);

        JsonNode almostAll = client.book(TRANSFERS, transfer("stockEntryId", entry, "amount", 499.9999, "unit", "g",
                "locationId", shelf));
        assertThat(amount(almostAll.at("/entries/0"))).isEqualTo("0.0001");

        JsonNode bought = stock.purchase("productId", id(stock.product()), "amount", 1, "unit", "g");
        stock.expect(stock.reverse(id(bought.get("transaction"))), 200);
        JsonNode closed = stock.assertProblem(client.refused(TRANSFERS, transfer("stockEntryId",
                id(bought.at("/entries/0")), "locationId", shelf)), 422, "STOCK_ENTRY_CLOSED");
        assertThat(closed.at("/errors/0/field").asString()).isEqualTo("lines[0].stockEntryId");
    }

    @Test // FM-BK-11, D72, API-C-6: the version seen, right after closed entries and before every other rule
    void changedEntry_isNamedByItsVersion() throws Exception {
        JsonNode product = stock.product();
        JsonNode entry = client.entry(product);
        JsonNode other = client.entry(product);
        long version = entry.get("version").asLong();
        long shelf = id(stock.location());
        Map<String, Object> seen = body("stockEntryId", id(entry), "version", version, "amount", 100, "unit", "g",
                "locationId", shelf);
        client.book(TRANSFERS, at("lines", List.of(seen)));

        Map<String, Object> request = at("lines", List.of(
                body("stockEntryId", id(other), "version", other.get("version"), "locationId", Long.MAX_VALUE), seen));
        JsonNode problem = stock.assertProblem(client.refused(TRANSFERS, request), 409, "CONCURRENT_MODIFICATION");
        assertThat(problem.get("errors")).hasSize(1);
        assertThat(problem.at("/errors/0/field").asString()).isEqualTo("lines[1].version");
        assertThat(problem.at("/errors/0/code").asString()).isEqualTo("CONCURRENT_MODIFICATION");

        seen.remove("version");
        client.book(TRANSFERS, at("lines", List.of(seen)));
        assertThat(amount(stock.entry(id(entry)))).isEqualTo("300");
        seen.putAll(body("version", version, "amount", 300));
        long current = stock.entry(id(entry)).get("version").asLong();
        client.book(TRANSFERS, transfer("stockEntryId", id(other), "version", other.get("version"), "locationId",
                shelf));
        client.book(DivisionClient.SPLITS, at("stockEntryId", id(entry), "version", current, "parts",
                List.of(body("amount", 1, "unit", "g"))));
        stock.expect(stock.post("/api/v1/stock/consumptions", body("lines", List.of(body("stockEntryId", id(entry)))),
                newKey(), stock.user()), 200);
        stock.assertProblem(client.refused(TRANSFERS, at("lines", List.of(seen))), 422, "STOCK_ENTRY_CLOSED");
    }

    @Test // API-STOCK: the preview shows part and rest and books nothing; key and time are those of the booking
    void preview_showsPartAndRest() throws Exception {
        long reason = keys.create(bookingTypes.setup(BookingType.TRANSFER).keyType().id(),
                new KeyDraft(StockClient.unique("Reason"), "#123456", false, true)).id();
        JsonNode entry = client.entry(stock.product(), "dueDate", "2026-06-01");
        Map<String, JsonNode> before = client.content(id(entry));
        Map<String, Object> request = transfer("stockEntryId", id(entry), "amount", 200, "unit", "g", "locationId",
                id(stock.location()));
        request.put("keyId", reason);

        JsonNode answer = stock.expect(client.sendPreview(TRANSFERS, request), 200).get("preview");

        assertThat(answer.at("/key/id").asLong()).isEqualTo(reason);
        assertThat(answer.get("occurredAt").asString()).isEqualTo(DivisionClient.BOOKED_AT.toString());
        assertThat(answer.get("keyRequired").asBoolean()).isFalse();
        JsonNode part = answer.at("/lines/0/parts/0");
        JsonNode rest = answer.at("/lines/0/rest");
        assertThat(amount(part)).isEqualTo("200");
        assertThat(part.get("newEntry").asBoolean()).isTrue();
        assertThat(part.get("dueDateOld").asString()).isEqualTo("2026-06-01");
        assertThat(part.at("/locationFrom/id")).isEqualTo(rest.at("/location/id"));
        assertThat(amount(rest)).isEqualTo("300");
        assertThat(rest.get("newEntry").asBoolean()).isFalse();
        assertThat(client.content(id(entry))).isEqualTo(before);
        request.put("keyId", Long.MAX_VALUE);
        stock.assertViolations(client.sendPreview(TRANSFERS, request), "keyId:UNKNOWN_ID");
    }

    @Test // FM-BK-3: blocked as long as a later booking counts that changed the entry or the part
    void laterBooking_blocksTheReversal() throws Exception {
        JsonNode entry = client.entry(stock.product());
        JsonNode first = client.book(TRANSFERS, transfer("stockEntryId", id(entry), "amount", 200, "unit", "g",
                "locationId", id(stock.location())));
        JsonNode second = client.book(TRANSFERS, transfer("stockEntryId", id(first.at("/entries/1")), "locationId",
                id(stock.location())));

        JsonNode problem = stock.assertProblem(stock.reverse(id(first.get("transaction"))), 422,
                "REVERSAL_BLOCKED");

        assertThat(problem.at("/blockedBy/0/id").asLong()).isEqualTo(id(second.get("transaction")));
        stock.expect(stock.reverse(id(second.get("transaction"))), 200);
        stock.expect(stock.reverse(id(first.get("transaction"))), 200);
        assertThat(amount(stock.entry(id(entry)))).isEqualTo("500");
    }

    @Test // FM-BK-6: a key belongs to one action; no body is accepted at two of these endpoints
    void sameKeyAtAnotherEndpoint_isRefused() throws Exception {
        long entry = id(client.entry(stock.product()));
        Map<String, Map<String, Object>> requests = Map.of(
                TRANSFERS, transfer("stockEntryId", entry, "amount", 100, "unit", "g", "locationId",
                        id(stock.location())),
                DivisionClient.OPENINGS, at("stockEntryId", entry, "amount", 100, "unit", "g"),
                DivisionClient.SPLITS, at("stockEntryId", entry, "parts", List.of(body("amount", 100, "unit", "g"))));

        for (String first : requests.keySet()) {
            String key = newKey();
            stock.expect(stock.post(first, requests.get(first), key, stock.user()), 200);
            for (String other : requests.keySet()) {
                if (!other.equals(first)) {
                    stock.assertProblem(stock.post(other, requests.get(other), key, stock.user()), 409,
                            "IDEMPOTENCY_KEY_REUSED");
                }
            }
        }
        assertThat(amount(stock.entry(entry))).isEqualTo("200");
    }

    @Test // FM-BK-6: the same key and body books once
    void repetition_booksOnce() throws Exception {
        JsonNode entry = client.entry(stock.product());
        Map<String, Object> request = transfer("stockEntryId", id(entry), "amount", 200, "unit", "g", "locationId",
                id(stock.location()));
        String key = newKey();

        JsonNode first = stock.expect(stock.post(TRANSFERS, request, key, stock.user()), 200);
        JsonNode second = stock.expect(stock.post(TRANSFERS, request, key, stock.user()), 200);

        assertThat(second).isEqualTo(first);
        assertThat(amount(stock.entry(id(entry)))).isEqualTo("300");
        stock.assertViolations(stock.post(TRANSFERS, request, null, stock.user()), "Idempotency-Key:REQUIRED");
    }
}
