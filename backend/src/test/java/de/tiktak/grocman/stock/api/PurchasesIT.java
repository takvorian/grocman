package de.tiktak.grocman.stock.api;

import static de.tiktak.grocman.stock.api.StockClient.ENTRIES;
import static de.tiktak.grocman.stock.api.StockClient.PURCHASES;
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
import de.tiktak.grocman.masterdata.domain.ShippedUnit;
import de.tiktak.grocman.masterdata.domain.UnitService;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.TestUsers;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Purchases, their proposals and their preview (FM-BK-7, FM-CH-1, FM-CT-2, FM-U-5). */
@IntegrationTest
class PurchasesIT {

    private static final LocalDate BOUGHT = LocalDate.of(2026, 3, 10);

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

    @BeforeEach
    void setUp() {
        stock = new StockClient(mvc, json, units, users);
    }

    private ResultActions send(Map<String, Object> request) throws Exception {
        return stock.post(PURCHASES, request, newKey(), stock.user());
    }

    private static Map<String, Object> request(Object... line) {
        return body("lines", List.of(body(line)));
    }

    @Test // FM-BK-1, FM-BK-7, FM-S-1: everything given is stored, entered amount and stock amount apart (FM-U-5)
    void purchase_createsOneEntryWithEverythingGiven() throws Exception {
        JsonNode product = stock.product();
        JsonNode location = stock.location();
        JsonNode store = stock.store();
        JsonNode tin = stock.containerType(250);

        JsonNode answer = stock.purchase("productId", id(product), "amount", 1.5, "unit", "kg", "locationId",
                id(location), "dueDate", "2030-02-01", "chillFrom", "2030-01-01", "price", 4.5, "storeId", id(store),
                "purchasedOn", BOUGHT.toString(), "opened", true, "containerTypeId", id(tin), "note",
                "from the market");

        JsonNode entry = answer.get("entries").get(0);
        assertThat(decimal(entry.at("/stockAmount/amount"))).isEqualByComparingTo("1500");
        assertThat(entry.at("/stockAmount/unit/abbreviation").asString()).isEqualTo("g");
        assertThat(entry.at("/product/id").asLong()).isEqualTo(id(product));
        assertThat(entry.at("/location/name")).isEqualTo(location.get("name"));
        assertThat(entry.at("/store/name")).isEqualTo(store.get("name"));
        assertThat(entry.get("dueDate").asString()).isEqualTo("2030-02-01");
        assertThat(entry.get("chillFrom").asString()).isEqualTo("2030-01-01");
        assertThat(entry.get("purchasedOn").asString()).isEqualTo(BOUGHT.toString());
        assertThat(entry.get("opened").asBoolean()).isTrue();
        assertThat(entry.get("openedOn").asString()).isEqualTo(BOUGHT.toString()); // FM-BK-10
        assertThat(decimal(entry.get("tareWeight"))).isEqualByComparingTo("250");
        assertThat(entry.get("note").asString()).isEqualTo("from the market");
        assertThat(entry.has("state")).isFalse(); // FM-ST-2: fresh
        assertThat(entry.has("closedAt")).isFalse();
        assertThat(decimal(entry.get("value"))).isEqualByComparingTo("4.5");
        assertThat(decimal(entry.get("pricePerUnit"))).isEqualByComparingTo("0.003");

        JsonNode transaction = answer.get("transaction");
        assertThat(transaction.get("type").asString()).isEqualTo("PURCHASE");
        assertThat(transaction.get("rows")).hasSize(1);
        JsonNode row = transaction.get("rows").get(0);
        assertThat(row.get("stockEntryId").asLong()).isEqualTo(id(entry));
        assertThat(row.get("entryCreated").asBoolean()).isTrue();
        assertThat(decimal(row.get("amount"))).isEqualByComparingTo("1500");
        assertThat(decimal(row.get("enteredAmount"))).isEqualByComparingTo("1.5");
        assertThat(row.at("/enteredUnit/abbreviation").asString()).isEqualTo("kg");
        assertThat(row.has("locationFrom")).isFalse();
        assertThat(row.at("/locationTo/id").asLong()).isEqualTo(id(location));
        assertThat(row.get("openedNew").asBoolean()).isTrue();
        assertThat(stock.entry(id(entry))).isEqualTo(entry);
        assertThat(stock.transaction(id(transaction))).isEqualTo(transaction);
    }

