package de.tiktak.grocman.stock.api;

import static de.tiktak.grocman.stock.api.StockClient.MASTER;
import static de.tiktak.grocman.stock.api.StockClient.PRODUCTS;
import static de.tiktak.grocman.stock.api.StockClient.TRANSACTIONS;
import static de.tiktak.grocman.stock.api.StockClient.body;
import static de.tiktak.grocman.stock.api.StockClient.decimal;
import static de.tiktak.grocman.stock.api.StockClient.id;
import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.masterdata.domain.ShippedUnit;
import de.tiktak.grocman.masterdata.domain.UnitService;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.TestUsers;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** FM-U-6: another stock unit converts the stock of the product and leaves its bookings alone. */
@IntegrationTest
class StockUnitChangeIT {

    private static final String NOT_CONVERTIBLE = "STOCK_UNIT_NOT_CONVERTIBLE";
    private static final String OUT_OF_RANGE = "STOCK_UNIT_OUT_OF_RANGE";
    private static final String CONVERSIONS = "/api/v1/unit-conversions";

    @Autowired
    private MockMvc mvc;
    @Autowired
    private JsonMapper json;
    @Autowired
    private UnitService units;
    @Autowired
    private TestUsers users;

    private StockClient stock;
    private WithdrawalClient withdrawals;
    private JsonNode product;
    private long gram;
    private long kilogram;

    @BeforeEach
    void setUp() throws Exception {
        stock = new StockClient(mvc, json, units, users);
        withdrawals = new WithdrawalClient(stock);
        product = stock.product();
        gram = stock.unit(ShippedUnit.GRAM);
        kilogram = stock.unit(ShippedUnit.KILOGRAM);
    }

    private JsonNode current(JsonNode changed) throws Exception {
        return stock.master(PRODUCTS + "/" + id(changed));
    }

    private ResultActions put(JsonNode changed, long unitId, Object... more) throws Exception {
        Map<String, Object> request = body("name", changed.get("name"), "stockUnitId", unitId, "kind", "FOOD",
                "active", true, "stockTracked", true, "checkStockInRecipes", true, "freezable", true,
                "openedCountsAsMissing", false, "moveOnOpen", false, "dueType", "BEST_BEFORE", "neverExpires", false,
                "chillMode", "NONE", "keyIds", List.of(), "version", current(changed).get("version"));
        request.putAll(body(more));
        return mvc.perform(MockMvcRequestBuilders.put(PRODUCTS + "/" + id(changed)).with(MASTER)
                .contentType("application/json").content(json.writeValueAsString(request)));
    }

    private void restock(long unitId) throws Exception {
        stock.expect(put(product, unitId), 200);
    }

    private Map<String, Object> change(JsonNode changed, long unitId, Object... more) throws Exception {
        Map<String, Object> change = body("id", id(changed), "version", current(changed).get("version"),
                "stockUnitId", unitId);
        change.putAll(body(more));
        return change;
    }

    @SafeVarargs
    private ResultActions patch(Map<String, Object>... changes) throws Exception {
        List<Map<String, Object>> all = new ArrayList<>();
        for (Map<String, Object> change : changes) {
            all.add(change);
        }
        return stock.patchJson(PRODUCTS, body("products", all), MASTER);
    }

    private void assertRefused(ResultActions result, String code, String field) throws Exception {
        JsonNode problem = stock.assertProblem(result, 422, code);
        assertThat(WithdrawalClient.errors(problem)).containsExactly(field + ":" + code);
        assertThat(problem.at("/errors/0/message").asString()).isNotBlank().doesNotContain("{");
    }

    private void assertUnit(JsonNode checked, long unitId) throws Exception {
        assertThat(current(checked).at("/stockUnit/id").asLong()).isEqualTo(unitId);
    }

    private void assertNumber(JsonNode number, String expected) {
        assertThat(decimal(number)).isEqualByComparingTo(expected);
    }

    private void assertEntry(long entryId, String amount, String pricePerUnit, String value) throws Exception {
        JsonNode entry = stock.entry(entryId);
        assertNumber(entry.at("/stockAmount/amount"), amount);
        assertNumber(entry.get("pricePerUnit"), pricePerUnit);
        assertNumber(entry.get("value"), value);
    }

