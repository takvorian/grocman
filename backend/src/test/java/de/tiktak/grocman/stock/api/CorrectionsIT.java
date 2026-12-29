package de.tiktak.grocman.stock.api;

import static de.tiktak.grocman.stock.api.StockClient.ENTRIES;
import static de.tiktak.grocman.stock.api.StockClient.body;
import static de.tiktak.grocman.stock.api.StockClient.decimal;
import static de.tiktak.grocman.stock.api.StockClient.id;
import static de.tiktak.grocman.stock.api.StockClient.newKey;
import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.common.domain.BookingType;
import de.tiktak.grocman.key.domain.BookingKeyService;
import de.tiktak.grocman.key.domain.BookingTypeService;
import de.tiktak.grocman.key.domain.ShippedKey;
import de.tiktak.grocman.masterdata.domain.InstallationCalendar;
import de.tiktak.grocman.masterdata.domain.UnitService;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.TestUsers;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Corrections: amounts and dates set right, stock that was found, and their reversal (FM-BK-16). */
@IntegrationTest
class CorrectionsIT {

    private static final String CORRECTIONS = CorrectionController.PATH;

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
    @Autowired
    private InstallationCalendar calendar;

    private DivisionClient divisions;
    private StockClient stock;
    private JsonNode product;
    private JsonNode entry;
    private long reason;

    @BeforeEach
    void setUp() throws Exception {
        divisions = new DivisionClient(mvc, json, units, users);
        stock = divisions.stock();
        product = stock.product();
        entry = stock.purchase("productId", id(product), "amount", 500, "unit", "g", "price", 2, "dueDate",
                "2026-09-01", "chillFrom", "2026-08-25", "purchasedOn", "2026-01-15").get("entries").get(0);
        reason = keys.findShipped(ShippedKey.INVENTORY_REASON_COUNT_CORRECTION).orElseThrow().id();
    }

    /** A line for the entry of this test as it is now. */
    private Map<String, Object> line(Object... namesAndValues) throws Exception {
        Map<String, Object> line = body("stockEntryId", id(entry), "version",
                stock.entry(id(entry)).get("version").asLong());
        line.putAll(body(namesAndValues));
        return line;
    }

    private ResultActions send(String key, Object... lines) throws Exception {
        return stock.post(CORRECTIONS, body("keyId", reason, "lines", List.of(lines)), key, stock.user());
    }

    private JsonNode correct(Object... lines) throws Exception {
        return stock.expect(send(newKey(), lines), 200);
    }

    /** Books what must be refused; the preview refuses the same, with the same status, code and fields (D57 (j)). */
    private ResultActions refused(Object... lines) throws Exception {
        return divisions.refused(CORRECTIONS, body("keyId", reason, "lines", List.of(lines)));
    }

    private ResultActions sendPreview(Object... lines) throws Exception {
        return stock.post(CORRECTIONS + "?preview=true", body("lines", List.of(lines)), null, stock.user());
    }

    private JsonNode preview(Object... lines) throws Exception {
        JsonNode answer = stock.expect(sendPreview(lines), 200);
        assertThat(answer.has("transaction")).isFalse();
        assertThat(answer.get("entries")).isEmpty();
        return answer.get("preview");
    }

    private static void assertNumber(JsonNode number, String expected) {
        assertThat(decimal(number)).isEqualByComparingTo(expected);
    }

    private Map<String, Object> found(Object... namesAndValues) {
        Map<String, Object> line = body("productId", id(product));
        line.putAll(body(namesAndValues));
        return line;
    }

    @Test // FM-BK-16, FM-BK-1, D50: the request says what is there, the row the difference and its value
    void amount_isSetToWhatIsThere() throws Exception {
        JsonNode answer = correct(line("amount", 430, "unit", "g"));

        JsonNode transaction = answer.get("transaction");
        assertThat(transaction.get("type").asString()).isEqualTo("INVENTORY");
        assertThat(transaction.at("/key/id").asLong()).isEqualTo(reason);
        JsonNode row = transaction.at("/rows/0");
        assertNumber(row.get("amount"), "-70");
        assertNumber(row.get("enteredAmount"), "430");
        assertThat(row.at("/enteredUnit/abbreviation").asString()).isEqualTo("g");
        assertNumber(row.get("value"), "-0.28");
        assertThat(row.get("entryCreated").asBoolean()).isFalse();
        JsonNode after = answer.at("/entries/0");
        assertThat(id(after)).isEqualTo(id(entry));
        assertNumber(after.at("/stockAmount/amount"), "430");
        assertThat(after.get("dueDate").asString()).isEqualTo("2026-09-01");
        assertThat(after.has("closedAt")).isFalse();
    }

    @Test // FM-BK-16: more than the books say, and the smallest difference there is
    void amount_canGrowAndDifferByTheLastDecimal() throws Exception {
        assertNumber(correct(line("amount", new BigDecimal("500.0001"), "unit", "g"))
                .at("/transaction/rows/0/amount"), "0.0001");
        assertNumber(stock.entry(id(entry)).at("/stockAmount/amount"), "500.0001");
        assertNumber(correct(line("amount", 620, "unit", "g")).at("/transaction/rows/0/amount"), "119.9999");
    }