    @Test // FM-BK-7: always a new entry, also for the same product twice
    void lines_areNeverMerged() throws Exception {
        JsonNode product = stock.product();
        Map<String, Object> line = body("productId", id(product), "amount", 100, "unit", "g");

        JsonNode answer = stock.purchaseLines(List.of(line, line));

        assertThat(answer.get("entries")).hasSize(2);
        assertThat(id(answer.get("entries").get(0))).isNotEqualTo(id(answer.get("entries").get(1)));
        assertThat(answer.at("/transaction/rows")).hasSize(2);
        assertThat(stock.expect(stock.getAs(ENTRIES + "?productId=" + id(product), stock.user()), 200)
                .get("totalElements").asInt()).isEqualTo(2);
    }

    @Test // FM-BK-7, FM-CH-1, FM-CT-2: location, due date, chill day, container type and unit come from the product
    void whatALineLeavesOut_getsTheProposalOfTheProduct() throws Exception {
        JsonNode location = stock.location();
        JsonNode tin = stock.containerType(180);
        JsonNode product = stock.product("defaultLocationId", id(location), "defaultContainerTypeId", id(tin),
                "defaultDueDays", 30, "chillMode", "DAYS_BEFORE_DUE", "chillDays", 5, "purchaseUnitId",
                stock.unit(ShippedUnit.KILOGRAM));
        Map<String, Object> request = request("productId", id(product), "amount", 2, "purchasedOn",
                BOUGHT.toString());

        JsonNode line = stock.preview(request).at("/preview/lines/0");
        JsonNode entry = stock.expect(send(request), 200).get("entries").get(0);

        for (JsonNode shown : List.of(line, entry)) {
            assertThat(shown.at("/location/id").asLong()).isEqualTo(id(location));
            assertThat(shown.get("dueDate").asString()).isEqualTo("2026-04-09");
            assertThat(shown.get("chillFrom").asString()).isEqualTo("2026-04-04");
            assertThat(shown.at("/containerType/id").asLong()).isEqualTo(id(tin));
            assertThat(decimal(shown.get("tareWeight"))).isEqualByComparingTo("180");
            assertThat(decimal(shown.at("/stockAmount/amount"))).isEqualByComparingTo("2000");
            assertThat(decimal(shown.at("/stockAmount/second/amount"))).isEqualByComparingTo("2"); // FM-U-8
            assertThat(shown.get("opened").asBoolean()).isFalse();
        }
    }

    @Test // FM-CT-2, FM-CH-1, FM-BK-5: tare of the product without container type; the day of the booking
    void withoutPurchaseDate_theDayOfTheBookingCounts() throws Exception {
        JsonNode product = stock.product("tareWeight", 42, "defaultDueDays", 1, "chillMode", "DAYS_AFTER_PURCHASE",
                "chillDays", 2);
        Map<String, Object> request = request("productId", id(product), "amount", 1, "unit", "g");
        request.put("occurredAt", "2026-05-01T22:30:00Z"); // already 2 May in Berlin (Q-NF-5)

        JsonNode answer = stock.expect(send(request), 200);

        JsonNode entry = answer.get("entries").get(0);
        assertThat(answer.at("/transaction/occurredAt").asString()).isEqualTo("2026-05-01T22:30:00Z");
        assertThat(entry.get("purchasedOn").asString()).isEqualTo("2026-05-02");
        assertThat(entry.get("dueDate").asString()).isEqualTo("2026-05-03");
        assertThat(entry.get("chillFrom").asString()).isEqualTo("2026-05-04");
        assertThat(decimal(entry.get("tareWeight"))).isEqualByComparingTo("42");
        assertThat(entry.has("containerType")).isFalse();
    }