    private JsonNode journal(String parameters) throws Exception {
        return stock.expect(stock.getAs(TRANSACTIONS + "?productId=" + id(product) + parameters, stock.user()), 200)
                .get("content");
    }

    // --- amounts and values ------------------------------------------------------------------------------------

    @Test // FM-U-6: amounts are converted, values stay; bookings are unchanged and the change is none
    void openEntries_areConvertedAndKeepTheirValue() throws Exception {
        long priced = id(stock.entryOf(product, 500, 2));
        JsonNode unpriced = stock.purchase("productId", id(product), "amount", 250, "unit", "g");
        long version = stock.entry(priced).get("version").asLong();
        JsonNode bookings = journal("");

        restock(kilogram);

        assertUnit(product, kilogram);
        assertEntry(priced, "0.5", "4", "2");
        JsonNode entry = stock.entry(priced);
        assertThat(entry.at("/stockAmount/unit/id").asLong()).isEqualTo(kilogram);
        assertThat(entry.get("version").asLong()).isGreaterThan(version);
        JsonNode withoutPrice = stock.entry(id(unpriced.at("/entries/0")));
        assertNumber(withoutPrice.at("/stockAmount/amount"), "0.25");
        assertThat(withoutPrice.has("pricePerUnit") || withoutPrice.has("value")).isFalse();
        JsonNode after = journal("");
        assertThat(after).hasSameSizeAs(bookings);
        for (int index = 0; index < after.size(); index++) {
            assertThat(after.get(index).get("booking")).isEqualTo(bookings.get(index).get("booking"));
        }
    }

    @Test // FM-U-6: each entry is rounded once, half up, so the sum may differ by half a unit per entry; no value does
    void amounts_areRoundedPerEntry() throws Exception {
        List<Long> entries = new ArrayList<>();
        for (String grams : List.of("333.35", "333.34", "0.05")) {
            entries.add(id(stock.entryOf(product, new BigDecimal(grams), 1)));
        }

        restock(kilogram);

        BigDecimal sum = BigDecimal.ZERO;
        for (int index = 0; index < entries.size(); index++) {
            JsonNode entry = stock.entry(entries.get(index));
            assertNumber(entry.at("/stockAmount/amount"), List.of("0.3334", "0.3333", "0.0001").get(index));
            assertNumber(entry.get("value"), "1");
            sum = sum.add(decimal(entry.at("/stockAmount/amount")));
        }
        assertThat(sum.subtract(new BigDecimal("0.66674")).abs()).isLessThanOrEqualTo(new BigDecimal("0.00015"));
    }

    @Test // FM-U-6: an entry that would become 0 or too large refuses the change of all of them
    void amountThatCannotBeStored_refusesTheChange() throws Exception {
        long large = id(stock.entryOf(product, 500, 2));
        stock.purchase("productId", id(product), "amount", new BigDecimal("0.04"), "unit", "g");

        assertRefused(put(product, kilogram), OUT_OF_RANGE, "stockUnitId");
        assertEntry(large, "500", "0.004", "2");
        assertUnit(product, gram);

        JsonNode inKilograms = stock.product("stockUnitId", kilogram);
        stock.purchase("productId", id(inKilograms), "amount", 99_999_999_999L, "unit", "kg");
        assertRefused(put(inKilograms, gram), OUT_OF_RANGE, "stockUnitId");
    }

    @Test // FM-U-6, FM-U-4: without a conversion the change is refused; the message says what is missing
    void missingConversion_isRefusedUntilItExists() throws Exception {
        long entry = id(stock.entryOf(product, 500, 2));
        JsonNode pack = stock.packageUnit();

        assertRefused(put(product, id(pack)), NOT_CONVERTIBLE, "stockUnitId");
        assertThat(stock.expect(put(product, id(pack)), 422).at("/errors/0/message").asString())
                .contains(pack.get("name").asString(), product.get("name").asString());
        stock.assertViolations(put(product, id(pack), "labelText", "two\nlines"), "labelText:TEXT_NOT_SINGLE_LINE",
                "stockUnitId:" + NOT_CONVERTIBLE);
        assertUnit(product, gram);

        createConversion(product, pack, 400);
        restock(id(pack));
        assertEntry(entry, "1.25", "1.6", "2");
    }

    private JsonNode createConversion(JsonNode owner, JsonNode pack, int grams) throws Exception {
        return stock.createMaster(CONVERSIONS, "productId", id(owner), "fromUnitId", id(pack), "toUnitId", gram,
                "factor", grams);
    }