    @Test // FM-BK-16, FM-U-5: counted in packages: the package of the barcode the entry was bought with
    void amount_isConvertedWithThePackageOfTheEntry() throws Exception {
        JsonNode pack = stock.packageUnit();
        JsonNode packed = stock.product("purchaseUnitId", id(pack));
        JsonNode bought = stock.purchase("productId", id(packed), "productBarcodeId", id(stock.barcode(packed, 400)),
                "amount", 3).get("entries").get(0);
        Map<String, Object> line = body("stockEntryId", id(bought), "version", 0, "amount", 2, "unit",
                pack.get("abbreviation"));

        JsonNode shown = preview(line).at("/lines/0");
        assertNumber(shown.get("difference"), "-400");
        assertNumber(shown.get("enteredDifference"), "-1");
        assertThat(shown.at("/enteredUnit/id").asLong()).isEqualTo(id(pack));

        JsonNode answer = correct(line, line("amount", new BigDecimal("0.25"), "unit", "kg"));
        assertNumber(answer.at("/transaction/rows/0/amount"), "-400");
        assertNumber(answer.at("/transaction/rows/0/enteredAmount"), "2");
        assertNumber(answer.at("/transaction/rows/1/amount"), "-250");
        assertNumber(answer.at("/entries/1/stockAmount/amount"), "250");
    }

    @Test // FM-BK-16, FM-BK-3: where the entry was bought and with which barcode is nothing a correction changes
    void storeAndBarcode_stayWithTheEntry() throws Exception {
        long store = id(stock.store());
        long barcode = id(stock.barcode(product, 100));
        long bought = id(stock.purchase("productId", id(product), "productBarcodeId", barcode, "storeId", store,
                "amount", 500, "unit", "g").at("/entries/0"));

        JsonNode answer = correct(body("stockEntryId", bought, "version", 0, "amount", 430, "unit", "g"));
        assertOrigin(stock.entry(bought), "430", store, barcode);
        stock.expect(stock.reverse(id(answer.get("transaction"))), 200);
        assertOrigin(stock.entry(bought), "500", store, barcode);
    }

    private static void assertOrigin(JsonNode bought, String amount, long store, long barcode) {
        assertNumber(bought.at("/stockAmount/amount"), amount);
        assertThat(bought.at("/store/id").asLong()).isEqualTo(store);
        assertThat(bought.path("productBarcodeId").asLong()).isEqualTo(barcode);
    }

    @Test // FM-BK-16, FM-U-5: an amount that does not convert is a violation of its line
    void amount_mustConvert() throws Exception {
        JsonNode pack = stock.packageUnit();
        stock.assertViolations(refused(line("amount", 2, "unit", pack.get("abbreviation"))),
                "lines[0].unit:CONVERSION_NOT_FOUND");
        stock.assertViolations(refused(line("amount", new BigDecimal("99999999999"), "unit", "kg")),
                "lines[0].amount:CONVERSION_OUT_OF_RANGE");
        stock.assertViolations(refused(line("amount", 2, "unit", "nothing")), "lines[0].unit:UNIT_UNKNOWN");
    }

    @Test // FM-BK-16, FM-S-2: nothing is left: closed; only a reversal opens it again (FM-BK-3)
    void amountZero_closesTheEntry() throws Exception {
        assertThat(preview(line("amount", 0, "unit", "g")).at("/lines/0/warnings/0").asString())
                .isEqualTo("CLOSES_ENTRY");

        JsonNode answer = correct(line("amount", 0, "unit", "g"));

        assertThat(answer.at("/entries/0").has("closedAt")).isTrue();
        assertNumber(answer.at("/transaction/rows/0/amount"), "-500");
        stock.assertProblem(refused(line("amount", 10, "unit", "g")), 422, "STOCK_ENTRY_CLOSED");
        stock.assertProblem(refused(line("amount", 0, "unit", "g")), 422, "STOCK_ENTRY_CLOSED");
        stock.assertProblem(refused(line("dueDate", "2026-10-01")), 422, "STOCK_ENTRY_CLOSED");

        stock.expect(stock.reverse(id(answer.get("transaction"))), 200);
        JsonNode open = stock.entry(id(entry));
        assertThat(open.has("closedAt")).isFalse();
        assertNumber(open.at("/stockAmount/amount"), "500");
    }

    @Test // FM-S-2, D58 (h): a closed entry is named before everything else that is wrong with the request
    void closedEntry_isReportedFirst() throws Exception {
        JsonNode open = entry;
        entry = stock.entryOf(product, 5, 1);
        correct(line("amount", 0, "unit", "g"));
        Map<String, Object> request = body("occurredAt", "9999-01-01T00:00:00Z", "lines", List.of(
                body("stockEntryId", id(open), "version", 77, "amount", 1),
                body("stockEntryId", id(entry), "productId", 1),
                body("stockEntryId", id(entry), "version", 0, "amount", 1, "unit", "nothing"),
                body("productId", Long.MAX_VALUE)));

        JsonNode problem = stock.assertProblem(divisions.refused(CORRECTIONS, request), 422, "STOCK_ENTRY_CLOSED");

        List<String> named = new ArrayList<>();
        problem.get("errors").forEach(error -> {
            named.add(error.get("field").asString() + ":" + error.get("code").asString());
            assertThat(error.get("message").asString()).isNotBlank().doesNotContain("server.");
        });
        assertThat(named).containsExactly("lines[1].stockEntryId:STOCK_ENTRY_CLOSED",
                "lines[2].stockEntryId:STOCK_ENTRY_CLOSED");
        stock.assertViolations(stock.post(CORRECTIONS, request, null, stock.user()), "Idempotency-Key:REQUIRED");
    }

