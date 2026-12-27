package de.tiktak.grocman.stock.api;

import static de.tiktak.grocman.stock.api.StockClient.ENTRIES;
import static de.tiktak.grocman.stock.api.StockClient.PRODUCTS;
import static de.tiktak.grocman.stock.api.StockClient.PURCHASES;
import static de.tiktak.grocman.stock.api.StockClient.body;
import static de.tiktak.grocman.stock.api.StockClient.id;
import static de.tiktak.grocman.stock.api.StockClient.newKey;
import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.key.domain.BookingKeyService;
import de.tiktak.grocman.key.domain.ShippedKey;
import de.tiktak.grocman.masterdata.domain.UnitService;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.TestUsers;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Names instead of ids in purchases and found stock (API-SCRIPT-2). */
@IntegrationTest
class ScriptNamesIT {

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

    private StockClient stock;
    /** Part of every name of a test, without a digit first, so that no other record has it. */
    private String mark;
    private JsonNode unit;
    private JsonNode product;
    private JsonNode location;
    private JsonNode store;

    @BeforeEach
    void setUp() throws Exception {
        stock = new StockClient(mvc, json, units, users);
        mark = "x" + UUID.randomUUID().toString().substring(0, 8);
        unit = unit("Gl\u00e4schen " + mark, "gl" + mark);
        location = master("/api/v1/locations", "K\u00fchlschrank " + mark, "type", "NORMAL");
        store = master("/api/v1/stores", "Caf\u00e9 " + mark, "color", "#336699");
        product = stock.product("name", "Jo\u011furt " + mark, "stockUnitId", id(unit), "defaultLocationId", null);
    }

    private JsonNode master(String path, String name, Object... values) throws Exception {
        Map<String, Object> record = body(values);
        record.putAll(body("name", name, "active", true));
        return stock.expect(stock.post(path, record, null, StockClient.MASTER), 201);
    }

    private JsonNode unit(String name, String abbreviation) throws Exception {
        return master("/api/v1/units", name, "namePlural", name, "abbreviation", abbreviation, "kind", "PACKAGE",
                "decimals", 0);
    }

    private static String name(JsonNode record) {
        return record.get("name").asString();
    }

    private Map<String, Object> named() {
        return body("productName", name(product), "amount", 2, "unitName", name(unit), "locationName",
                name(location), "storeName", name(store));
    }

    private ResultActions purchase(Object line) throws Exception {
        return stock.post(PURCHASES, body("lines", List.of(line)), newKey(), stock.user());
    }

    private Map<String, Object> correctionOf(Object... lines) {
        return body("keyId", keys.findShipped(ShippedKey.INVENTORY_REASON_FOUND).orElseThrow().id(), "lines",
                List.of(lines));
    }

    private ResultActions correction(Object... lines) throws Exception {
        return stock.post(CorrectionController.PATH, correctionOf(lines), newKey(), stock.user());
    }

    private void assertBookedAsNamed(JsonNode answer) {
        JsonNode entry = answer.at("/entries/0");
        assertThat(entry.at("/product/id").asLong()).isEqualTo(id(product));
        assertThat(entry.at("/location/id").asLong()).isEqualTo(id(location));
        assertThat(entry.at("/store/id").asLong()).isEqualTo(id(store));
        assertThat(entry.at("/stockAmount/unit/id").asLong()).isEqualTo(id(unit));
    }

    private ResultActions refusedAlike(Object... lines) throws Exception {
        return new DivisionClient(mvc, json, units, users).refused(CorrectionController.PATH, correctionOf(lines));
    }

    private Map<String, Object> unknown() {
        return body("productName", "nothing " + UUID.randomUUID(), "amount", 1);
    }