    @Test // FM-U-6: bookings alone need the conversion too; the price per unit of then is not shown in the new one
    void usedUpStock_staysInItsUnit() throws Exception {
        long entry = id(stock.entryOf(product, 500, 2));
        withdrawals.consume(WithdrawalClient.from(entry, 500, "g"));

        assertRefused(put(product, id(stock.packageUnit())), NOT_CONVERTIBLE, "stockUnitId");
        assertThat(stock.entry(entry).has("pricePerUnit")).isTrue();
        restock(kilogram);
        JsonNode closed = stock.entry(entry);
        assertThat(closed.has("closedAt")).isTrue();
        assertThat(closed.has("pricePerUnit") || closed.has("value")).isFalse();
        restock(gram);
        assertThat(stock.entry(entry).has("pricePerUnit")).isTrue();
    }

    @Test // FM-U-6, FM-P-4: what a package held says its barcode, also where the change removes that conversion
    void entries_areConvertedWithTheirBarcodes() throws Exception {
        JsonNode pack = stock.packageUnit();
        product = stock.product("stockUnitId", id(pack));
        List<Long> entries = new ArrayList<>();
        for (int grams : List.of(400, 250)) {
            entries.add(id(stock.purchase("productId", id(product), "productBarcodeId",
                    id(stock.barcode(product, grams)), "amount", 2, "unit", Long.toString(id(pack)), "price", 4)
                    .at("/entries/0")));
        }

        restock(gram);

        assertEntry(entries.get(0), "800", "0.005", "4");
        assertEntry(entries.get(1), "500", "0.008", "4");
        assertRefused(put(product, id(pack)), NOT_CONVERTIBLE, "stockUnitId"); // the barcodes say nothing any more
    }

    // --- the other amounts of the product ----------------------------------------------------------------------

    private void assertAmounts(String quickConsumeAmount, String minStockAmount) throws Exception {
        JsonNode changed = current(product);
        assertNumber(changed.get("quickConsumeAmount"), quickConsumeAmount);
        assertNumber(changed.get("minStockAmount"), minStockAmount);
        assertNumber(changed.get("tareWeight"), "80");
    }

    @Test // FM-U-6, FM-P-7: an amount the request names wins, one it does not name follows; the tare is in grams
    void amountsOfTheProduct_followUnlessSent() throws Exception {
        product = stock.product("quickConsumeAmount", 100, "minStockAmount", 1000, "tareWeight", 80);
        stock.entryOf(product, 500, 2);

        stock.expect(patch(change(product, kilogram)), 200);
        assertAmounts("0.1", "1");
        stock.expect(patch(change(product, gram, "minStockAmount", 750)), 200);
        assertAmounts("100", "750");
        stock.expect(patch(change(product, kilogram, "quickConsumeAmount", 2)), 200);
        assertAmounts("2", "0.75");
        stock.expect(put(product, gram, "quickConsumeAmount", 50, "minStockAmount", 600, "tareWeight", 80), 200);
        assertAmounts("50", "600");
        stock.expect(stock.importProducts(false, "id,stockUnit,minStockAmount", id(product) + ",kg,3"), 200);
        assertAmounts("0.05", "3");
    }

    @Test // FM-U-6: an amount that cannot follow is named; without stock and conversion it stays as in M1
    void amountsOfTheProduct_thatCannotFollow() throws Exception {
        product = stock.product("minStockAmount", new BigDecimal("0.01"));

        assertRefused(patch(change(product, kilogram)), OUT_OF_RANGE, "products[0].minStockAmount");
        stock.expect(patch(change(product, kilogram, "minStockAmount", 1)), 200);
        stock.expect(patch(change(product, id(stock.packageUnit()))), 200);
        assertNumber(current(product).get("minStockAmount"), "1");
        stock.assertViolations(patch(change(product, Long.MAX_VALUE)), "products[0].stockUnitId:UNIT_UNKNOWN");
    }