    @Test // FM-BK-16: another due date is a correction with the difference 0; without a rule nothing follows it
    void dueDate_isChangedWithTheDifferenceZero() throws Exception {
        JsonNode answer = correct(line("dueDate", "2026-10-15"));

        JsonNode row = answer.at("/transaction/rows/0");
        assertNumber(row.get("amount"), "0");
        assertThat(row.has("enteredAmount")).isFalse();
        assertThat(row.get("dueDateOld").asString()).isEqualTo("2026-09-01");
        assertThat(row.get("dueDateNew").asString()).isEqualTo("2026-10-15");
        assertThat(row.get("chillFromOld")).isEqualTo(row.get("chillFromNew"));
        assertThat(answer.at("/entries/0/dueDate").asString()).isEqualTo("2026-10-15");
        assertThat(answer.at("/entries/0/chillFrom").asString()).isEqualTo("2026-08-25");
    }

    /** The entry of this test is due on 30 June and, five days before it, to be chilled from 25 June. */
    private void useMilk() throws Exception {
        product = stock.product("chillMode", "DAYS_BEFORE_DUE", "chillDays", 5);
        entry = stock.purchase("productId", id(product), "amount", 1, "unit", "g", "dueDate", "2026-06-30",
                "purchasedOn", "2026-06-01").at("/entries/0");
        assertThat(entry.get("chillFrom").asString()).isEqualTo("2026-06-25");
    }

    /** What the preview shows, and what is booked: the due date and the day to chill from, "none" without one. */
    private String datesAfter(Object... namesAndValues) throws Exception {
        JsonNode shown = preview(line(namesAndValues)).at("/lines/0");
        assertThat(shown.get("warnings")).isEmpty();
        assertThat(shown.at("/before/chillFrom")).isEqualTo(stock.entry(id(entry)).path("chillFrom"));
        JsonNode booked = correct(line(namesAndValues));
        String dates = dates(booked.at("/entries/0"));
        assertThat(dates(shown.get("after"))).isEqualTo(dates);
        stock.expect(stock.reverse(id(booked.get("transaction"))), 200);
        assertThat(dates(stock.entry(id(entry)))).as("reversed").isEqualTo("2026-06-30 2026-06-25");
        return dates;
    }

    private static String dates(JsonNode content) {
        return content.path("dueDate").asString("none") + " " + content.path("chillFrom").asString("none");
    }

    @Test // FM-CH-1, FM-CH-2, D57 (a): the day to chill from follows the due date, unless the line says otherwise
    void chillFrom_followsACorrectedDueDate() throws Exception {
        useMilk();

        assertThat(datesAfter("dueDate", "2026-07-10")).isEqualTo("2026-07-10 2026-07-05");
        assertThat(datesAfter("clearDueDate", true)).isEqualTo("none none");
        assertThat(datesAfter("dueDate", "2026-07-10", "chillFrom", "2026-07-01")).isEqualTo("2026-07-10 2026-07-01");
        assertThat(datesAfter("dueDate", "2026-07-10", "clearChillFrom", true)).isEqualTo("2026-07-10 none");
        assertThat(datesAfter("clearDueDate", true, "chillFrom", "2026-06-20")).isEqualTo("none 2026-06-20");
    }

    @Test // FM-CH-1, D57 (a): a day chosen by the user stays as long as the due date does
    void chillFrom_staysWithTheDueDate() throws Exception {
        useMilk();
        correct(line("chillFrom", "2026-06-10"));

        assertThat(dates(correct(line("amount", 3, "unit", "g", "dueDate", "2026-06-30")).at("/entries/0")))
                .isEqualTo("2026-06-30 2026-06-10");
        assertThat(dates(correct(line("dueDate", "2026-07-02")).at("/entries/0")))
                .isEqualTo("2026-07-02 2026-06-27");
    }

    @Test // FM-CH-1: counted from the purchase, the day to chill from has nothing to do with the due date
    void chillFrom_countedFromThePurchaseStays() throws Exception {
        product = stock.product("chillMode", "DAYS_AFTER_PURCHASE", "chillDays", 2);
        entry = stock.purchase("productId", id(product), "amount", 1, "unit", "g", "dueDate", "2026-06-30",
                "purchasedOn", "2026-06-01").at("/entries/0");

        assertThat(dates(correct(line("dueDate", "2026-07-10")).at("/entries/0"))).isEqualTo("2026-07-10 2026-06-03");
    }

    @Test // FM-BK-16, W03.7: dates are cleared, and the day to chill from is changed for itself
    void dates_areClearedAndChanged() throws Exception {
        JsonNode cleared = correct(line("clearDueDate", true, "chillFrom", "2026-08-20"));
        assertThat(cleared.at("/entries/0").has("dueDate")).isFalse();
        assertThat(cleared.at("/entries/0/chillFrom").asString()).isEqualTo("2026-08-20");
        assertThat(cleared.at("/transaction/rows/0").has("dueDateNew")).isFalse();
        assertThat(cleared.at("/transaction/rows/0/chillFromOld").asString()).isEqualTo("2026-08-25");

        JsonNode both = correct(line("amount", 499, "unit", "g", "dueDate", "2026-09-02", "clearChillFrom", true));
        assertNumber(both.at("/transaction/rows/0/amount"), "-1");
        assertThat(both.at("/entries/0/dueDate").asString()).isEqualTo("2026-09-02");
        assertThat(both.at("/entries/0").has("chillFrom")).isFalse();
    }