    @Test // API-SCRIPT-2, FM-BK-16: a closed entry, then the shape of the lines, then the names, then the rest
    void corrections_reportNamesAfterClosedEntriesAndTheShape() throws Exception {
        long open = id(stock.expect(purchase(named()), 200).at("/entries/0"));
        long closed = id(stock.expect(purchase(named()), 200).at("/entries/0"));
        stock.expect(correction(body("stockEntryId", closed, "version", 0, "amount", 0, "unit", "gl" + mark)), 200);
        Map<String, Object> ofClosed = body("stockEntryId", closed, "version", 1, "amount", 1, "unit", "gl" + mark);
        Map<String, Object> shapeless = body("stockEntryId", open, "amount", 1, "unit", "gl" + mark);
        Map<String, Object> outdated = body("stockEntryId", open, "version", 77, "amount", 1, "unit", "gl" + mark);

        stock.assertProblem(refusedAlike(ofClosed, unknown()), 422, "STOCK_ENTRY_CLOSED");
        stock.assertProblem(refusedAlike(unknown(), shapeless, ofClosed), 422, "STOCK_ENTRY_CLOSED");
        stock.assertViolations(refusedAlike(shapeless, unknown(), named()), "lines[0].version:REQUIRED");
        assertThat(refused(refusedAlike(outdated, unknown(), named())))
                .containsOnlyKeys("lines[1].productName:NAME_UNKNOWN");
        assertThat(entries()).as("only the open one, nothing found was booked").isEqualTo(1);
    }

    @Test // API-SCRIPT-2, API-C-5: beside the other field errors, and before the key of the booking is asked for
    void idAndNameRules_areReportedWithTheOtherFieldErrors() throws Exception {
        Map<String, Object> negative = body("productId", id(product), "amount", -1);
        Map<String, Object> both = named();
        both.putAll(body("productId", id(product), "unit", "g", "locationId", id(location), "storeId", id(store)));
        String[] twice = {"lines[1].productName:NOT_APPLICABLE", "lines[1].unitName:NOT_APPLICABLE",
            "lines[1].locationName:NOT_APPLICABLE", "lines[1].storeName:NOT_APPLICABLE"};

        stock.assertViolations(stock.post(PURCHASES, body("lines", List.of(body("amount", 1), negative)), null,
                stock.user()), "lines[0].productId:NOT_NULL", "lines[1].amount:POSITIVE");
        stock.assertViolations(stock.post(PURCHASES, body("lines", List.of(negative, both)), null, stock.user()),
                with("lines[0].amount:POSITIVE", twice));
        stock.assertViolations(stock.post(CorrectionController.PATH, correctionOf(negative, both), null,
                stock.user()), with("lines[0].amount:POSITIVE_OR_ZERO", twice));
        stock.assertViolations(refusedAlike(negative, body("productName", " ", "amount", 1)),
                "lines[0].amount:POSITIVE_OR_ZERO", "lines[1].productName:REQUIRED");
    }

    private static String[] with(String first, String... others) {
        return Stream.concat(Stream.of(first), Stream.of(others)).toArray(String[]::new);
    }

    @Test // API-SCRIPT-2: a typo is no booking, but its answer names what was probably meant
    void mistypedName_isRefusedWithTheRecordMeant() throws Exception {
        JsonNode oats = stock.product("name", "Haferflocken " + mark);
        assertThat(refused(purchase(body("productName", "Haferfloken " + mark, "amount", 1)))
                .get("lines[0].productName:NAME_UNKNOWN")).startsWith(name(oats));
        assertThat(refused(purchase(body("productName", "p", "amount", 1)))
                .get("lines[0].productName:NAME_UNKNOWN")).isEmpty();
    }

    private int entries() throws Exception {
        return stock.expect(stock.getAs(ENTRIES + "?productId=" + id(product), stock.user()), 200)
                .get("totalElements").asInt();
    }