    @Test // FM-CT-2: a tare given wins
    void givenTare_winsOverTheContainerType() throws Exception {
        JsonNode entry = stock.purchase("productId", id(stock.product()), "amount", 1, "unit", "g",
                "containerTypeId", id(stock.containerType(250)), "tareWeight", 251.5).get("entries").get(0);

        assertThat(decimal(entry.get("tareWeight"))).isEqualByComparingTo("251.5");
    }

    @Test // D35, FM-CH-1: no due date to propose, none accepted
    void productThatNeverExpires_hasNoDueDate() throws Exception {
        JsonNode product = stock.product("neverExpires", true);

        assertThat(stock.entryOf(product, 5, null).has("dueDate")).isFalse();
        stock.assertViolations(send(request("productId", id(product), "amount", 1, "unit", "g", "dueDate",
                "2030-01-01")), "lines[0].dueDate:NEVER_EXPIRES");
    }

    @Test // FM-BK-7: a form that has shown the proposals sends what the user left
    void withoutDefaults_whatIsAbsentStaysEmpty() throws Exception {
        JsonNode product = stock.product("defaultDueDays", 3, "tareWeight", 9);
        Map<String, Object> request = request("productId", id(product), "amount", 1, "unit", "g", "locationId",
                id(stock.location()));
        request.put("useDefaults", false);

        JsonNode entry = stock.expect(send(request), 200).get("entries").get(0);

        assertThat(entry.has("dueDate")).isFalse();
        assertThat(entry.has("purchasedOn")).isFalse();
        assertThat(entry.has("tareWeight")).isFalse();
        request.put("lines", List.of(body("productId", id(product), "amount", 1)));
        stock.assertViolations(send(request), "lines[0].unit:REQUIRED", "lines[0].locationId:REQUIRED");
    }

    @Test // FM-BK-7, FM-CH-1, FM-CT-2, D62, D66: left empty on purpose while everything else is proposed
    void fieldsLeftEmpty_getNoProposal() throws Exception {
        JsonNode product = stock.product("defaultDueDays", 30, "chillMode", "DAYS_BEFORE_DUE", "chillDays", 5,
                "defaultContainerTypeId", id(stock.containerType(180)), "tareWeight", 42);
        List<String> all = List.of("DUE_DATE", "CHILL_FROM", "PURCHASED_ON", "CONTAINER_TYPE", "TARE_WEIGHT");
        List<String> properties = List.of("dueDate", "chillFrom", "purchasedOn", "containerType", "tareWeight");

        for (int index = 0; index < all.size(); index++) {
            Map<String, Object> request = request("productId", id(product), "amount", 1, "leaveEmpty",
                    List.of(all.get(index)));
            JsonNode line = stock.preview(request).at("/preview/lines/0");
            JsonNode entry = stock.expect(send(request), 200).get("entries").get(0);
            for (JsonNode shown : List.of(line, entry)) {
                assertThat(shown.has(properties.get(index))).as(properties.get(index)).isFalse();
                assertThat(shown.has("location")).isTrue();
                assertThat(shown.has("chillFrom")).as("counts from the due date").isEqualTo(index > 2);
                assertThat(shown.has("dueDate")).as("counts from the purchase").isEqualTo(index == 1 || index > 2);
                assertThat(shown.has("tareWeight")).as("belongs to a container").isEqualTo(index < 3);
            }
        }
        JsonNode weighed = stock.purchase("productId", id(product), "amount", 1, "tareWeight", 7, "leaveEmpty",
                List.of("CONTAINER_TYPE", "CONTAINER_TYPE")).at("/entries/0"); // named twice is accepted
        assertThat(decimal(weighed.get("tareWeight"))).isEqualByComparingTo("7");
        stock.assertViolations(send(request("productId", id(product), "amount", 1, "dueDate", "2030-01-01",
                "chillFrom", "2030-01-01", "purchasedOn", "2026-01-01", "containerTypeId", -1, "tareWeight", 1,
                "leaveEmpty", all)), "lines[0].leaveEmpty[0]:NOT_APPLICABLE",
                "lines[0].leaveEmpty[1]:NOT_APPLICABLE", "lines[0].leaveEmpty[2]:NOT_APPLICABLE",
                "lines[0].leaveEmpty[3]:NOT_APPLICABLE", "lines[0].leaveEmpty[4]:NOT_APPLICABLE",
                "lines[0].containerTypeId:UNKNOWN_ID");
    }