    @Test // FM-U-6, FM-PR-6, D44: what was paid stays; the price per unit is read in the new one
    void priceHistory_isReadInTheNewUnit() throws Exception {
        stock.entryOf(product, 500, 2);
        String prices = PRODUCTS + "/" + id(product) + "/prices?from=1900-01-01";
        JsonNode before = stock.master(prices);

        restock(kilogram);

        JsonNode after = stock.master(prices);
        assertThat(after.at("/entries")).hasSize(1);
        assertNumber(before.at("/entries/0/entry/packPrice"), "2");
        assertThat(after.at("/entries/0/entry/packPrice")).isEqualTo(before.at("/entries/0/entry/packPrice"));
        assertThat(after.at("/entries/0/entry/packAmount")).isEqualTo(before.at("/entries/0/entry/packAmount"));
        assertNumber(before.at("/entries/0/price"), "0.004");
        assertNumber(after.at("/entries/0/price"), "4");
    }

    // --- journal and reversals ---------------------------------------------------------------------------------

    private Map<Long, Boolean> reversible() throws Exception {
        Map<Long, Boolean> reversible = new HashMap<>();
        journal("").forEach(row -> reversible.put(row.get("transactionId").asLong(),
                row.get("reversible").asBoolean()));
        return reversible;
    }

    private void assertUnitChanged(long transactionId) throws Exception {
        assertThat(reversible()).containsEntry(transactionId, false);
        assertThat(stock.assertProblem(stock.reverse(transactionId), 422, "REVERSAL_UNIT_CHANGED").get("detail")
                .asString()).contains(product.get("name").asString());
    }

    @Test // FM-U-6, FM-BK-3: a booking in another unit is not reversed; the later ones do not hide the reason
    void bookingBeforeTheChange_isNotReversible() throws Exception {
        JsonNode purchase = stock.purchase("productId", id(product), "amount", 500, "unit", "g");
        long entry = id(purchase.at("/entries/0"));
        assertThat(reversible()).containsEntry(id(purchase.get("transaction")), true);

        restock(kilogram);
        assertUnitChanged(id(purchase.get("transaction")));

        long later = id(withdrawals.consume(WithdrawalClient.from(entry, 200, "g")).get("transaction"));
        assertThat(reversible()).containsEntry(later, true);
        assertUnitChanged(id(purchase.get("transaction")));
        stock.expect(stock.reverse(later), 200);
        withdrawals.assertAmount(entry, "0.5");
    }

    @Test // FM-U-6, FM-BK-3: there and back without a rounding, everything is as it was, and so is the reversal
    void thereAndBack_isReversibleAgain() throws Exception {
        long entry = id(stock.entryOf(product, 500, 2));
        long consumption = id(withdrawals.consume(WithdrawalClient.from(entry, 200, "g")).get("transaction"));

        restock(kilogram);
        restock(gram);

        assertThat(reversible()).containsEntry(consumption, true);
        stock.expect(stock.reverse(consumption), 200);
        assertEntry(entry, "500", "0.004", "2");
    }

    @Test // FM-U-6, FM-BK-3: a rounding on the way leaves another amount than the booking did: never reversed
    void thereAndBackWithARounding_isNotReversible() throws Exception {
        long entry = id(stock.entryOf(product, 500, 2));
        long consumption = id(withdrawals.consume(WithdrawalClient.from(entry, new BigDecimal("166.6667"), "g"))
                .get("transaction"));

        restock(kilogram);
        restock(gram);

        withdrawals.assertAmount(entry, "333.3");
        assertUnitChanged(consumption);
    }

    @Test // FM-U-6, FM-BK-3: nor when the conversion says something else on the way back
    void thereAndBackWithAnotherFactor_isNotReversible() throws Exception {
        JsonNode pack = stock.packageUnit();
        JsonNode conversion = createConversion(product, pack, 400);
        JsonNode purchase = stock.purchase("productId", id(product), "amount", 800, "unit", "g");

        restock(id(pack));
        stock.putMaster(CONVERSIONS + "/" + id(conversion), body("fromUnitId", id(pack), "toUnitId", gram, "factor",
                500, "version", conversion.get("version")));
        restock(gram);

        withdrawals.assertAmount(id(purchase.at("/entries/0")), "1000");
        assertUnitChanged(id(purchase.get("transaction")));
    }