    /** Asserts a 422 and returns the names of the candidates by {@code field:CODE}. */
    private Map<String, List<String>> refused(ResultActions result) throws Exception {
        JsonNode problem = stock.assertProblem(result, 422, "NAME_NOT_RESOLVED");
        Map<String, List<String>> candidates = new HashMap<>();
        for (int index = 0; index < problem.get("errors").size(); index++) {
            JsonNode error = problem.get("errors").get(index);
            JsonNode named = problem.get("candidates").get(index);
            assertThat(error.get("message").asString()).isNotBlank();
            assertThat(named.get("field")).isEqualTo(error.get("field"));
            List<String> names = new ArrayList<>();
            named.get("records").forEach(record -> {
                assertThat(record.get("id").asLong()).isPositive();
                names.add(name(record));
            });
            candidates.put(error.get("field").asString() + ":" + error.get("code").asString(), names);
        }
        return candidates;
    }

    @Test // API-SCRIPT-2: a purchase and found stock, booked and previewed, names compared like their uniqueness
    void names_areResolvedByTheirComparisonKey() throws Exception {
        Map<String, Object> plain = body("productName", " JOGURT  " + mark.toUpperCase(Locale.ROOT), "amount", 2,
                "unitName", "glaschen " + mark, "locationName", "KUHLSCHRANK " + mark, "storeName", "cafe " + mark);

        for (Map<String, Object> line : List.of(named(), plain)) {
            assertBookedAsNamed(stock.expect(purchase(line), 200));
            assertBookedAsNamed(stock.expect(correction(line), 200));
        }
        JsonNode preview = stock.preview(body("lines", List.of(plain))).at("/preview/lines/0");
        assertThat(preview.at("/product/id").asLong()).isEqualTo(id(product));
        assertThat(preview.at("/unit/id").asLong()).isEqualTo(id(unit));
        assertThat(stock.expect(stock.post(CorrectionController.PATH + "?preview=true", correctionOf(plain), null,
                stock.user()), 200).at("/preview/lines/0/after/location/id").asLong()).isEqualTo(id(location));
    }

    @Test // API-SCRIPT-2, API-C-9: names and ids by turns; a unit by its abbreviation
    void namesAndIds_standBesideEachOther() throws Exception {
        assertBookedAsNamed(stock.expect(purchase(body("productId", id(product), "amount", 1, "unitName",
                "GL" + mark, "locationId", id(location), "storeName", name(store))), 200));
        assertBookedAsNamed(stock.expect(correction(body("productName", name(product), "amount", 1, "unit",
                "gl" + mark, "locationName", name(location), "storeId", id(store))), 200));
    }

    @Test // API-SCRIPT-2: never a booking on suspicion; every name in question at once, with what it may have meant
    void unknownNames_areRefusedWithCandidates() throws Exception {
        JsonNode longer = stock.product("name", "Jo\u011furt " + mark + " mild");
        Map<String, Object> line = body("productName", "Jo\u011furt " + mark + " mi", "amount", 1, "unitName",
                "gl\u00e4schen", "locationName", "nowhere " + UUID.randomUUID(), "storeName", name(store));

        for (ResultActions result : List.of(purchase(line), correction(line),
                stock.post(PURCHASES + "?preview=true", body("lines", List.of(line)), null, stock.user()))) {
            Map<String, List<String>> refused = refused(result);
            assertThat(refused).containsOnlyKeys("lines[0].productName:NAME_UNKNOWN",
                    "lines[0].unitName:NAME_UNKNOWN", "lines[0].locationName:NAME_UNKNOWN");
            assertThat(refused.get("lines[0].productName:NAME_UNKNOWN")).containsExactly(name(product), name(longer));
            assertThat(refused.get("lines[0].unitName:NAME_UNKNOWN")).isNotEmpty().hasSizeLessThanOrEqualTo(10);
        }
        assertThat(entries()).isZero();
    }

    @Test // API-SCRIPT-2: the name of one unit is the abbreviation of another
    void ambiguousName_isRefusedWithEveryRecordItNames() throws Exception {
        JsonNode other = unit("Another " + mark, "Dose " + mark);
        JsonNode same = unit("Dose " + mark, "d" + mark);
        Map<String, Object> line = named();
        line.put("unitName", "dose " + mark);

        assertThat(refused(purchase(line))).isEqualTo(Map.of("lines[0].unitName:NAME_AMBIGUOUS",
                List.of(name(other), name(same))));
        assertThat(refused(correction(named(), line))).containsOnlyKeys("lines[1].unitName:NAME_AMBIGUOUS");
        assertThat(entries()).isZero();
    }