    @Test // FM-BK-16: the difference 0 without any other change is no booking; the field the user filled in is named
    void lineThatChangesNothing_isRefused() throws Exception {
        String nothing = ":NOTHING_CHANGED";
        stock.assertViolations(refused(line("amount", 500, "unit", "g", "dueDate", "2026-09-01")),
                "lines[0].amount" + nothing);
        stock.assertViolations(refused(line("dueDate", "2026-09-01")), "lines[0].dueDate" + nothing);
        stock.assertViolations(refused(line("chillFrom", "2026-08-25")), "lines[0].chillFrom" + nothing);
        stock.assertViolations(refused(line()), "lines[0].stockEntryId" + nothing);
        stock.assertViolations(refused(line("clearDueDate", false)), "lines[0].stockEntryId" + nothing);
        correct(line("clearDueDate", true, "clearChillFrom", true));
        stock.assertViolations(refused(line("clearDueDate", true)), "lines[0].dueDate" + nothing);
        stock.assertViolations(refused(line("clearChillFrom", true)), "lines[0].chillFrom" + nothing);
    }

    @Test // FM-BK-16, FM-BK-6: outdated, or repeated with a new key: never applied twice
    void outdatedCorrection_isRefused() throws Exception {
        Map<String, Object> outdated = line("amount", 480, "unit", "g");
        correct(outdated);

        JsonNode problem = stock.assertProblem(refused(outdated), 409, "CONCURRENT_MODIFICATION");

        assertThat(problem.at("/errors/0/field").asString()).isEqualTo("lines[0].version");
        assertThat(problem.at("/errors/0/message").asString()).isNotBlank();
        assertNumber(stock.entry(id(entry)).at("/stockAmount/amount"), "480");
        Map<String, Object> seen = line("amount", 470, "unit", "g");
        stock.expect(stock.patchJson(ENTRIES + "/" + id(entry), body("version", seen.get("version"), "note",
                "half eaten"), stock.user()), 200);
        stock.assertProblem(refused(seen), 409, "CONCURRENT_MODIFICATION");
    }

    @Test // FM-BK-6: the same request again gets the first answer and books nothing
    void repetition_returnsTheFirstAnswer() throws Exception {
        String key = newKey();
        Map<String, Object> line = line("amount", 480, "unit", "g");
        Map<String, Object> discovery = found("amount", 5, "unit", "g");

        MockHttpServletResponse first = send(key, line, discovery).andReturn().getResponse();
        MockHttpServletResponse second = send(key, line, discovery).andReturn().getResponse();

        assertThat(first.getStatus()).isEqualTo(200);
        assertThat(second.getStatus()).isEqualTo(200);
        assertThat(second.getContentAsByteArray()).isEqualTo(first.getContentAsByteArray());
        assertThat(entriesOfProduct()).isEqualTo(2);
        stock.assertProblem(send(key, discovery), 409, "IDEMPOTENCY_KEY_REUSED");
        stock.assertViolations(send(null, discovery), "Idempotency-Key:REQUIRED");
    }

    private int entriesOfProduct() throws Exception {
        return stock.expect(stock.getAs(ENTRIES + "?productId=" + id(product), stock.user()), 200)
                .get("totalElements").asInt();
    }

    @Test // FM-BK-4: the reason is required as shipped, and it is one of the key type of corrections
    void reason_isRequired() throws Exception {
        assertThat(bookingTypes.setup(BookingType.INVENTORY).required()).isTrue();
        List<Map<String, Object>> lines = List.of(line("amount", 1, "unit", "g"));
        long other = keys.findShipped(ShippedKey.SPOILAGE_REASON_OTHER).orElseThrow().id();

        stock.assertViolations(stock.post(CORRECTIONS, body("lines", lines), newKey(), stock.user()),
                "keyId:REQUIRED");
        assertThat(stock.expect(stock.post(CORRECTIONS, body("lines", lines, "keyId", other), newKey(),
                stock.user()), 400).at("/errors/0/field").asString()).isEqualTo("keyId");
        assertThat(stock.expect(stock.post(CORRECTIONS + "?preview=true", body("lines", lines, "keyId", other), null,
                stock.user()), 400).at("/errors/0/field").asString()).isEqualTo("keyId");
        assertThat(preview(lines.getFirst()).get("keyRequired").asBoolean()).isTrue();
    }

    @Test // FM-BK-16: a line is of one kind; every violation of the shape is named
    void lines_areEitherAnEntryOrAFind() throws Exception {
        stock.assertViolations(refused(body("amount", 1, "unit", "g"),
                        body("stockEntryId", id(entry), "amount", 1),
                        line("unit", "g"),
                        line("productId", id(product), "locationId", 1, "stateId", 1, "price", 1, "storeId", 1,
                                "purchasedOn", "2026-01-01", "opened", false, "containerTypeId", 1, "tareWeight", 1,
                                "note", "x", "productBarcodeId", 1, "confirmNotFreezable", false),
                        line("dueDate", "2026-09-09", "clearDueDate", true, "chillFrom", "2026-09-09",
                                "clearChillFrom", true),
                        found("version", 0, "clearDueDate", false, "clearChillFrom", true, "amount", 0)),
                "lines[0].stockEntryId:REQUIRED", "lines[1].version:REQUIRED", "lines[1].unit:REQUIRED",
                "lines[2].amount:REQUIRED", "lines[3].productId:NOT_APPLICABLE",
                "lines[3].locationId:NOT_APPLICABLE", "lines[3].stateId:NOT_APPLICABLE",
                "lines[3].price:NOT_APPLICABLE", "lines[3].storeId:NOT_APPLICABLE",
                "lines[3].purchasedOn:NOT_APPLICABLE", "lines[3].opened:NOT_APPLICABLE",
                "lines[3].containerTypeId:NOT_APPLICABLE", "lines[3].tareWeight:NOT_APPLICABLE",
                "lines[3].note:NOT_APPLICABLE", "lines[3].confirmNotFreezable:NOT_APPLICABLE",
                "lines[3].productBarcodeId:NOT_APPLICABLE",
                "lines[4].clearDueDate:NOT_APPLICABLE", "lines[4].clearChillFrom:NOT_APPLICABLE",
                "lines[5].version:NOT_APPLICABLE", "lines[5].clearDueDate:NOT_APPLICABLE",
                "lines[5].clearChillFrom:NOT_APPLICABLE", "lines[5].amount:POSITIVE");
        stock.assertViolations(refused(line("amount", -1, "unit", "g")), "lines[0].amount:POSITIVE_OR_ZERO");
        stock.assertViolations(refused(), "lines:NOT_EMPTY");
    }