    /** What the preview shows and the booking makes of a line without a purchase date, booked at noon of 11 March. */
    private List<JsonNode> withoutPurchaseDate(Object... line) throws Exception {
        Map<String, Object> bought = body(line);
        bought.putAll(body("amount", 1, "leaveEmpty", List.of("PURCHASED_ON")));
        Map<String, Object> request = body("occurredAt", "2026-03-11T11:00:00Z", "lines", List.of(bought));
        List<JsonNode> shown = List.of(stock.preview(request).at("/preview/lines/0"),
                stock.expect(send(request), 200).at("/entries/0"));
        assertThat(shown).noneMatch(entry -> entry.has("purchasedOn"));
        return shown;
    }

    @Test // FM-BK-7, FM-BK-10, D62, D66: opening has a day of its own, so its due date needs no purchase date
    void openedWithoutPurchaseDate_countsFromTheBooking() throws Exception {
        JsonNode product = stock.product("defaultDueDays", 1, "dueDaysAfterOpen", 3, "chillMode", "DAYS_BEFORE_DUE",
                "chillDays", 1);

        assertThat(withoutPurchaseDate("productId", id(product), "opened", true)).allSatisfy(entry -> {
            assertThat(entry.get("openedOn").asString()).isEqualTo("2026-03-11");
            assertThat(entry.get("dueDate").asString()).as("not the usual 12 March").isEqualTo("2026-03-14");
            assertThat(entry.get("chillFrom").asString()).isEqualTo("2026-03-13");
        });
        assertThat(withoutPurchaseDate("productId", id(product))).noneMatch(entry -> entry.has("dueDate"));
    }

    @Test // FM-BK-7, FM-BK-12, D62, D66: so has freezing
    void frozenWithoutPurchaseDate_countsFromTheBooking() throws Exception {
        JsonNode product = stock.product("freezable", true, "defaultDueDays", 1, "dueDaysAfterFreezing", 90);
        JsonNode freezer = stock.createMaster("/api/v1/locations", "name", StockClient.unique("Freezer"), "type",
                "FREEZER", "active", true);

        assertThat(withoutPurchaseDate("productId", id(product), "locationId", id(freezer))).allSatisfy(entry -> {
            assertThat(entry.get("frozenOn").asString()).isEqualTo("2026-03-11");
            assertThat(entry.get("dueDate").asString()).isEqualTo("2026-06-09");
        });
    }

    @Test // D62, FM-U-5: only a unit that does not convert is replaced, not one the amount is too large for
    void amountTooLargeForTheProposedUnit_isRefused() throws Exception {
        JsonNode product = stock.product("purchaseUnitId", stock.unit(ShippedUnit.KILOGRAM));
        Map<String, Object> request = request("productId", id(product), "amount", 99999999999L);

        stock.assertViolations(stock.post(PURCHASES + "?preview=true", request, null, stock.user()),
                "lines[0].amount:CONVERSION_OUT_OF_RANGE");
        stock.assertViolations(send(request), "lines[0].amount:CONVERSION_OUT_OF_RANGE");
    }

