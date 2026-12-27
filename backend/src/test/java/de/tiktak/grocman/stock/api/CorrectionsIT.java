package de.tiktak.grocman.stock.api;

import static de.tiktak.grocman.stock.api.StockClient.ENTRIES;
import static de.tiktak.grocman.stock.api.StockClient.body;
import static de.tiktak.grocman.stock.api.StockClient.decimal;
import static de.tiktak.grocman.stock.api.StockClient.id;
import static de.tiktak.grocman.stock.api.StockClient.newKey;
import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.key.domain.BookingKeyService;
import de.tiktak.grocman.key.domain.BookingType;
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

    private StockClient stock;
    private JsonNode product;
    private JsonNode entry;
    private long reason;

    @BeforeEach
    void setUp() throws Exception {
        stock = new StockClient(mvc, json, units, users);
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

    @Test // FM-BK-16, FM-U-5: an amount that does not convert is a violation of its line
    void amount_mustConvert() throws Exception {
        JsonNode pack = stock.packageUnit();
        stock.assertViolations(send(newKey(), line("amount", 2, "unit", pack.get("abbreviation"))),
                "lines[0].unit:CONVERSION_NOT_FOUND");
        stock.assertViolations(send(newKey(), line("amount", new BigDecimal("99999999999"), "unit", "kg")),
                "lines[0].amount:CONVERSION_OUT_OF_RANGE");
        stock.assertViolations(send(newKey(), line("amount", 2, "unit", "nothing")), "lines[0].unit:UNIT_UNKNOWN");
    }

    @Test // FM-BK-16, FM-S-2: nothing is left: closed; only a reversal opens it again (FM-BK-3)
    void amountZero_closesTheEntry() throws Exception {
        assertThat(preview(line("amount", 0, "unit", "g")).at("/lines/0/warnings/0").asString())
                .isEqualTo("CLOSES_ENTRY");

        JsonNode answer = correct(line("amount", 0, "unit", "g"));

        assertThat(answer.at("/entries/0").has("closedAt")).isTrue();
        assertNumber(answer.at("/transaction/rows/0/amount"), "-500");
        stock.assertProblem(send(newKey(), line("amount", 10, "unit", "g")), 422, "STOCK_ENTRY_CLOSED");
        stock.assertProblem(send(newKey(), line("amount", 0, "unit", "g")), 422, "STOCK_ENTRY_CLOSED");
        stock.assertProblem(sendPreview(line("dueDate", "2026-10-01")), 422, "STOCK_ENTRY_CLOSED");

        stock.expect(stock.reverse(id(answer.get("transaction"))), 200);
        JsonNode open = stock.entry(id(entry));
        assertThat(open.has("closedAt")).isFalse();
        assertNumber(open.at("/stockAmount/amount"), "500");
    }

    @Test // FM-BK-16: another due date is a correction with the difference 0; the day to chill from does not follow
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
        stock.assertViolations(send(newKey(), line("amount", 500, "unit", "g", "dueDate", "2026-09-01")),
                "lines[0].amount" + nothing);
        stock.assertViolations(send(newKey(), line("dueDate", "2026-09-01")), "lines[0].dueDate" + nothing);
        stock.assertViolations(send(newKey(), line("chillFrom", "2026-08-25")), "lines[0].chillFrom" + nothing);
        stock.assertViolations(send(newKey(), line()), "lines[0].stockEntryId" + nothing);
        stock.assertViolations(send(newKey(), line("clearDueDate", false)), "lines[0].stockEntryId" + nothing);
        correct(line("clearDueDate", true, "clearChillFrom", true));
        stock.assertViolations(send(newKey(), line("clearDueDate", true)), "lines[0].dueDate" + nothing);
        stock.assertViolations(send(newKey(), line("clearChillFrom", true)), "lines[0].chillFrom" + nothing);
        assertNumber(preview(line("amount", 500, "unit", "g")).at("/lines/0/difference"), "0");
    }

    @Test // FM-BK-16, FM-BK-6: outdated, or repeated with a new key: never applied twice
    void outdatedCorrection_isRefused() throws Exception {
        Map<String, Object> outdated = line("amount", 480, "unit", "g");
        correct(outdated);

        JsonNode problem = stock.assertProblem(send(newKey(), outdated), 409, "CONCURRENT_MODIFICATION");

        assertThat(problem.at("/errors/0/field").asString()).isEqualTo("lines[0].version");
        assertThat(problem.at("/errors/0/message").asString()).isNotBlank();
        stock.assertProblem(sendPreview(outdated), 409, "CONCURRENT_MODIFICATION");
        assertNumber(stock.entry(id(entry)).at("/stockAmount/amount"), "480");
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
        stock.assertViolations(send(newKey(), body("amount", 1, "unit", "g"),
                        body("stockEntryId", id(entry), "amount", 1),
                        line("unit", "g"),
                        line("productId", id(product), "locationId", 1, "stateId", 1, "price", 1, "storeId", 1,
                                "purchasedOn", "2026-01-01", "opened", false, "containerTypeId", 1, "tareWeight", 1,
                                "note", "x", "productBarcodeId", 1),
                        line("dueDate", "2026-09-09", "clearDueDate", true, "chillFrom", "2026-09-09",
                                "clearChillFrom", true),
                        found("version", 0, "clearDueDate", false, "clearChillFrom", true, "amount", 0)),
                "lines[0].stockEntryId:REQUIRED", "lines[1].version:REQUIRED", "lines[1].unit:REQUIRED",
                "lines[2].amount:REQUIRED", "lines[3].productId:NOT_APPLICABLE",
                "lines[3].locationId:NOT_APPLICABLE", "lines[3].stateId:NOT_APPLICABLE",
                "lines[3].price:NOT_APPLICABLE", "lines[3].storeId:NOT_APPLICABLE",
                "lines[3].purchasedOn:NOT_APPLICABLE", "lines[3].opened:NOT_APPLICABLE",
                "lines[3].containerTypeId:NOT_APPLICABLE", "lines[3].tareWeight:NOT_APPLICABLE",
                "lines[3].note:NOT_APPLICABLE", "lines[3].productBarcodeId:NOT_APPLICABLE",
                "lines[4].clearDueDate:NOT_APPLICABLE", "lines[4].clearChillFrom:NOT_APPLICABLE",
                "lines[5].version:NOT_APPLICABLE", "lines[5].clearDueDate:NOT_APPLICABLE",
                "lines[5].clearChillFrom:NOT_APPLICABLE", "lines[5].amount:POSITIVE");
        stock.assertViolations(send(newKey(), line("amount", -1, "unit", "g")), "lines[0].amount:POSITIVE_OR_ZERO");
        stock.assertViolations(send(newKey()), "lines:NOT_EMPTY");
    }

    @Test // FM-BK-16: every line is judged, and nothing is booked when one is wrong
    void violationsOfAllLines_areReportedTogether() throws Exception {
        long unknown = Long.MAX_VALUE;
        stock.assertViolations(send(newKey(), line("amount", 1, "unit", "g"), line("amount", 2, "unit", "g"),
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

        stock.assertViolations(send(newKey(), body("stockEntryId", id(bought), "version", 0, "dueDate",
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
        assertThat(stock.master("/api/v1/products/" + id(product) + "/prices")
                .get("entries")).as("no price entry").isEmpty();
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

        stock.assertViolations(send(newKey(), line("amount", 3, "unit", "g"),
                        body("productId", id(untracked), "amount", 1, "unit", "g"),
                        found("amount", 1, "unit", "g", "locationId", id(location), "stateId", id(state)),
                        found("unit", "g")),
                "lines[1].productId:PRODUCT_NOT_STOCK_TRACKED", "lines[2].locationId:REFERENCE_INACTIVE",
                "lines[2].stateId:REFERENCE_INACTIVE", "lines[3].amount:REQUIRED");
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
        JsonNode empty = shown.at("/lines/2");
        assertThat(empty.has("difference")).isFalse();
        assertThat(empty.has("value")).isFalse();
        assertThat(empty.get("after").has("stockAmount")).isFalse();
        assertThat(entriesOfProduct()).isEqualTo(1);
        assertThat(stock.entry(id(entry)).get("version").asLong()).isZero();
    }

    @Test // FM-BK-16, FM-CH-1: the preview says when the day to chill from no longer fits the due date
    void preview_warnsWhenTheChillDateStays() throws Exception {
        JsonNode milk = stock.product("chillMode", "DAYS_BEFORE_DUE", "chillDays", 5);
        JsonNode bought = stock.purchase("productId", id(milk), "amount", 1, "unit", "g", "dueDate", "2026-06-30")
                .get("entries").get(0);
        Map<String, Object> line = body("stockEntryId", id(bought), "version", 0, "dueDate", "2026-07-10");

        assertThat(preview(line).at("/lines/0/warnings")).hasSize(1);
        assertThat(preview(line).at("/lines/0/warnings/0").asString()).isEqualTo("CHILL_DATE_KEPT");
        line.put("chillFrom", "2026-07-05");
        assertThat(preview(line).at("/lines/0/warnings")).isEmpty();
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