    @Test // FM-BK-16: every line is judged, and nothing is booked when one is wrong
    void violationsOfAllLines_areReportedTogether() throws Exception {
        long unknown = Long.MAX_VALUE;
        stock.assertViolations(refused(line("amount", 1, "unit", "g"), line("amount", 2, "unit", "g"),
                        body("stockEntryId", unknown, "version", 0, "amount", 1, "unit", "g"),
                        found("amount", 1, "unit", "g", "stateId", unknown, "locationId", unknown)),
                "lines[1].stockEntryId:DUPLICATE", "lines[2].stockEntryId:UNKNOWN_ID",
                "lines[3].stateId:UNKNOWN_ID", "lines[3].locationId:UNKNOWN_ID");
        assertNumber(stock.entry(id(entry)).at("/stockAmount/amount"), "500");
    }

    @Test // FM-BK-16, D35: no due date for a product that never expires
    void productThatNeverExpires_getsNoDueDate() throws Exception {
        JsonNode salt = stock.product("neverExpires", true);
        JsonNode bought = stock.entryOf(salt, 100, 1);

        stock.assertViolations(refused(body("stockEntryId", id(bought), "version", 0, "dueDate",
                        "2027-01-01"), body("productId", id(salt), "amount", 1, "unit", "g", "dueDate", "2027-01-01")),
                "lines[0].dueDate:NEVER_EXPIRES", "lines[1].dueDate:NEVER_EXPIRES");
    }

    @Test // FM-BK-16, FM-P-3: what is in stock can be set right whatever became of its product
    void entryOfAProductNoLongerTracked_isCorrected() throws Exception {
        stock.patchMaster(StockClient.PRODUCTS, body("products", List.of(body("id", id(product), "version",
                product.get("version"), "stockTracked", false, "active", false))));

        assertNumber(correct(line("amount", 0, "unit", "g")).at("/transaction/rows/0/amount"), "-500");
    }

    @Test // FM-BK-16: a found entry has everything a purchase has, and a state; it is no purchase
    void found_createsAnEntry() throws Exception {
        long state = id(stock.state());
        long location = id(stock.location());
        long store = id(stock.store());
        long tin = id(stock.containerType(80));

        JsonNode answer = correct(found("amount", new BigDecimal("0.5"), "unit", "kg", "locationId", location,
                "stateId", state, "dueDate", "2026-12-01", "chillFrom", "2026-11-20", "purchasedOn", "2025-12-24",
                "price", 3, "storeId", store, "opened", true, "containerTypeId", tin, "note", "behind the flour"));

        JsonNode created = answer.at("/entries/0");
        assertThat(id(created)).isNotEqualTo(id(entry));
        assertNumber(created.at("/stockAmount/amount"), "500");
        assertNumber(created.get("value"), "3");
        assertNumber(created.get("tareWeight"), "80");
        assertThat(created.at("/location/id").asLong()).isEqualTo(location);
        assertThat(created.at("/state/id").asLong()).isEqualTo(state);
        assertThat(created.at("/store/id").asLong()).isEqualTo(store);
        assertThat(created.at("/containerType/id").asLong()).isEqualTo(tin);
        assertThat(created.get("opened").asBoolean()).isTrue();
        assertThat(created.get("note").asString()).isEqualTo("behind the flour");
        assertThat(created.get("dueDate").asString()).isEqualTo("2026-12-01");
        assertThat(created.get("chillFrom").asString()).isEqualTo("2026-11-20");
        assertThat(created.get("purchasedOn").asString()).isEqualTo("2025-12-24");
        JsonNode row = answer.at("/transaction/rows/0");
        assertThat(answer.at("/transaction/type").asString()).isEqualTo("INVENTORY");
        assertThat(row.get("entryCreated").asBoolean()).isTrue();
        assertNumber(row.get("amount"), "500");
        assertNumber(row.get("enteredAmount"), "0.5");
        assertThat(row.at("/stateTo/id").asLong()).isEqualTo(state);
        assertThat(row.has("stateFrom")).isFalse();
        assertThat(stock.master("/api/v1/products/" + id(product) + "/prices").get("entries"))
                .as("only the price of the purchase the test starts with (FM-PR-2)").singleElement()
                .satisfies(price -> assertThat(price.at("/entry/stockTransactionId").asLong())
                        .isNotEqualTo(id(answer.get("transaction"))));
    }