    @Test // D62, FM-BK-7, FM-P-4: a package known by its barcodes only is no unit to propose without one of them
    void purchaseUnit_isProposedOnlyWhereItConverts() throws Exception {
        JsonNode product = stock.product("purchaseUnitId", id(stock.packageUnit()));
        JsonNode barcode = stock.barcode(product, 250);
        JsonNode kilograms = stock.product("purchaseUnitId", stock.unit(ShippedUnit.KILOGRAM));
        Map<String, Object> preview = body("lines", List.of(body("productId", id(product), "amount", 2),
                body("productId", id(product)), body("productId", id(product), "productBarcodeId", id(barcode)),
                body("productId", id(kilograms), "amount", 2)));

        JsonNode lines = stock.preview(preview).at("/preview/lines");
        assertThat(lines).extracting(line -> line.at("/unit/id").asLong()).containsExactly(
                stock.unit(ShippedUnit.GRAM), stock.unit(ShippedUnit.GRAM), product.at("/purchaseUnit/id").asLong(),
                stock.unit(ShippedUnit.KILOGRAM));
        assertThat(decimal(lines.at("/0/stockAmount/amount"))).isEqualByComparingTo("2");

        // 2 packages must not become 2 g without anybody having seen it: the booking names the unit it lacks
        stock.assertViolations(send(request("productId", id(product), "amount", 2)),
                "lines[0].unit:CONVERSION_NOT_FOUND");
    }

    @Test // FM-U-3, FM-U-8, FM-P-4: the package of the barcode counts, for the amount and for the second unit
    void barcode_decidesWhatItsPackageHolds() throws Exception {
        JsonNode pack = stock.packageUnit();
        JsonNode product = stock.product("purchaseUnitId", id(pack));
        JsonNode small = stock.barcode(product, 250);
        stock.barcode(product, 1000);

        JsonNode entry = stock.purchase("productId", id(product), "productBarcodeId", id(small), "amount", 3)
                .get("entries").get(0);

        assertThat(decimal(entry.at("/stockAmount/amount"))).isEqualByComparingTo("750");
        assertThat(decimal(entry.at("/stockAmount/second/amount"))).isEqualByComparingTo("3");
        assertThat(entry.at("/stockAmount/second/unit/id").asLong()).isEqualTo(id(pack));
        assertThat(entry.get("productBarcodeId").asLong()).isEqualTo(id(small));
    }

    @Test // FM-U-8: without a conversion to the purchase unit the consume unit is shown, else none
    void secondAmount_fallsBackToTheConsumeUnit() throws Exception {
        JsonNode product = stock.product("purchaseUnitId", id(stock.packageUnit()), "consumeUnitId",
                stock.unit(ShippedUnit.KILOGRAM));

        assertThat(stock.entryOf(product, 500, null).at("/stockAmount/second/unit/abbreviation").asString())
                .isEqualTo("kg");
        assertThat(stock.entryOf(stock.product(), 500, null).get("stockAmount").has("second")).isFalse();
    }

    @Test // FM-BK-7, FM-U-4, FM-U-5: refused instead of booked rounded, every line that does not convert at once
    void amountsThatDoNotConvert_areNamedPerLine() throws Exception {
        JsonNode product = stock.product();
        long inKilograms = id(stock.product("stockUnitId", stock.unit(ShippedUnit.KILOGRAM)));
        Map<String, Object> request = body("lines", List.of(
                body("productId", id(product), "amount", 1, "unit", "g"),
                body("productId", inKilograms, "amount", 0.01, "unit", "g"),
                body("productId", id(product), "amount", 1, "unit", "ml"),
                body("productId", inKilograms, "amount", 99999999999L, "unit", "kg"),
                body("productId", Long.MAX_VALUE, "amount", 1, "unit", "g")));
        String[] expected = {"lines[1].amount:CONVERSION_OUT_OF_RANGE", "lines[2].unit:CONVERSION_NOT_FOUND",
            "lines[4].productId:UNKNOWN_ID"};

        stock.assertViolations(send(request), expected);
        stock.assertViolations(stock.post(PURCHASES + "?preview=true", request, null, stock.user()), expected);

        JsonNode errors = stock.expect(send(request), 400).get("errors");
        assertThat(errors).filteredOn(error -> error.get("code").asString().equals("CONVERSION_NOT_FOUND"))
                .allSatisfy(error -> assertThat(error.get("message").asString())
                        .contains(product.get("name").asString()));
        assertThat(stock.expect(stock.getAs(ENTRIES + "?productId=" + id(product), stock.user()), 200)
                .get("totalElements").asInt()).isZero();
    }