    @Test // FM-U-6, FM-BK-18: the sums name an amount per unit and add up what the bookings were worth
    void totals_nameBothUnits() throws Exception {
        long entry = id(stock.entryOf(product, 500, 2));
        withdrawals.consume(WithdrawalClient.from(entry, 100, "g"));
        restock(kilogram);
        withdrawals.consume(WithdrawalClient.from(entry, 200, "g"));

        JsonNode consumption = stock.expect(stock.getAs(TRANSACTIONS + "/totals?productId=" + id(product),
                stock.user()), 200).get("consumption");

        Map<Long, BigDecimal> amounts = new HashMap<>();
        consumption.get("amounts").forEach(sum -> amounts.put(sum.at("/unit/id").asLong(),
                decimal(sum.get("amount")).stripTrailingZeros()));
        assertThat(amounts).isEqualTo(Map.of(gram, new BigDecimal("1E+2"), kilogram, new BigDecimal("0.2")));
        assertNumber(consumption.get("value"), "1.2");
    }

    @Test // FM-U-6, FM-P-2, FM-S-3: the stock of a child counts for its parent, whichever of the two is changed
    void stockOfAChild_countsForItsParentAfterwards() throws Exception {
        JsonNode parent = stock.product("minStockAmount", 1000);
        product = stock.product("parentProductId", id(parent));
        stock.entryOf(product, 500, 2);
        stock.entryOf(parent, 300, 2);

        stock.expect(put(product, kilogram, "parentProductId", id(parent)), 200);
        assertAvailable(parent, "800", "200");
        stock.expect(patch(change(parent, kilogram)), 200);
        assertAvailable(parent, "0.8", "0.2");
    }

    private void assertAvailable(JsonNode parent, String available, String missing) throws Exception {
        JsonNode minimum = stock.expect(stock.getAs("/api/v1/stock?q=" + parent.get("name").asString(),
                stock.user()), 200).at("/content/0/minimumStock");
        assertNumber(minimum.get("available"), available);
        assertNumber(minimum.get("missing"), missing);
        assertThat(minimum.get("incomplete").asBoolean()).isFalse();
    }

    // --- several products --------------------------------------------------------------------------------------

    @Test // FM-U-6, FM-P-7: all or nothing, naming the product; 400 as soon as anything else is wrong
    void bulkChange_isAllOrNothing() throws Exception {
        JsonNode other = stock.product();
        long entry = id(stock.entryOf(product, 500, 2));
        long tiny = id(stock.purchase("productId", id(other), "amount", new BigDecimal("0.04"), "unit", "g")
                .at("/entries/0"));

        assertRefused(patch(change(product, kilogram), change(other, kilogram)), OUT_OF_RANGE,
                "products[1].stockUnitId");
        assertEntry(entry, "500", "0.004", "2");
        assertThat(WithdrawalClient.errors(stock.assertProblem(patch(change(product, id(stock.packageUnit())),
                change(other, kilogram)), 422, NOT_CONVERTIBLE))).containsExactly(
                "products[0].stockUnitId:" + NOT_CONVERTIBLE, "products[1].stockUnitId:" + OUT_OF_RANGE);
        stock.assertViolations(patch(change(product, kilogram, "name", " "), change(other, kilogram)),
                "products[0].name:REQUIRED", "products[1].stockUnitId:" + OUT_OF_RANGE);

        withdrawals.consume(WithdrawalClient.from(tiny, new BigDecimal("0.04"), "g"));
        stock.expect(patch(change(product, kilogram), change(other, kilogram)), 200);
        assertEntry(entry, "0.5", "4", "2");
    }

    @Test // FM-U-6, W06.5: the preview names the row and changes nothing, the import converts or refuses the file
    void csvImport_convertsTheStock() throws Exception {
        JsonNode pack = stock.packageUnit();
        long entry = id(stock.entryOf(product, 500, 2));
        String[] refused = {"id,stockUnit", id(product) + "," + pack.get("abbreviation").asString()};
        String[] file = {"id,stockUnit", id(product) + ",kg"};

        assertThat(stock.expect(stock.importProducts(true, refused), 200).at("/rows/0/errors/0/code").asString())
                .isEqualTo(NOT_CONVERTIBLE);
        assertRefused(stock.importProducts(false, refused), NOT_CONVERTIBLE, "rows[0].stockUnit");
        assertThat(stock.expect(stock.importProducts(true, file), 200).at("/rows/0/errors")).isEmpty();
        assertEntry(entry, "500", "0.004", "2");
        stock.expect(stock.importProducts(false, file), 200);
        assertEntry(entry, "0.5", "4", "2");
    }
}