    @Test // FM-BK-16, FM-BK-7: what a found entry leaves out gets the proposals of a purchase, or stays empty
    void found_getsTheProposalsOfAPurchase() throws Exception {
        JsonNode milk = stock.product("defaultDueDays", 30, "chillMode", "DAYS_BEFORE_DUE", "chillDays", 5);
        Map<String, Object> line = body("productId", id(milk), "amount", 7);

        JsonNode created = correct(line).at("/entries/0");
        assertThat(created.get("dueDate").asString()).isEqualTo(calendar.today().plusDays(30).toString());
        assertThat(created.get("chillFrom").asString()).isEqualTo(calendar.today().plusDays(25).toString());
        assertThat(created.at("/location/id").asLong()).isEqualTo(milk.at("/defaultLocation/id").asLong());

        stock.assertViolations(stock.post(CORRECTIONS, body("keyId", reason, "useDefaults", false, "lines",
                List.of(line)), newKey(), stock.user()), "lines[0].unit:REQUIRED", "lines[0].locationId:REQUIRED");
    }

    @Test // FM-BK-16, FM-P-3, FM-L-1: the rules of a purchase hold for a found entry too
    void found_followsTheRulesOfAPurchase() throws Exception {
        JsonNode untracked = stock.product("stockTracked", false);
        JsonNode location = stock.location();
        stock.putMaster("/api/v1/locations/" + id(location), body("name", location.get("name"), "type", "NORMAL",
                "active", false, "version", location.get("version")));
        JsonNode state = stock.state();
        stock.putMaster("/api/v1/states/" + id(state), body("name", state.get("name"), "color", "#AA3300", "active",
                false, "version", state.get("version")));

        List<Map<String, Object>> lines = new ArrayList<>(List.of(line("amount", 3, "unit", "g"),
                body("productId", id(untracked), "amount", 1, "unit", "g"),
                found("amount", 1, "unit", "g", "locationId", id(location), "stateId", id(state))));
        String[] rules = {"lines[1].productId:PRODUCT_NOT_STOCK_TRACKED", "lines[2].locationId:REFERENCE_INACTIVE",
                "lines[2].stateId:REFERENCE_INACTIVE"};
        stock.assertViolations(refused(lines.toArray()), rules);

        lines.add(found("unit", "g"));
        stock.assertViolations(sendPreview(lines.toArray()), rules);
        stock.assertViolations(send(newKey(), lines.toArray()), rules[0], rules[1], rules[2],
                "lines[3].amount:REQUIRED");
    }

    @Test // FM-BK-16, D59: a form of found stock that is not filled in yet gets its proposals; the booking refuses it
    void previewOfFoundStock_acceptsWhatIsNotFilledInYet() throws Exception {
        JsonNode milk = stock.product("defaultDueDays", 30, "chillMode", "DAYS_BEFORE_DUE", "chillDays", 5);
        Map<String, Object> withoutAmount = body("productId", id(milk), "price", 2);

        JsonNode shown = preview(withoutAmount).at("/lines/0");
        for (String absent : List.of("difference", "enteredDifference", "value", "before")) {
            assertThat(shown.has(absent)).as(absent).isFalse();
        }
        assertThat(shown.at("/enteredUnit/id")).as("a proposal").isEqualTo(shown.at("/unit/id"));
        assertThat(shown.get("after").has("stockAmount")).isFalse();
        assertThat(shown.at("/after/location/id")).isEqualTo(milk.at("/defaultLocation/id"));
        assertThat(shown.at("/after/purchasedOn").asString()).isEqualTo(calendar.today().toString());
        assertThat(shown.at("/after/dueDate").asString()).isEqualTo(calendar.today().plusDays(30).toString());
        assertThat(shown.at("/after/chillFrom").asString()).isEqualTo(calendar.today().plusDays(25).toString());
        stock.assertViolations(send(newKey(), withoutAmount), "lines[0].amount:REQUIRED");

        JsonNode homeless = stock.product("defaultLocationId", null, "defaultDueDays", 30);
        Map<String, Object> withoutLocation = body("productId", id(homeless), "amount", 3, "unit", "g");

        shown = preview(withoutLocation).at("/lines/0");
        assertNumber(shown.get("difference"), "3");
        assertThat(shown.get("after").has("location")).isFalse();
        assertThat(shown.at("/after/dueDate").asString()).isEqualTo(calendar.today().plusDays(30).toString());
        stock.assertViolations(send(newKey(), withoutLocation), "lines[0].locationId:REQUIRED");
    }

    @Test // FM-BK-16, D59: without proposals even the unit may be missing in a preview; an amount alone has no difference
    void previewOfFoundStock_acceptsAMissingUnit() throws Exception {
        Map<String, Object> request = body("keyId", reason, "useDefaults", false, "lines", List.of(found("amount", 3)));

        JsonNode shown = divisions.previewLine(CORRECTIONS, request);
        for (String absent : List.of("difference", "enteredDifference", "enteredUnit", "value")) {
            assertThat(shown.has(absent)).as(absent).isFalse();
        }
        stock.assertViolations(divisions.send(CORRECTIONS, request), "lines[0].unit:REQUIRED",
                "lines[0].locationId:REQUIRED");
    }

    @Test // FM-BK-12, FM-BK-16: found in a freezer: the day of freezing, and the days a product keeps there
    void foundInAFreezer_isFrozenFromThatDay() throws Exception {
        JsonNode bread = stock.product("freezable", true, "dueDaysAfterFreezing", 90);
        Map<String, Object> line = body("productId", id(bread), "amount", 7, "unit", "g", "locationId",
                id(divisions.location("FREEZER")));

        JsonNode shown = preview(line).at("/lines/0");
        assertThat(shown.get("notFreezable").asBoolean()).isFalse();
        assertThat(shown.at("/after/frozenOn").asString()).isEqualTo(calendar.today().toString());

        JsonNode answer = correct(line);
        JsonNode created = answer.at("/entries/0");
        assertThat(created.get("frozenOn").asString()).isEqualTo(calendar.today().toString());
        assertThat(created.get("dueDate").asString()).isEqualTo(calendar.today().plusDays(90).toString());
        assertThat(created.get("dueDate")).isEqualTo(shown.at("/after/dueDate"));
        stock.expect(stock.reverse(id(answer.get("transaction"))), 200);
        assertThat(stock.entry(id(created)).has("closedAt")).isTrue();
    }