    @Test // FM-BK-7: what else is wrong with a line does not hide that its amount does not convert
    void amountThatDoesNotConvert_isNamedBesideOtherViolations() throws Exception {
        JsonNode homeless = stock.product("defaultLocationId", null);
        long inKilograms = id(stock.product("stockUnitId", stock.unit(ShippedUnit.KILOGRAM)));
        JsonNode foreignBarcode = stock.barcode(stock.product("purchaseUnitId", id(stock.packageUnit())), 100);

        stock.assertViolations(send(body("lines", List.of(
                body("productId", id(homeless), "amount", 1, "unit", "ml"),
                body("productId", inKilograms, "amount", 0.01, "unit", "g", "storeId", Long.MAX_VALUE),
                body("productId", id(homeless), "amount", 1, "unit", "ml", "productBarcodeId", id(foreignBarcode))))),
                "lines[0].locationId:REQUIRED", "lines[0].unit:CONVERSION_NOT_FOUND",
                "lines[1].storeId:UNKNOWN_ID", "lines[1].amount:CONVERSION_OUT_OF_RANGE",
                "lines[2].locationId:REQUIRED", "lines[2].productBarcodeId:BARCODE_NOT_OF_PRODUCT");
    }

    @Test // FM-CH-1: a day before the first one that can be stored is no proposal
    void chillDayBeforeTheCalendar_isLeftOut() throws Exception {
        JsonNode product = stock.product("chillMode", "DAYS_BEFORE_DUE", "chillDays", 5);

        assertThat(stock.purchase("productId", id(product), "amount", 1, "unit", "g", "dueDate", "1900-01-05")
                .at("/entries/0").has("chillFrom")).isFalse();
        assertThat(stock.purchase("productId", id(product), "amount", 1, "unit", "g", "dueDate", "1900-01-06")
                .at("/entries/0/chillFrom").asString()).isEqualTo("1900-01-01");
    }

    @Test // FM-BK-7: every violated rule of every line at once, nothing booked
    void violations_areNamedPerLine() throws Exception {
        JsonNode product = stock.product("defaultLocationId", null);
        JsonNode untracked = stock.product("stockTracked", false);
        JsonNode foreignBarcode = stock.barcode(stock.product("purchaseUnitId", id(stock.packageUnit())), 100);
        long unknown = Long.MAX_VALUE;
        LocalDate tomorrow = calendar.today().plusDays(1);

        ResultActions result = send(body("lines", List.of(
                body("productId", id(product)),
                body("productId", unknown, "amount", 1, "unit", "g"),
                body("productId", id(untracked), "amount", 1, "unit", "g"),
                body("productId", id(product), "amount", 1, "unit", "no such unit", "locationId", unknown,
                        "storeId", unknown, "containerTypeId", unknown, "productBarcodeId", id(foreignBarcode),
                        "purchasedOn", tomorrow.toString())),
                "keyId", unknown, "occurredAt", Instant.now().plusSeconds(3600).toString()));

        stock.assertViolations(result, "keyId:UNKNOWN_ID", "occurredAt:DATE_IN_FUTURE", "lines[0].amount:REQUIRED",
                "lines[0].locationId:REQUIRED", "lines[1].productId:UNKNOWN_ID",
                "lines[2].productId:PRODUCT_NOT_STOCK_TRACKED", "lines[3].unit:UNIT_UNKNOWN",
                "lines[3].locationId:UNKNOWN_ID", "lines[3].storeId:UNKNOWN_ID",
                "lines[3].containerTypeId:UNKNOWN_ID", "lines[3].productBarcodeId:BARCODE_NOT_OF_PRODUCT",
                "lines[3].purchasedOn:DATE_IN_FUTURE");
    }

