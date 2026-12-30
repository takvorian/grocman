package de.tiktak.grocman.stock.api;

import static de.tiktak.grocman.stock.api.StockClient.MASTER;
import static de.tiktak.grocman.stock.api.StockClient.PRODUCTS;
import static de.tiktak.grocman.stock.api.StockClient.TRANSACTIONS;
import static de.tiktak.grocman.stock.api.StockClient.body;
import static de.tiktak.grocman.stock.api.StockClient.decimal;
import static de.tiktak.grocman.stock.api.StockClient.id;
import static de.tiktak.grocman.stock.api.StockClient.newKey;
import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.key.domain.BookingKeyService;
import de.tiktak.grocman.key.domain.ShippedKey;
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
    private static final String PACKAGE_REQUIRED = "PACKAGE_UNIT_REQUIRED";
    private static final String NO_CONVERSION = "CONVERSION_NOT_FOUND";
    private static final String CONVERSIONS = "/api/v1/unit-conversions";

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
    private WithdrawalClient withdrawals;
    private JsonNode product;
    private JsonNode pack;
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
        assertRefusals(result, code, field + ":" + code);
    }

    /** @param errors each {@code field:CODE} */
    private void assertRefusals(ResultActions result, String code, String... errors) throws Exception {
        JsonNode problem = stock.assertProblem(result, 422, code);
        assertThat(WithdrawalClient.errors(problem)).containsExactlyInAnyOrder(errors);
        problem.get("errors").forEach(error -> assertThat(error.get("message").asString()).isNotBlank()
                .doesNotContain("{"));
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

    @Test // FM-U-6, D50: the price is kept with 16 decimals; one rounded to 4 would make 9.9 of 10
    void priceWithoutEnd_keepsTheValue() throws Exception {
        product = stock.product("stockUnitId", kilogram);
        long entry = id(stock.purchase("productId", id(product), "amount", 3, "unit", "kg", "price", 10)
                .at("/entries/0"));

        restock(gram);
        assertEntry(entry, "3000", "0.0033", "10");
        restock(kilogram);
        assertEntry(entry, "3", "3.3333", "10");
    }

    @Test // FM-U-6, FM-U-3: a used-up price is shown while the last booking is in the present unit
    void entryUsedUpAfterTheChange_showsItsPrice() throws Exception {
        long entry = id(stock.entryOf(product, 500, 2));
        restock(kilogram);
        withdrawals.consume(WithdrawalClient.from(entry, 500, "g"));

        assertNumber(stock.entry(entry).get("pricePerUnit"), "4");
        restock(gram);
        assertThat(stock.entry(entry).has("pricePerUnit")).isFalse();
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
        assertThat(stock.expect(put(product, kilogram), 422).at("/errors/0/message").asString())
                .as("names a way out").contains("Choose a stock unit closer in size to", "correct the amount");
        assertEntry(large, "500", "0.004", "2");
        assertUnit(product, gram);

        JsonNode inKilograms = stock.product("stockUnitId", kilogram);
        stock.purchase("productId", id(inKilograms), "amount", 99_999_999_999L, "unit", "kg");
        assertRefused(put(inKilograms, gram), OUT_OF_RANGE, "stockUnitId");
    }

    @Test // FM-U-6, D50: nor is a price stored that is too large for one unit of the new kind
    void priceThatCannotBeStored_refusesTheChange() throws Exception {
        long entry = id(stock.entryOf(product, new BigDecimal("0.0001"), 99_999_999));
        long reason = keys.findShipped(ShippedKey.INVENTORY_REASON_COUNT_CORRECTION).orElseThrow().id();
        stock.expect(stock.post("/api/v1/stock/corrections", body("keyId", reason, "lines", List.of(body(
                "stockEntryId", entry, "version", stock.entry(entry).get("version"), "amount", 1000, "unit", "g"))),
                newKey(), stock.user()), 200);
        assertEntry(entry, "1000", "999999990000", "999999990000000");

        assertRefused(put(product, kilogram), OUT_OF_RANGE, "stockUnitId"); // 15 digits per kg, 14 fit
        assertUnit(product, gram);
    }

    @Test // FM-U-6: a save with the unit the product has converts nothing
    void sameUnit_changesNothing() throws Exception {
        long entry = id(stock.entryOf(product, 500, 2));
        JsonNode before = stock.entry(entry);

        restock(gram);
        stock.expect(patch(change(product, gram, "labelText", "Same")), 200);

        assertThat(stock.entry(entry)).isEqualTo(before);
    }

    @Test // FM-U-6, FM-U-4: without a conversion the change is refused; the message says what is missing
    void missingConversion_isRefusedUntilItExists() throws Exception {
        long entry = id(stock.entryOf(product, 500, 2));
        pack = stock.packageUnit();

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

    @Test // FM-U-6: used up or not, the way is judged with the barcode of the entry
    void usedUpStock_isJudgedWithItsBarcode() throws Exception {
        pack = stock.packageUnit();
        product = stock.product("stockUnitId", id(pack), "purchaseUnitId", id(pack));
        JsonNode bought = buyPacks(id(stock.barcode(product, 400)), 2, 4);
        withdrawals.consume(WithdrawalClient.from(id(bought.at("/entries/0")), 2, pack.get("abbreviation")
                .asString()));

        stock.expect(patch(change(product, gram)), 200);
        assertUnit(product, gram);
    }

    /** In packs that are the purchase unit too, so that only the barcodes say what one holds. */
    private void productInPacks() throws Exception {
        pack = stock.packageUnit();
        product = stock.product("stockUnitId", id(pack), "purchaseUnitId", id(pack));
    }

    private void usePacksUp(JsonNode bought, int packs) throws Exception {
        withdrawals.consume(WithdrawalClient.from(id(bought.at("/entries/0")), packs,
                pack.get("abbreviation").asString()));
    }

    private void deleteBarcode(long barcodeId) throws Exception {
        String path = PRODUCTS + "/" + id(product) + "/barcodes/" + barcodeId;
        JsonNode barcode = stock.master(path);
        stock.expect(mvc.perform(MockMvcRequestBuilders.delete(path).with(MASTER).header("If-Match",
                "\"" + barcode.get("version").asLong() + "\"")), 204);
    }

    /** Refused with the way out, until the product has a conversion of its own. */
    private void assertHistoryNeedsAConversion() throws Exception {
        assertRefused(patch(change(product, gram)), NOT_CONVERTIBLE, "products[0].stockUnitId");
        assertThat(stock.expect(patch(change(product, gram)), 422).at("/errors/0/message").asString())
                .contains("has stock or bookings in " + pack.get("name").asString(),
                        "Create a conversion for the product", "as the purchase unit first");
        assertUnit(product, id(pack));

        createConversion(product, pack, 400);
        stock.expect(patch(change(product, gram)), 200);
        assertUnit(product, gram);
    }

    @Test // FM-U-6: what is used up is not converted, so it refuses nothing while the open entries convert
    void usedUpStockWithoutAWay_refusesNothingBesideOpenStock() throws Exception {
        productInPacks();
        long open = id(buyPacks(id(stock.barcode(product, 400)), 2, 4).at("/entries/0"));
        JsonNode loose = buyPacks(null, 1, 2);
        usePacksUp(loose, 1);

        stock.expect(patch(change(product, gram)), 200);
        assertEntry(open, "800", "0.005", "4");
        assertThat(stock.entry(id(loose.at("/entries/0"))).has("pricePerUnit")).isFalse();
    }

    @Test // FM-U-6: an open entry without a way refuses the change, whatever the used-up ones could
    void openStockWithoutAWay_refusesTheChange() throws Exception {
        productInPacks();
        usePacksUp(buyPacks(id(stock.barcode(product, 400)), 2, 4), 2);
        buyPacks(null, 1, 2);

        assertHistoryNeedsAConversion();
    }

    @Test // FM-U-6: without open stock the history still needs a way into the new unit
    void usedUpStockWithoutAnyWay_refusesTheChange() throws Exception {
        productInPacks();
        usePacksUp(buyPacks(null, 1, 2), 1);

        assertHistoryNeedsAConversion();
    }

    @Test // FM-U-6: one way is enough for a product that has only used-up stock
    void usedUpStock_needsOnlyOneWay() throws Exception {
        productInPacks();
        usePacksUp(buyPacks(null, 1, 2), 1);
        usePacksUp(buyPacks(id(stock.barcode(product, 400)), 2, 4), 2);

        stock.expect(patch(change(product, gram)), 200);
        assertUnit(product, gram);
    }

    @Test // FM-U-6, FM-BK-3: a purchase booked by mistake without barcode and reversed
    void reversedPurchaseWithoutBarcode_refusesNothingBesideOpenStock() throws Exception {
        productInPacks();
        stock.expect(stock.reverse(id(buyPacks(null, 1, 2).get("transaction"))), 200);
        assertRefused(patch(change(product, gram)), NOT_CONVERTIBLE, "products[0].stockUnitId");
        long open = id(buyPacks(id(stock.barcode(product, 400)), 2, 4).at("/entries/0"));

        stock.expect(patch(change(product, gram)), 200);
        assertEntry(open, "800", "0.005", "4");
    }

    @Test // FM-U-6, FM-P-4: a used-up package whose barcode has been deleted since
    void usedUpStockOfADeletedBarcode_refusesNothingBesideOpenStock() throws Exception {
        productInPacks();
        long deleted = id(stock.barcode(product, 250));
        usePacksUp(buyPacks(deleted, 1, 2), 1);
        deleteBarcode(deleted);
        assertRefused(patch(change(product, gram)), NOT_CONVERTIBLE, "products[0].stockUnitId");
        long open = id(buyPacks(id(stock.barcode(product, 400)), 2, 4).at("/entries/0"));

        stock.expect(patch(change(product, gram)), 200);
        assertEntry(open, "800", "0.005", "4");
    }

    /** Whole packages of the product, whose purchase unit or else stock unit is one. */
    private JsonNode buyPacks(Long barcodeId, int packs, Integer price) throws Exception {
        JsonNode bought = current(product);
        Map<String, Object> line = body("productId", id(product), "amount", packs, "unit", Long.toString(
                (bought.has("purchaseUnit") ? bought.at("/purchaseUnit/id") : bought.at("/stockUnit/id")).asLong()));
        if (barcodeId != null) {
            line.put("productBarcodeId", barcodeId);
        }
        if (price != null) {
            line.put("price", price);
        }
        return stock.purchaseLines(List.of(line));
    }

    @Test // FM-U-6, FM-P-4: what a package held says its barcode
    void entries_areConvertedWithTheirBarcodes() throws Exception {
        pack = stock.packageUnit();
        product = stock.product("stockUnitId", id(pack));
        List<Long> entries = new ArrayList<>();
        for (int grams : List.of(400, 250)) {
            entries.add(id(stock.purchase("productId", id(product), "productBarcodeId",
                    id(stock.barcode(product, grams)), "amount", 2, "unit", Long.toString(id(pack)), "price", 4)
                    .at("/entries/0")));
        }

        stock.expect(put(product, gram, "purchaseUnitId", id(pack)), 200);
        assertEntry(entries.get(0), "800", "0.005", "4");
        assertEntry(entries.get(1), "500", "0.008", "4");

        restock(id(pack)); // the stock unit stands for the package again
        assertEntry(entries.get(0), "2", "2", "4");
        assertEntry(entries.get(1), "2", "2", "4");
    }

    // --- the contents of the packages and their prices ---------------------------------------------------------

    /** In packs of 400 g without purchase unit: two for 4.00 and one without price, worth 6.00 together. */
    private void stockInPacks() throws Exception {
        pack = stock.packageUnit();
        product = stock.product("stockUnitId", id(pack));
        long code = id(stock.barcode(product, 400));
        buyPacks(code, 2, 4);
        buyPacks(code, 1, null);
        assertWorth("6");
        assertHistory("2");
    }

    /** What the stock is worth, stock without price at the last price (FM-S-7). */
    private void assertWorth(String value) throws Exception {
        assertNumber(stock.expect(stock.getAs("/api/v1/stock?q=" + product.get("name").asString(), stock.user()), 200)
                .at("/content/0/value"), value);
    }

    /** The one price per stock unit, in the list and in its key figures. */
    private void assertHistory(String price) throws Exception {
        JsonNode history = stock.master(PRODUCTS + "/" + id(product) + "/prices?from=1900-01-01");
        assertThat(history.get("entries")).hasSize(1);
        assertNumber(history.at("/entries/0/price"), price);
        assertNumber(history.at("/statistics/last"), price);
    }

    private void assertInGramsWithItsPrices() throws Exception {
        assertUnit(product, gram);
        assertThat(current(product).at("/purchaseUnit/id").asLong()).isEqualTo(id(pack));
        assertWorth("6");
        assertHistory("0.005");
    }

    @Test // FM-U-6, FM-P-4, FM-PR-6, FM-S-7, D40: the barcodes keep "1 pack = 400 g", so every price is still known
    void packages_keepTheirContentsAndPrices() throws Exception {
        stockInPacks();

        assertRefused(put(product, gram), PACKAGE_REQUIRED, "purchaseUnitId");
        assertThat(stock.expect(put(product, gram), 422).at("/errors/0/message").asString())
                .contains(pack.get("name").asString(), product.get("name").asString());
        assertRefused(put(product, gram, "purchaseUnitId", kilogram), PACKAGE_REQUIRED, "purchaseUnitId");
        assertRefused(put(product, gram, "purchaseUnitId", id(stock.packageUnit())), PACKAGE_REQUIRED,
                "purchaseUnitId");
        stock.assertViolations(put(product, gram, "purchaseUnitId", Long.MAX_VALUE), "purchaseUnitId:UNIT_UNKNOWN");
        assertUnit(product, id(pack));
        assertWorth("6");

        stock.expect(put(product, gram, "purchaseUnitId", id(pack)), 200);
        assertInGramsWithItsPrices();
    }

    @Test // FM-U-6, FM-P-7: the same in the bulk change
    void packages_inTheBulkChange() throws Exception {
        stockInPacks();

        assertRefused(patch(change(product, gram)), PACKAGE_REQUIRED, "products[0].purchaseUnitId");
        assertWorth("6");
        stock.expect(patch(change(product, gram, "purchaseUnitId", id(pack))), 200);
        assertInGramsWithItsPrices();
    }

    @Test // FM-U-6, W06.5: and in the CSV import, its preview included
    void packages_inTheCsvImport() throws Exception {
        stockInPacks();
        String[] refused = {"id,stockUnit", id(product) + ",g"};
        String[] file = {"id,stockUnit,purchaseUnit", id(product) + ",g," + pack.get("abbreviation").asString()};

        assertRowErrors(refused, "purchaseUnit:" + PACKAGE_REQUIRED);
        assertRefused(stock.importProducts(false, refused), PACKAGE_REQUIRED, "rows[0].purchaseUnit");
        assertWorth("6");
        assertRowErrors(file);
        stock.expect(stock.importProducts(false, file), 200);
        assertInGramsWithItsPrices();
    }

    /** The errors of the only row in the preview, each {@code column:CODE}. */
    private void assertRowErrors(String[] file, String... errors) throws Exception {
        assertThat(WithdrawalClient.errors(stock.expect(stock.importProducts(true, file), 200).at("/rows/0")))
                .containsExactlyInAnyOrder(errors);
    }

    @Test // FM-U-6, FM-P-4: a purchase unit that stands for the package stays too, also without stock
    void purchaseUnit_staysWithTheContents() throws Exception {
        pack = stock.packageUnit();
        product = stock.product("purchaseUnitId", id(pack));
        stock.expect(put(product, kilogram, "purchaseUnitId", id(pack)), 200);
        stock.barcode(product, 500);

        assertRefused(put(product, gram), PACKAGE_REQUIRED, "purchaseUnitId");
        stock.expect(put(product, gram, "purchaseUnitId", id(pack)), 200);
        stock.expect(put(product, id(pack)), 200); // the pack is the stock unit now
        assertUnit(product, id(pack));
    }

    @Test // FM-U-6, FM-P-4, D68: a package unit chosen wrongly is replaced as the messages say, purchase unit first
    void wrongPackageUnit_isReplacedInTwoSteps() throws Exception {
        stockInPacks();
        JsonNode jar = stock.packageUnit();

        assertRefused(put(product, id(jar)), PACKAGE_REQUIRED, "purchaseUnitId");
        assertThat(stock.expect(put(product, id(jar)), 422).at("/errors/0/message").asString())
                .contains("change the purchase unit first, then the stock unit");
        assertRefused(put(product, id(pack), "purchaseUnitId", id(jar)), "PACKAGE_CONTENT_IN_USE",
                "purchaseUnitId"); // D68: the packs in stock would lose their 400 g
        createConversion(product, pack, 400);
        stock.expect(put(product, id(pack), "purchaseUnitId", id(jar)), 200);
        stock.createMaster(CONVERSIONS, "productId", id(product), "fromUnitId", id(pack), "toUnitId", id(jar),
                "factor", 1); // else the last price, per pack, could not be read per jar (FM-PR-6)
        stock.expect(put(product, id(jar), "purchaseUnitId", id(jar)), 200);
        assertUnit(product, id(jar));
        assertWorth("6");
    }

    @Test // FM-U-6, FM-P-4: pieces with barcodes: the message names the purchase unit as a way out, and it is one
    void pieces_becomeGramsWithThePieceAsPurchaseUnit() throws Exception {
        long piece = stock.unit(ShippedUnit.PIECE);
        product = stock.product("stockUnitId", piece);
        long entry = id(buyPacks(id(stock.barcode(product, 400)), 2, 4).at("/entries/0"));

        assertRefused(put(product, gram), NOT_CONVERTIBLE, "stockUnitId");
        assertThat(stock.expect(put(product, gram), 422).at("/errors/0/message").asString())
                .contains("Create a conversion for the product", "as the purchase unit first");
        stock.expect(put(product, piece, "purchaseUnitId", piece), 200);
        stock.expect(put(product, gram, "purchaseUnitId", piece), 200);
        assertEntry(entry, "800", "0.005", "4");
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

    @Test // FM-U-6: an amount that cannot follow is named, with or without stock
    void amountsOfTheProduct_thatCannotFollow() throws Exception {
        product = stock.product("minStockAmount", new BigDecimal("0.01"));

        assertRefused(patch(change(product, kilogram)), OUT_OF_RANGE, "products[0].minStockAmount");
        stock.expect(patch(change(product, kilogram, "minStockAmount", 1)), 200);
        long other = id(stock.packageUnit());
        assertRefusals(patch(change(product, other)), NOT_CONVERTIBLE, "products[0].minStockAmount:" + NO_CONVERSION);
        assertUnit(product, kilogram);
        stock.expect(patch(change(product, other, "minStockAmount", 2)), 200);
        assertNumber(current(product).get("minStockAmount"), "2");
        stock.assertViolations(patch(change(product, Long.MAX_VALUE)), "products[0].stockUnitId:UNIT_UNKNOWN");
    }

    /** Changes to {@code unit}, which only a barcode knows: refused at the amounts, until they are sent or cleared. */
    private void assertAmountsMustBeSent(JsonNode unit) throws Exception {
        String abbreviation = unit.get("abbreviation").asString();
        String[] file = {"id,stockUnit", id(product) + "," + abbreviation};

        assertRefusals(patch(change(product, id(unit))), NOT_CONVERTIBLE,
                "products[0].minStockAmount:" + NO_CONVERSION, "products[0].quickConsumeAmount:" + NO_CONVERSION);
        assertRowErrors(file, "minStockAmount:" + NO_CONVERSION, "quickConsumeAmount:" + NO_CONVERSION);
        assertRefusals(stock.importProducts(false, file), NOT_CONVERTIBLE, "rows[0].minStockAmount:" + NO_CONVERSION,
                "rows[0].quickConsumeAmount:" + NO_CONVERSION);
        stock.assertViolations(patch(change(product, id(unit), "labelText", "two\nlines")),
                "products[0].labelText:TEXT_NOT_SINGLE_LINE", "products[0].minStockAmount:" + NO_CONVERSION,
                "products[0].quickConsumeAmount:" + NO_CONVERSION);

        assertRowErrors(new String[] {"id,stockUnit,minStockAmount,quickConsumeAmount", id(product) + ","
                + abbreviation + ",2,"});
        Map<String, Object> resolved = change(product, id(unit), "minStockAmount", 2);
        resolved.put("quickConsumeAmount", null);
        stock.expect(patch(resolved), 200);
        assertUnit(product, id(unit));
        assertNumber(current(product).get("minStockAmount"), "2");
        assertThat(current(product).has("quickConsumeAmount")).isFalse();
    }

    @Test // FM-U-6, FM-S-3: 1000 g do not become 1000 packs because only a barcode knows how much a pack holds
    void amountsOfAProductInGrams_doNotBecomePacks() throws Exception {
        pack = stock.packageUnit();
        product = stock.product("purchaseUnitId", id(pack), "minStockAmount", 1000, "quickConsumeAmount", 100);
        long entry = id(buyPacks(id(stock.barcode(product, 500)), 2, 4).at("/entries/0"));

        assertAmountsMustBeSent(pack);
        assertEntry(entry, "2", "2", "4");
    }

    @Test // FM-U-6, FM-S-3: nor do 3 packs become 3 g
    void amountsOfAProductInPacks_doNotBecomeGrams() throws Exception {
        pack = stock.packageUnit();
        product = stock.product("stockUnitId", id(pack), "purchaseUnitId", id(pack), "minStockAmount", 3,
                "quickConsumeAmount", 1);
        long entry = id(buyPacks(id(stock.barcode(product, 400)), 2, 4).at("/entries/0"));

        assertAmountsMustBeSent(stock.master("/api/v1/units/" + gram));
        assertEntry(entry, "800", "0.005", "4");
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
        pack = stock.packageUnit();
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
        pack = stock.packageUnit();
        JsonNode unused = stock.product();
        long entry = id(stock.entryOf(product, 500, 2));
        String[] refused = {"id,stockUnit", id(unused) + ",kg",
            id(product) + "," + pack.get("abbreviation").asString()};
        String[] file = {"id,stockUnit", id(unused) + ",kg", id(product) + ",kg"};

        JsonNode rows = stock.expect(stock.importProducts(true, refused), 200).get("rows");
        assertThat(rows.get(0).get("errors")).isEmpty();
        assertThat(WithdrawalClient.errors(rows.get(1))).containsExactly("stockUnit:" + NOT_CONVERTIBLE);
        assertRefused(stock.importProducts(false, refused), NOT_CONVERTIBLE, "rows[1].stockUnit");
        assertUnit(unused, gram);
        stock.expect(stock.importProducts(true, file), 200).get("rows")
                .forEach(row -> assertThat(row.get("errors")).isEmpty());
        assertEntry(entry, "500", "0.004", "2");
        stock.expect(stock.importProducts(false, file), 200);
        assertEntry(entry, "0.5", "4", "2");
        assertUnit(unused, kilogram);
    }
}