    @Test // FM-BK-12, FM-BK-16, D57 (e): what is not meant for a freezer needs the confirmation, also when found
    void foundInAFreezer_needsTheConfirmation() throws Exception {
        JsonNode salad = stock.product("freezable", false);
        Map<String, Object> line = body("productId", id(salad), "amount", 7, "unit", "g", "locationId",
                id(divisions.location("FREEZER")));

        assertThat(preview(line).at("/lines/0/notFreezable").asBoolean()).isTrue();
        stock.assertViolations(send(newKey(), line), "lines[0].confirmNotFreezable:NOT_FREEZABLE");
        line.put("confirmNotFreezable", false);
        stock.assertViolations(send(newKey(), line), "lines[0].confirmNotFreezable:NOT_FREEZABLE");
        line.put("confirmNotFreezable", true);
        JsonNode answer = correct(line);
        assertThat(answer.at("/entries/0/frozenOn").asString()).isEqualTo(calendar.today().toString());
        stock.expect(stock.reverse(id(answer.get("transaction"))), 200);
        assertNumber(stock.entry(id(answer.at("/entries/0"))).at("/stockAmount/amount"), "0");
    }

    @Test // FM-BK-16, D50: the preview shows each entry before and after and the difference, and books nothing
    void preview_showsBeforeAfterAndDifference() throws Exception {
        JsonNode shown = preview(line("amount", new BigDecimal("0.4"), "unit", "kg", "dueDate", "2026-09-20"),
                found("amount", 20, "unit", "g", "price", 1), found());

        JsonNode corrected = shown.at("/lines/0");
        assertThat(corrected.get("stockEntryId").asLong()).isEqualTo(id(entry));
        assertThat(corrected.at("/product/id").asLong()).isEqualTo(id(product));
        assertNumber(corrected.at("/before/stockAmount/amount"), "500");
        assertNumber(corrected.at("/before/value"), "2");
        assertThat(corrected.at("/before/dueDate").asString()).isEqualTo("2026-09-01");
        assertNumber(corrected.at("/after/stockAmount/amount"), "400");
        assertNumber(corrected.at("/after/value"), "1.6");
        assertThat(corrected.at("/after/dueDate").asString()).isEqualTo("2026-09-20");
        assertNumber(corrected.get("difference"), "-100");
        assertNumber(corrected.get("enteredDifference"), "-0.1");
        assertNumber(corrected.get("value"), "-0.4");
        assertThat(corrected.get("warnings")).isEmpty();
        JsonNode created = shown.at("/lines/1");
        assertThat(created.has("stockEntryId")).isFalse();
        assertThat(created.has("before")).isFalse();
        assertNumber(created.get("difference"), "20");
        assertNumber(created.get("value"), "1");
        assertThat(created.at("/after/purchasedOn").asString()).as("a proposal")
                .isEqualTo(calendar.today().toString());
        assertThat(created.get("notFreezable").asBoolean()).isFalse();
        JsonNode empty = shown.at("/lines/2");
        assertThat(empty.has("difference")).isFalse();
        assertThat(empty.has("value")).isFalse();
        assertThat(empty.get("after").has("stockAmount")).isFalse();
        assertThat(entriesOfProduct()).isEqualTo(1);
        assertThat(stock.entry(id(entry)).get("version").asLong()).isZero();
    }

    private static List<String> statuses(JsonNode content) {
        return content.get("statuses").valueStream().map(JsonNode::asString).toList();
    }

    @Test // FM-BK-16, FM-S-3, FM-CH-2, W20.1: what the correction does to the statuses, as the overview shows them
    void preview_showsTheStatusesBeforeAndAfter() throws Exception {
        String yesterday = calendar.today().minusDays(1).toString();
        String today = calendar.today().toString();
        String later = calendar.today().plusDays(90).toString();
        correct(line("dueDate", later, "chillFrom", later));

        JsonNode corrected = preview(line("dueDate", yesterday, "chillFrom", today)).at("/lines/0");
        assertThat(statuses(corrected.get("before"))).isEmpty();
        assertThat(statuses(corrected.get("after"))).containsExactly("EXPIRED", "TO_CHILL");
        correct(line("dueDate", yesterday, "chillFrom", today));
        JsonNode shown = stock.expect(stock.getAs("/api/v1/stock?productId=" + id(product), stock.user()), 200);
        assertThat(statuses(shown.at("/content/0/entries/0"))).containsExactly("EXPIRED", "TO_CHILL");

        JsonNode usedUp = preview(line("amount", 0, "unit", "g")).at("/lines/0");
        assertThat(statuses(usedUp.get("before"))).containsExactly("EXPIRED", "TO_CHILL");
        assertThat(statuses(usedUp.get("after"))).isEmpty();
        assertThat(statuses(preview(found("amount", 1, "unit", "g", "opened", true, "dueDate", today))
                .at("/lines/0/after"))).containsExactly("EXPIRING", "OPENED");
    }