    @Test // conventions: a record chosen anew is active; proposals never name an inactive one
    void inactiveRecords_areRefusedAndNotProposed() throws Exception {
        JsonNode location = stock.location();
        JsonNode unit = stock.packageUnit();
        JsonNode product = stock.product("defaultLocationId", id(location));
        deactivate("/api/v1/locations", location, "name", "type");
        deactivate("/api/v1/units", unit, "name", "namePlural", "abbreviation", "kind", "decimals");

        stock.assertViolations(send(request("productId", id(product), "amount", 1, "unit", "g")),
                "lines[0].locationId:REQUIRED");
        stock.assertViolations(send(request("productId", id(product), "amount", 1, "unit",
                Long.toString(id(unit)), "locationId", id(location))), "lines[0].unit:REFERENCE_INACTIVE",
                "lines[0].locationId:REFERENCE_INACTIVE");
        stock.patchMaster(StockClient.PRODUCTS, body("products", List.of(body("id", id(product), "version",
                product.get("version"), "active", false))));
        stock.assertViolations(send(request("productId", id(product), "amount", 1, "unit", "g")),
                "lines[0].productId:REFERENCE_INACTIVE");
    }

    private void deactivate(String path, JsonNode record, String... kept) throws Exception {
        Map<String, Object> request = body("version", record.get("version"), "active", false);
        for (String property : kept) {
            request.put(property, record.get(property));
        }
        stock.putMaster(path + "/" + id(record), request);
    }

    @Test // FM-BK-7: a price of 0 is a price; malformed input is a field error
    void invalidValues_areFieldErrors() throws Exception {
        long product = id(stock.product());

        assertThat(decimal(stock.purchase("productId", product, "amount", 1, "unit", "g", "price", 0)
                .get("entries").get(0).get("value"))).isZero();
        stock.assertViolations(send(request("productId", product, "amount", 0, "unit", "g", "price", -1)),
                "lines[0].amount:POSITIVE", "lines[0].price:POSITIVE_OR_ZERO");
        stock.assertViolations(send(request("productId", product, "amount", 1.00001, "unit", "g")),
                "lines[0].amount:AMOUNT");
        stock.assertViolations(send(body("lines", List.of())), "lines:NOT_EMPTY");
    }

    @Test // FM-BK-4: a key is stored and shown; the default key is only a proposal of the preview
    void key_isStoredOnlyWhenGiven() throws Exception {
        long gift = keys.findShipped(ShippedKey.PURCHASE_KIND_GIFT).orElseThrow().id();
        long wrongType = keys.findShipped(ShippedKey.REVERSAL_REASON_OTHER).orElseThrow().id();
        Map<String, Object> request = request("productId", id(stock.product()), "amount", 1, "unit", "g");

        JsonNode proposed = stock.preview(request).get("preview");
        assertThat(stock.expect(send(request), 200).get("transaction").has("key")).isFalse();
        request.put("keyId", gift);
        assertThat(stock.expect(send(request), 200).at("/transaction/key/id").asLong()).isEqualTo(gift);
        assertThat(stock.preview(request).at("/preview/key/id").asLong()).isEqualTo(gift);
        request.put("keyId", wrongType);
        stock.assertViolations(send(request), "keyId:UNKNOWN_ID");

        assertThat(proposed.get("keyRequired").asBoolean()).isFalse();
        assertThat(proposed.has("key")).isEqualTo(
                bookingTypes.setup(BookingType.PURCHASE).defaultKey().isPresent());
    }

    @Test // FM-BK-7: the preview needs neither amount nor location nor key and books nothing
    void preview_toleratesWhatIsMissingAndBooksNothing() throws Exception {
        JsonNode product = stock.product("defaultLocationId", null, "defaultDueDays", 7);

        JsonNode answer = stock.preview(request("productId", id(product), "price", 1.99, "purchasedOn",
                BOUGHT.toString()));

        assertThat(answer.has("transaction")).isFalse();
        assertThat(answer.get("entries")).isEmpty();
        JsonNode line = answer.at("/preview/lines/0");
        assertThat(line.has("location")).isFalse();
        assertThat(line.has("stockAmount")).isFalse();
        assertThat(line.has("pricePerUnit")).isFalse();
        assertThat(line.at("/unit/abbreviation").asString()).isEqualTo("g");
        assertThat(line.get("dueDate").asString()).isEqualTo("2026-03-17");
        assertThat(stock.expect(stock.getAs(ENTRIES + "?productId=" + id(product), stock.user()), 200)
                .get("totalElements").asInt()).isZero();
    }
}