    @Test // API-SCRIPT-2: name and abbreviation of the same unit are one match
    void unitWithItsNameAsAbbreviation_isOneMatch() throws Exception {
        JsonNode can = unit("Can " + mark, "can " + mark);
        JsonNode canned = stock.product("stockUnitId", id(can));

        assertThat(stock.expect(purchase(body("productId", id(canned), "amount", 1, "unitName", "can " + mark)), 200)
                .at("/entries/0/stockAmount/unit/id").asLong()).isEqualTo(id(can));
    }

    @Test // API-SCRIPT-2: an inactive record is not taken, and is no candidate
    void inactiveRecords_areNotTaken() throws Exception {
        stock.patchMaster(PRODUCTS, body("products", List.of(body("id", id(product), "version",
                product.get("version"), "active", false))));
        stock.putMaster("/api/v1/stores/" + id(store), body("version", store.get("version"), "name", name(store),
                "color", "#336699", "active", false));

        assertThat(refused(purchase(named()))).isEqualTo(Map.of(
                "lines[0].productName:REFERENCE_INACTIVE", List.of(),
                "lines[0].storeName:REFERENCE_INACTIVE", List.of()));
    }

    @Test // API-SCRIPT-2: a line says each thing once
    void nameBesideItsId_isRefused() throws Exception {
        Map<String, Object> both = named();
        both.putAll(body("productId", id(product), "unit", "g", "locationId", id(location), "storeId", id(store)));
        String[] expected = {"lines[0].productName:NOT_APPLICABLE", "lines[0].unitName:NOT_APPLICABLE",
            "lines[0].locationName:NOT_APPLICABLE", "lines[0].storeName:NOT_APPLICABLE"};

        stock.assertViolations(purchase(both), expected);
        stock.assertViolations(correction(both), expected);
    }

    @Test // API-SCRIPT-2: neither id nor name, a blank name, one that cannot be stored
    void missingAndBlankNames_areFieldErrors() throws Exception {
        stock.assertViolations(purchase(body("amount", 1, "storeName", " \u2003")), "lines[0].productId:NOT_NULL",
                "lines[0].storeName:REQUIRED");
        stock.assertViolations(correction(body("productName", " ", "amount", 1)), "lines[0].productName:REQUIRED");
        stock.assertViolations(purchase(body("productName", "a\u0000", "storeName", "n".repeat(101))),
                "lines[0].productName:STORABLE_TEXT", "lines[0].storeName:SIZE");
    }

    @Test // API-SCRIPT-2, FM-BK-16: an entry is named by its id and has its records already
    void namesBesideAStockEntry_areNotApplicable() throws Exception {
        long entry = id(stock.expect(purchase(named()), 200).at("/entries/0"));
        Map<String, Object> line = named();
        line.putAll(body("stockEntryId", entry, "version", 0, "unit", "gl" + mark));

        stock.assertViolations(correction(line), "lines[0].productName:NOT_APPLICABLE",
                "lines[0].unitName:NOT_APPLICABLE", "lines[0].locationName:NOT_APPLICABLE",
                "lines[0].storeName:NOT_APPLICABLE");
    }

    @Test // API-SCRIPT-2, FM-BK-6: a repetition gets the first answer, whatever the name means by then
    void repeatedRequest_isNotResolvedAgain() throws Exception {
        String key = newKey();
        Map<String, Object> request = body("lines", List.of(named()));
        JsonNode first = stock.expect(stock.post(PURCHASES, request, key, stock.user()), 200);
        stock.patchMaster(PRODUCTS, body("products", List.of(body("id", id(product), "version",
                product.get("version"), "name", "Renamed " + mark))));

        assertThat(stock.expect(stock.post(PURCHASES, request, key, stock.user()), 200)).isEqualTo(first);
        assertThat(entries()).isEqualTo(1);
    }
}