    @Test // FM-BK-16, FM-BK-7, D66: found stock is left empty on purpose like a purchase; an entry has its own way
    void found_canLeaveProposalsEmpty() throws Exception {
        JsonNode milk = stock.product("defaultDueDays", 30, "tareWeight", 9);
        Map<String, Object> line = body("productId", id(milk), "amount", 7, "leaveEmpty", List.of("DUE_DATE",
                "PURCHASED_ON", "TARE_WEIGHT"));

        JsonNode shown = preview(line).at("/lines/0/after");
        JsonNode created = correct(line).at("/entries/0");
        for (String property : List.of("dueDate", "purchasedOn", "tareWeight")) {
            assertThat(shown.has(property)).as(property).isFalse();
            assertThat(created.has(property)).as(property).isFalse();
        }
        stock.assertViolations(refused(line("amount", 3, "unit", "g", "leaveEmpty", List.of("DUE_DATE"))),
                "lines[0].leaveEmpty:NOT_APPLICABLE");
        stock.assertViolations(refused(found("amount", 3, "unit", "g", "dueDate", "2026-09-09", "leaveEmpty",
                List.of("DUE_DATE"))), "lines[0].leaveEmpty[0]:NOT_APPLICABLE");
    }

    @Test // FM-BK-16, FM-BK-10, D62, D66: opening has a day of its own, also for found stock without a purchase date
    void foundOpenedWithoutPurchaseDate_countsFromTheBooking() throws Exception {
        JsonNode milk = stock.product("defaultDueDays", 1, "dueDaysAfterOpen", 3, "chillMode", "DAYS_BEFORE_DUE",
                "chillDays", 1);
        Map<String, Object> line = body("productId", id(milk), "amount", 7, "opened", true, "leaveEmpty",
                List.of("PURCHASED_ON"));

        for (JsonNode content : List.of(preview(line).at("/lines/0/after"), correct(line).at("/entries/0"))) {
            assertThat(content.has("purchasedOn")).isFalse();
            assertThat(content.get("dueDate").asString()).isEqualTo(calendar.today().plusDays(3).toString());
            assertThat(content.get("chillFrom").asString()).isEqualTo(calendar.today().plusDays(2).toString());
        }
    }

    @Test // FM-BK-16, D59, D62: the preview shows the stock unit instead; the booking names the unit it lacks
    void foundInAPackageThatDoesNotConvert_needsItsUnit() throws Exception {
        JsonNode packed = stock.product("purchaseUnitId", id(stock.packageUnit()));
        Map<String, Object> line = body("productId", id(packed), "amount", 2);

        JsonNode shown = preview(line).at("/lines/0");
        assertThat(shown.at("/enteredUnit/abbreviation").asString()).isEqualTo("g");
        assertNumber(shown.get("difference"), "2");
        stock.assertViolations(send(newKey(), line), "lines[0].unit:CONVERSION_NOT_FOUND");
    }

    @Test // FM-BK-16, D66: an empty list says nothing, so a client may send it with every line
    void entryWithNothingLeftEmpty_isCorrected() throws Exception {
        Map<String, Object> line = line("amount", 3, "unit", "g", "leaveEmpty", List.of());

        assertNumber(preview(line).at("/lines/0/after/stockAmount/amount"), "3");
        assertNumber(correct(line).at("/entries/0/stockAmount/amount"), "3");
    }

    @Test // FM-BK-16: a difference too small for the unit the amount was entered in is shown in the stock unit only
    void preview_leavesOutADifferenceTooSmallForItsUnit() throws Exception {
        correct(line("amount", new BigDecimal("500.01"), "unit", "g"));

        JsonNode shown = preview(line("amount", new BigDecimal("0.5"), "unit", "kg")).at("/lines/0");

        assertNumber(shown.get("difference"), "-0.01");
        assertThat(shown.has("enteredDifference")).isFalse();
    }

    @Test // FM-BK-3, FM-BK-16: amount, dates and a found entry are undone together
    void reversal_undoesEveryKindOfLine() throws Exception {
        JsonNode before = stock.entry(id(entry));
        JsonNode answer = correct(line("amount", 1, "unit", "g", "clearDueDate", true, "chillFrom", "2026-01-01"),
                found("amount", 9, "unit", "g"));

        stock.expect(stock.reverse(id(answer.get("transaction"))), 200);

        JsonNode after = stock.entry(id(entry));
        List<String> different = new ArrayList<>();
        before.properties().forEach(field -> {
            if (!field.getValue().equals(after.get(field.getKey()))) {
                different.add(field.getKey());
            }
        });
        assertThat(different).containsExactly("version");
        JsonNode created = stock.entry(id(answer.at("/entries/1")));
        assertThat(created.has("closedAt")).isTrue();
        assertNumber(created.at("/stockAmount/amount"), "0");
    }

    @Test // FM-BK-3, FM-BK-16: a later correction blocks the reversal of an earlier booking until it is reversed
    void reversal_isBlockedByALaterCorrection() throws Exception {
        long first = id(correct(line("amount", 400, "unit", "g")).get("transaction"));
        long second = id(correct(line("dueDate", "2026-11-11")).get("transaction"));

        JsonNode problem = stock.assertProblem(stock.reverse(first), 422, "REVERSAL_BLOCKED");
        assertThat(problem.at("/blockedBy/0/id").asLong()).isEqualTo(second);
        stock.expect(stock.reverse(second), 200);
        stock.expect(stock.reverse(first), 200);

        assertNumber(stock.entry(id(entry)).at("/stockAmount/amount"), "500");
        assertThat(stock.entry(id(entry)).get("dueDate").asString()).isEqualTo("2026-09-01");
    }
}
