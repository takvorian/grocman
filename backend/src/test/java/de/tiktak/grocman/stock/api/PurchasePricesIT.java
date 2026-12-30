package de.tiktak.grocman.stock.api;

import static de.tiktak.grocman.stock.api.StockClient.PRODUCTS;
import static de.tiktak.grocman.stock.api.StockClient.PURCHASES;
import static de.tiktak.grocman.stock.api.StockClient.body;
import static de.tiktak.grocman.stock.api.StockClient.decimal;
import static de.tiktak.grocman.stock.api.StockClient.id;
import static de.tiktak.grocman.stock.api.StockClient.newKey;
import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.key.domain.BookingKeyService;
import de.tiktak.grocman.key.domain.ShippedKey;
import de.tiktak.grocman.masterdata.domain.InstallationCalendar;
import de.tiktak.grocman.masterdata.domain.ShippedUnit;
import de.tiktak.grocman.masterdata.domain.UnitService;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.TestUsers;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Purchases and the price history: entries, last prices, proposals (FM-PR-2, FM-PR-5, FM-P-4, FM-BK-3, FM-BK-7). */
@IntegrationTest
class PurchasePricesIT {

    private static final String DAY = "2026-03-10";
    private static final String LATER = "2026-03-11";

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
    private InstallationCalendar calendar;

    private StockClient stock;
    private JsonNode pack;
    /** Kept in grams and bought in packs. */
    private JsonNode product;

    @BeforeEach
    void setUp() throws Exception {
        stock = new StockClient(mvc, json, units, users);
        pack = stock.packageUnit();
        product = stock.product("purchaseUnitId", id(pack));
    }

    private String prices(JsonNode owner) {
        return PRODUCTS + "/" + id(owner) + "/prices";
    }

    private JsonNode history(JsonNode owner) throws Exception {
        return stock.master(prices(owner) + "?from=1900-01-01");
    }

    private JsonNode onlyEntry(JsonNode owner) throws Exception {
        JsonNode entries = history(owner).get("entries");
        assertThat(entries).hasSize(1);
        return entries.get(0).get("entry");
    }

    private static String plain(JsonNode number) {
        return number.decimalValue().stripTrailingZeros().toPlainString();
    }

    private String statistics(JsonNode owner) throws Exception {
        JsonNode figures = history(owner).get("statistics");
        return figures == null ? "none" : figures.get("count") + " " + plain(figures.get("last")) + " "
                + plain(figures.get("lowest")) + " " + plain(figures.get("highest"));
    }

    /** The last price of a barcode, {@code -} without one. */
    private String lastPrice(JsonNode barcode) throws Exception {
        for (JsonNode found : stock.master(PRODUCTS + "/" + id(product) + "/barcodes").get("content")) {
            if (id(found) == id(barcode)) {
                return found.has("lastPrice") ? plain(found.get("lastPrice")) : "-";
            }
        }
        throw new AssertionError("The barcode is gone");
    }

    private long transaction(JsonNode purchase) {
        return id(purchase.get("transaction"));
    }

    private JsonNode grams(Object amount, Object price, String day) throws Exception {
        return stock.purchase("productId", id(product), "amount", amount, "unit", "g", "price", price, "purchasedOn",
                day);
    }

    private JsonNode packs(JsonNode barcode, Object amount, Object price, String day) throws Exception {
        return stock.purchase("productId", id(product), "productBarcodeId", id(barcode), "amount", amount, "price",
                price, "purchasedOn", day);
    }

    private void reverse(JsonNode purchase) throws Exception {
        stock.expect(stock.reverse(transaction(purchase)), 200);
    }

    @Test // FM-PR-2, D44: what was observed, with the content of the package frozen
    void purchaseWithAPrice_makesAnEntryWithEverythingObserved() throws Exception {
        JsonNode barcode = stock.barcode(product, 400);
        JsonNode store = stock.store();

        JsonNode purchase = stock.purchase("productId", id(product), "productBarcodeId", id(barcode), "amount", 3,
                "price", 5.97, "storeId", id(store), "purchasedOn", DAY);

        JsonNode entry = onlyEntry(product);
        assertThat(entry.get("source").asString()).isEqualTo("PURCHASE");
        assertThat(entry.get("stockTransactionId").asLong()).isEqualTo(transaction(purchase));
        assertThat(entry.get("date").asString()).isEqualTo(DAY);
        assertThat(entry.at("/store/id").asLong()).isEqualTo(id(store));
        assertThat(entry.at("/barcode/id").asLong()).isEqualTo(id(barcode));
        assertThat(plain(entry.get("packPrice"))).isEqualTo("5.97");
        assertThat(plain(entry.get("packAmount"))).isEqualTo("3");
        assertThat(entry.at("/packUnit/id").asLong()).isEqualTo(id(pack));
        assertThat(plain(entry.get("stockAmount"))).isEqualTo("1200");
        assertThat(entry.at("/unit/id").asLong()).isEqualTo(stock.unit(ShippedUnit.GRAM));
        assertThat(plain(entry.get("pricePerUnit"))).isEqualTo("0.005");
        assertThat(entry.get("discounted").asBoolean()).isFalse();
        assertThat(entry.get("excluded").asBoolean()).isFalse();
        assertThat(entry.has("note")).isFalse();
        assertThat(stock.master(prices(product) + "/" + id(entry))).isEqualTo(entry);
        assertThat(statistics(product)).isEqualTo("1 0.005 0.005 0.005");
    }

    @Test // FM-PR-2, D44: the content is frozen with ten places, although the stock has four
    void contentOfAnEntry_isMoreExactThanTheStock() throws Exception {
        JsonNode piece = stock.packageUnit();
        JsonNode six = stock.product("stockUnitId", id(pack));
        stock.createMaster("/api/v1/unit-conversions", "productId", id(six), "fromUnitId", id(pack), "toUnitId",
                id(piece), "factor", 6);

        JsonNode entry = stock.purchase("productId", id(six), "amount", 1, "unit", Long.toString(id(piece)), "price",
                1).at("/entries/0");

        assertThat(plain(entry.at("/stockAmount/amount"))).isEqualTo("0.1667");
        assertThat(plain(onlyEntry(six).get("stockAmount"))).isEqualTo("0.1666666667");
        assertThat(plain(onlyEntry(six).get("pricePerUnit"))).isEqualTo("6");
    }

    @Test // FM-PR-2, FM-BK-6: only lines with a price, 0 included; not in a preview; once however often it is sent
    void entries_areMadeOncePerPricedLine() throws Exception {
        Map<String, Object> request = body("lines", List.of(
                body("productId", id(product), "amount", 1, "unit", "g", "price", 2),
                body("productId", id(product), "amount", 1, "unit", "g"),
                body("productId", id(product), "amount", 1, "unit", "g", "price", 0)));

        stock.preview(request);
        assertThat(history(product).get("entries")).isEmpty();

        String key = newKey();
        JsonNode first = stock.expect(stock.post(PURCHASES, request, key, stock.user()), 200);
        assertThat(stock.expect(stock.post(PURCHASES, request, key, stock.user()), 200)).isEqualTo(first);

        JsonNode entries = history(product).get("entries");
        assertThat(entries).hasSize(2);
        assertThat(entries).allSatisfy(next -> {
            assertThat(next.at("/entry/stockTransactionId").asLong()).isEqualTo(transaction(first));
            assertThat(next.at("/entry/date").asString()).isEqualTo(calendar.today().toString());
        });
    }

    @Test // FM-PR-2: without a purchase date the day of the booking counts, that of the installation (Q-NF-5)
    void entryWithoutPurchaseDate_getsTheDayOfTheBooking() throws Exception {
        stock.expect(stock.post(PURCHASES, body("useDefaults", false, "occurredAt", "2026-05-01T22:30:00Z", "lines",
                List.of(body("productId", id(product), "amount", 1, "unit", "g", "price", 1, "locationId",
                        id(stock.location())))), newKey(), stock.user()), 200);

        assertThat(onlyEntry(product).get("date").asString()).isEqualTo("2026-05-02");
    }

    @Test // FM-PR-1, FM-PR-2, D44: what cannot be stored per stock unit cannot stand in the history, but is bought
    void priceThatCannotBeRecorded_doesNotStopThePurchase() throws Exception {
        JsonNode barcode = stock.barcode(product, 400);

        JsonNode bought = stock.purchaseLines(List.of(
                body("productId", id(product), "amount", 1, "unit", "g", "price", 1),
                body("productId", id(product), "productBarcodeId", id(barcode), "amount", 1000000, "unit", "g", "price",
                        0.01),
                body("productId", id(product), "amount", new BigDecimal("0.0001"), "unit", "g", "price", 99999999)));

        assertThat(bought.get("entries")).hasSize(3);
        assertThat(plain(onlyEntry(product).get("packPrice"))).isEqualTo("1");
        assertThat(lastPrice(barcode)).isEqualTo("-");
        reverse(bought);
        assertThat(history(product).get("entries")).isEmpty();
    }

    @Test // FM-PR-8: a dish keeps the price at its stock entry and has no history
    void dish_hasNoPriceEntry() throws Exception {
        JsonNode dish = stock.product("kind", "DISH");

        JsonNode purchase = stock.purchase("productId", id(dish), "amount", 2, "unit", "g", "price", 3);

        assertThat(plain(purchase.at("/entries/0/value"))).isEqualTo("3");
        assertThat(proposal(body("productId", id(dish), "amount", 2, "unit", "g"))).isNull();
        stock.patchMaster(PRODUCTS, body("products", List.of(body("id", id(dish), "version", dish.get("version"),
                "kind", "FOOD"))));
        assertThat(history(dish).get("entries")).as("a dish would only hide an entry").isEmpty();
        reverse(purchase);
    }

    @Test // FM-PR-2, FM-BK-16: found stock has a value, but nobody paid a price for it
    void foundStock_makesNoEntry() throws Exception {
        long reason = keys.findShipped(ShippedKey.INVENTORY_REASON_FOUND).orElseThrow().id();
        Map<String, Object> found = body("keyId", reason, "lines", List.of(body("productId", id(product), "amount",
                1000000, "unit", "g", "price", 0.01)));

        stock.expect(stock.post(CorrectionController.PATH, found, newKey(), stock.user()), 200);

        assertThat(history(product).get("entries")).isEmpty();
    }

    /** FM-BK-3, FM-BK-14, FM-P-4: the price belongs to the purchase, not to the entry whose barcode a merge empties. */
    @Test
    void purchaseWhoseEntryWasMerged_takesItsPriceBackOnceTheMergeIsReversed() throws Exception {
        JsonNode barcode = stock.barcode(product, 400);
        JsonNode other = stock.barcode(product, 500);
        packs(barcode, 1, 2, DAY);
        JsonNode purchase = packs(barcode, 1, 3, LATER);
        JsonNode target = purchase.at("/entries/0");
        Map<String, Object> request = TransitionClient.merge(target, packs(other, 1, 4, LATER).at("/entries/0"));
        request.put("targetEntryId", id(target));
        JsonNode merge = stock.expect(stock.post(TransitionClient.MERGES, request, newKey(), stock.user()), 200);
        assertThat(target.get("productBarcodeId").asLong()).isEqualTo(id(barcode));
        assertThat(merge.at("/entries/0/id").asLong()).isEqualTo(id(target));
        assertThat(merge.at("/entries/0").has("productBarcodeId")).isFalse();
        JsonNode merged = history(product);

        stock.assertProblem(stock.reverse(transaction(purchase)), 422, "REVERSAL_BLOCKED");
        assertThat(history(product)).isEqualTo(merged);
        assertThat(lastPrice(barcode)).isEqualTo("3");

        reverse(merge);
        assertThat(history(product)).as("a merge has no prices of its own").isEqualTo(merged);
        reverse(purchase);
        assertThat(history(product).get("entries")).hasSize(2).noneSatisfy(next ->
                assertThat(next.at("/entry/stockTransactionId").asLong()).isEqualTo(transaction(purchase)));
        assertThat(lastPrice(barcode)).isEqualTo("2");
        assertThat(lastPrice(other)).isEqualTo("4");
    }

    @Test // FM-PR-2, FM-BK-3: history, key figures and last price are as before, also for an excluded entry
    void reversal_removesTheEntries() throws Exception {
        grams(500, 2, DAY);
        JsonNode before = history(product);
        String figures = statistics(product);
        JsonNode purchase = grams(100, 1, LATER);
        assertThat(statistics(product)).isEqualTo("2 0.01 0.004 0.01");

        reverse(purchase);
        assertThat(history(product)).isEqualTo(before);
        assertThat(statistics(product)).isEqualTo(figures);

        JsonNode outlier = grams(1, 99, LATER);
        exclude(product, entryOf(outlier), true);
        assertThat(statistics(product)).isEqualTo(figures);
        reverse(outlier);
        assertThat(history(product)).isEqualTo(before);
    }

    private JsonNode entryOf(JsonNode purchase) throws Exception {
        for (JsonNode next : history(product).get("entries")) {
            if (next.at("/entry/stockTransactionId").asLong() == transaction(purchase)) {
                return next.get("entry");
            }
        }
        throw new AssertionError("The purchase has no price entry");
    }

    private void exclude(JsonNode owner, JsonNode entry, boolean excluded) throws Exception {
        stock.patchMaster(prices(owner) + "/" + id(entry), body("version", entry.get("version"), "excluded",
                excluded));
    }

    @Test // FM-PR-2, FM-BK-3: only the reversal of the purchase itself takes prices away
    void reversalOfAnotherBooking_keepsThePrices() throws Exception {
        JsonNode purchase = grams(500, 2, DAY);
        JsonNode consumed = stock.expect(stock.post(WithdrawalClient.CONSUMPTIONS, body("lines", List.of(body(
                "stockEntryId", id(purchase.at("/entries/0")), "amount", 1, "unit", "g"))), newKey(), stock.user()),
                200);
        JsonNode before = history(product);

        reverse(consumed);

        assertThat(history(product)).isEqualTo(before);
        assertThat(before.get("entries")).hasSize(1);
    }

    @Test // FM-PR-3, FM-PR-4: a purchase is set right by its reversal, but any entry can be excluded
    void entryOfAPurchase_canOnlyBeExcluded() throws Exception {
        grams(500, 2, DAY);
        JsonNode entry = onlyEntry(product);
        String path = prices(product) + "/" + id(entry);

        stock.assertProblem(stock.patchJson(path, body("version", entry.get("version"), "packPrice", 3),
                StockClient.MASTER), 422, "PRICE_NOT_MANUAL");
        stock.assertProblem(mvc.perform(MockMvcRequestBuilders.delete(path)
                .param("version", entry.get("version").asString()).with(StockClient.MASTER)), 422, "PRICE_NOT_MANUAL");
        exclude(product, entry, true);
        assertThat(statistics(product)).isEqualTo("none");
        exclude(product, onlyEntry(product), false);

        assertThat(statistics(product)).isEqualTo("1 0.004 0.004 0.004");
    }

    // --- last price of the barcode (FM-P-4, FM-PR-5) ---------------------------------------------------------------

    @Test // FM-P-4, FM-PR-5: the price of one package, whatever amount of whatever unit was bought
    void lastPriceOfABarcode_isThatOfOnePackage() throws Exception {
        JsonNode barcode = stock.barcode(product, 400);
        assertThat(lastPrice(barcode)).isEqualTo("-");

        packs(barcode, 3, 5.97, DAY);
        assertThat(lastPrice(barcode)).isEqualTo("1.99");

        stock.purchase("productId", id(product), "productBarcodeId", id(barcode), "amount", 1, "unit", "kg", "price",
                5, "purchasedOn", DAY);
        assertThat(lastPrice(barcode)).isEqualTo("2");

        packs(barcode, 1, null, LATER);
        assertThat(lastPrice(barcode)).isEqualTo("2");
    }

    @Test // FM-P-4: a barcode without content stands for one purchase unit; bought by weight nobody knows its package
    void barcodeWithoutContent_standsForOnePurchaseUnit() throws Exception {
        JsonNode barcode = stock.createMaster(PRODUCTS + "/" + id(product) + "/barcodes", "barcode",
                "N-" + newKey(), "lastPrice", 7);
        stock.createMaster("/api/v1/unit-conversions", "productId", id(product), "fromUnitId", id(pack), "toUnitId",
                stock.unit(ShippedUnit.GRAM), "factor", 250);
        packs(barcode, 2, 3, today());
        assertThat(lastPrice(barcode)).isEqualTo("1.5");

        JsonNode weighed = stock.product();
        JsonNode loose = stock.createMaster(PRODUCTS + "/" + id(weighed) + "/barcodes", "barcode", "N-" + newKey(),
                "lastPrice", 7);
        stock.purchase("productId", id(weighed), "productBarcodeId", id(loose), "amount", 2, "unit", "g", "price", 3);
        product = weighed;
        assertThat(lastPrice(loose)).isEqualTo("7");
    }

    @Test // FM-P-4, FM-BK-3: the price of a reversed purchase never stays
    void reversal_takesTheLastPriceOfTheBarcodeBack() throws Exception {
        JsonNode barcode = stock.barcode(product, 400);
        JsonNode first = packs(barcode, 1, 1.99, DAY);
        JsonNode second = packs(barcode, 2, 5, LATER);
        assertThat(lastPrice(barcode)).isEqualTo("2.5");

        reverse(second);
        assertThat(lastPrice(barcode)).isEqualTo("1.99");
        reverse(first);
        assertThat(lastPrice(barcode)).isEqualTo("-");
    }

    @Test // FM-P-4, D44: what was the last price then comes back, not what the changed content would make of it
    void lastPriceTakenBack_isTheOneRecorded() throws Exception {
        JsonNode barcode = stock.barcode(product, 400);
        packs(barcode, 1, 2, DAY);
        JsonNode second = stock.purchase("productId", id(product), "productBarcodeId", id(barcode), "amount", 400,
                "unit", "g", "price", 3, "purchasedOn", LATER);
        changeBarcode(barcode, 800, 3);

        reverse(second);

        assertThat(lastPrice(barcode)).isEqualTo("2");
    }

    /** Another content, and the last price the user leaves or types in. */
    private void changeBarcode(JsonNode barcode, int grams, Object lastPrice) throws Exception {
        String path = PRODUCTS + "/" + id(product) + "/barcodes";
        long version = 0;
        for (JsonNode found : stock.master(path).get("content")) {
            version = id(found) == id(barcode) ? found.get("version").asLong() : version;
        }
        stock.putMaster(path + "/" + id(barcode), body("version", version, "barcode", barcode.get("barcode"),
                "amount", grams, "unitId", stock.unit(ShippedUnit.GRAM), "lastPrice", lastPrice));
    }

    @Test // FM-P-4: a price typed in after the purchase is not what the reversal takes back
    void reversal_keepsALastPriceTypedInSince() throws Exception {
        JsonNode barcode = stock.barcode(product, 400);
        packs(barcode, 1, 1.99, DAY);
        JsonNode second = packs(barcode, 1, 2.49, LATER);
        changeBarcode(barcode, 400, 2.22);

        reverse(second);

        assertThat(lastPrice(barcode)).isEqualTo("2.22");
    }

    @Test // FM-P-4, FM-PR-5: the latest day counts, on the same day the purchase recorded last
    void purchaseEnteredLate_doesNotReplaceANewerLastPrice() throws Exception {
        JsonNode barcode = stock.barcode(product, 400);
        JsonNode newer = packs(barcode, 1, 2, LATER);
        packs(barcode, 1, 1, DAY);
        assertThat(lastPrice(barcode)).isEqualTo("2");
        packs(barcode, 1, 3, LATER);
        assertThat(lastPrice(barcode)).isEqualTo("3");

        reverse(newer);
        assertThat(lastPrice(barcode)).isEqualTo("3");
        changeBarcode(barcode, 400, 3.33);
        packs(barcode, 1, 1, DAY);
        assertThat(lastPrice(barcode)).isEqualTo("3.33");
    }

    @Test // FM-P-4, FM-PR-4: an outlier is no last price of the barcode either
    void excludedEntry_isNotTheLastPriceOfTheBarcode() throws Exception {
        JsonNode barcode = stock.barcode(product, 400);
        packs(barcode, 1, 2, DAY);
        JsonNode typo = packs(barcode, 1, 200, LATER);

        exclude(product, entryOf(typo), true);
        assertThat(lastPrice(barcode)).isEqualTo("2");
        exclude(product, entryOf(typo), false);
        assertThat(lastPrice(barcode)).isEqualTo("200");
        exclude(product, entryOf(typo), true);
        reverse(typo);
        assertThat(lastPrice(barcode)).isEqualTo("2");
    }

    /** The day on which every price of these tests is typed in. */
    private String today() {
        return calendar.today().toString();
    }

    private JsonNode barcodeWithTypedPrice(Object lastPrice) throws Exception {
        JsonNode barcode = stock.barcode(product, 400);
        changeBarcode(barcode, 400, lastPrice);
        return barcode;
    }

    private void reverseTo(JsonNode purchase, JsonNode barcode, String expected) throws Exception {
        reverse(purchase);
        assertThat(lastPrice(barcode)).isEqualTo(expected);
    }

    @Test // FM-P-4, FM-BK-3 (A): the price the barcode was created with
    void reversal_bringsBackThePriceTypedInAtTheCreation() throws Exception {
        JsonNode barcode = stock.createMaster(PRODUCTS + "/" + id(product) + "/barcodes", "barcode",
                "T-" + newKey(), "amount", 400, "unitId", stock.unit(ShippedUnit.GRAM), "lastPrice", 7);
        JsonNode purchase = packs(barcode, 1, 2, today());
        assertThat(lastPrice(barcode)).isEqualTo("2");

        reverseTo(purchase, barcode, "7");
    }

    @Test // FM-P-4, FM-BK-3 (B): not the purchase before the typed price
    void reversal_bringsBackThePriceTypedInBetween() throws Exception {
        JsonNode barcode = stock.barcode(product, 400);
        packs(barcode, 1, 2, today());
        changeBarcode(barcode, 400, 2.5);
        JsonNode purchase = packs(barcode, 1, 3, today());
        assertThat(lastPrice(barcode)).isEqualTo("3");

        reverseTo(purchase, barcode, "2.5");
    }

    @Test // FM-P-4, FM-BK-3, FM-PR-4 (C, D): a typed price that happens to be that of a purchase is not the purchase
    void typedPriceEqualToAPurchase_staysWithoutThePurchase() throws Exception {
        for (boolean reversed : List.of(true, false)) {
            JsonNode barcode = stock.barcode(product, 400);
            JsonNode first = packs(barcode, 1, 2, DAY);
            packs(barcode, 1, 3, LATER);
            changeBarcode(barcode, 400, 2);

            if (reversed) {
                reverseTo(first, barcode, "2");
            } else {
                exclude(product, entryOf(first), true);
                assertThat(lastPrice(barcode)).isEqualTo("2");
                exclude(product, entryOf(first), false);
                assertThat(lastPrice(barcode)).isEqualTo("2");
            }
        }
    }

    @Test // FM-P-4, FM-BK-3: whatever the order of the reversals, only what still counts counts
    void reversalsInAnyOrder_leaveWhatWasTypedIn() throws Exception {
        JsonNode before = barcodeWithTypedPrice(7);
        JsonNode first = packs(before, 1, 2, today());
        JsonNode second = packs(before, 1, 3, today());
        reverseTo(first, before, "3");
        reverseTo(second, before, "7");
        first = packs(before, 1, 2, today());
        second = packs(before, 1, 3, today());
        reverseTo(second, before, "2");
        reverseTo(first, before, "7");

        for (boolean firstGoesFirst : List.of(true, false)) {
            JsonNode between = stock.barcode(product, 400);
            first = packs(between, 1, 2, today());
            changeBarcode(between, 400, 2.5);
            second = packs(between, 1, 3, today());
            reverseTo(firstGoesFirst ? first : second, between, firstGoesFirst ? "3" : "2.5");
            reverseTo(firstGoesFirst ? second : first, between, "2.5");
        }
    }

    @Test // FM-P-4: no price is something that was typed in, too
    void clearedPrice_comesBackAsNone() throws Exception {
        JsonNode barcode = stock.barcode(product, 400);
        packs(barcode, 1, 2, today());
        changeBarcode(barcode, 400, null);

        reverseTo(packs(barcode, 1, 3, today()), barcode, "-");
    }

    @Test // FM-P-4, FM-PR-4: the outlier goes, the typed price comes back, and the entry counts again when included
    void exclusion_bringsBackTheTypedPrice() throws Exception {
        JsonNode barcode = barcodeWithTypedPrice(7);
        JsonNode purchase = packs(barcode, 1, 2, today());

        exclude(product, entryOf(purchase), true);
        assertThat(lastPrice(barcode)).isEqualTo("7");
        exclude(product, entryOf(purchase), false);
        assertThat(lastPrice(barcode)).isEqualTo("2");
    }

    @Test // FM-P-4: who types a price in knows it that day; a purchase of an earlier day is older, whenever recorded
    void purchaseOfAnEarlierDay_doesNotReplaceATypedPrice() throws Exception {
        JsonNode barcode = barcodeWithTypedPrice(7);

        JsonNode late = packs(barcode, 1, 2, calendar.today().minusDays(1).toString());
        assertThat(lastPrice(barcode)).isEqualTo("7");
        reverseTo(late, barcode, "7");
    }

    @Test // FM-P-4, FM-PR-4: a PATCH that excludes nothing changes nothing at the barcode
    void unchangedExclusion_keepsTheTypedPrice() throws Exception {
        JsonNode barcode = stock.barcode(product, 400);
        JsonNode purchase = packs(barcode, 1, 2, today());
        changeBarcode(barcode, 400, 7);

        exclude(product, entryOf(purchase), false);

        assertThat(lastPrice(barcode)).isEqualTo("7");
    }

    @Test // FM-P-4, FM-PR-1: 1 kg for 0.01 is a price, but its thousandth part is none
    void priceOfOnePackageThatRoundsToZero_isNoLastPrice() throws Exception {
        product = stock.product("stockUnitId", stock.unit(ShippedUnit.KILOGRAM));
        JsonNode sachet = stock.barcode(product, 1);
        changeBarcode(sachet, 1, 7);

        stock.purchase("productId", id(product), "productBarcodeId", id(sachet), "amount", 1, "unit", "kg", "price",
                0.01);

        assertThat(plain(onlyEntry(product).get("pricePerUnit"))).isEqualTo("0.01");
        assertThat(lastPrice(sachet)).isEqualTo("7");
    }

    @Test // FM-P-4, FM-PR-5: on purpose, a form opened before the purchase must not put the old price back unseen
    void purchaseWithAPrice_raisesTheVersionOfItsBarcode() throws Exception {
        JsonNode barcode = stock.barcode(product, 400);
        packs(barcode, 1, null, today());
        packs(barcode, 1, 2, today());

        stock.assertProblem(mvc.perform(MockMvcRequestBuilders.put(PRODUCTS + "/" + id(product) + "/barcodes/"
                + id(barcode)).with(StockClient.MASTER).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(body("version", barcode.get("version"), "barcode",
                        barcode.get("barcode"))))), 409, "CONCURRENT_MODIFICATION");
        assertThat(stock.master(PRODUCTS + "/" + id(product) + "/barcodes").at("/content/0/version").asLong())
                .isEqualTo(barcode.get("version").asLong() + 1);
    }

    @Test // FM-PR-8, FM-BK-3: the entry stays without its barcode, and the reversal does not miss it
    void barcodeDeletedMeanwhile_doesNotStopTheReversal() throws Exception {
        JsonNode barcode = stock.barcode(product, 400);
        JsonNode purchase = packs(barcode, 1, 2, DAY);
        stock.expect(mvc.perform(MockMvcRequestBuilders.delete(PRODUCTS + "/" + id(product) + "/barcodes/"
                + id(barcode)).param("version", "1").with(StockClient.MASTER)), 204);
        assertThat(onlyEntry(product).has("barcode")).isFalse();

        reverse(purchase);

        assertThat(history(product).get("entries")).isEmpty();
    }

    // --- proposals (FM-PR-5, FM-BK-7) --------------------------------------------------------------------------------

    private JsonNode previewLine(Map<String, Object> line) throws Exception {
        return stock.preview(body("lines", List.of(line))).at("/preview/lines/0");
    }

    private JsonNode proposal(Map<String, Object> line) throws Exception {
        return previewLine(line).get("priceProposal");
    }

    @Test // FM-PR-5: the store of the line, else any store; nothing without a price
    void proposal_prefersTheStoreOfTheLine() throws Exception {
        JsonNode here = stock.store();
        JsonNode there = stock.store();
        Map<String, Object> line = body("productId", id(product), "amount", 250, "unit", "g", "storeId", id(here));
        assertThat(proposal(line)).isNull();

        stock.purchase("productId", id(product), "amount", 500, "unit", "g", "price", 3, "storeId", id(there),
                "purchasedOn", LATER);
        JsonNode elsewhere = proposal(line);
        assertThat(plain(elsewhere.get("price"))).isEqualTo("1.5");
        assertThat(elsewhere.get("date").asString()).isEqualTo(LATER);
        assertThat(elsewhere.at("/store/id").asLong()).isEqualTo(id(there));

        stock.purchase("productId", id(product), "amount", 500, "unit", "g", "price", 2, "storeId", id(here),
                "purchasedOn", DAY);
        JsonNode atStore = proposal(line);
        assertThat(plain(atStore.get("price"))).isEqualTo("1");
        assertThat(atStore.get("date").asString()).isEqualTo(DAY);
        assertThat(atStore.at("/store/id").asLong()).isEqualTo(id(here));
        line.remove("storeId");
        assertThat(plain(proposal(line).get("price"))).isEqualTo("1.5");
    }

    @Test // FM-PR-5, D44: 1.29 for 500 g is 0.0026 per g, which would make 2.60 of a kilogram
    void proposal_isNotCalculatedFromARoundedPrice() throws Exception {
        grams(500, 1.29, DAY);

        assertThat(plain(proposal(body("productId", id(product), "amount", 1, "unit", "kg")).get("price")))
                .isEqualTo("2.58");
    }

    @Test // FM-PR-5: nor from an amount rounded for the stock (0.1667 of a pack would cost 1.0002)
    void proposal_isNotCalculatedFromARoundedAmount() throws Exception {
        JsonNode piece = stock.packageUnit();
        JsonNode six = stock.product("stockUnitId", id(pack));
        stock.createMaster("/api/v1/unit-conversions", "productId", id(six), "fromUnitId", id(pack), "toUnitId",
                id(piece), "factor", 6);
        stock.purchase("productId", id(six), "amount", 1, "unit", Long.toString(id(pack)), "price", 6);

        assertThat(plain(proposal(body("productId", id(six), "amount", 1, "unit", Long.toString(id(piece))))
                .get("price"))).isEqualTo("1");
    }

    @Test // FM-PR-5, FM-P-4: whole packages cost what this package cost; the store of the line goes before
    void proposalForWholePackages_isTheLastPriceOfTheBarcode() throws Exception {
        JsonNode store = stock.store();
        JsonNode barcode = stock.barcode(product, 400);
        packs(barcode, 1, 2, DAY);
        grams(400, 3, LATER);
        Map<String, Object> line = body("productId", id(product), "productBarcodeId", id(barcode), "amount", 3,
                "storeId", id(store));

        JsonNode ofBarcode = proposal(line);
        assertThat(plain(ofBarcode.get("price"))).isEqualTo("6");
        assertThat(ofBarcode.has("date")).isFalse();
        assertThat(ofBarcode.has("store")).isFalse();
        line.putAll(body("amount", 0.5));
        assertThat(plain(proposal(line).get("price"))).isEqualTo("1.5");
        line.putAll(body("amount", 800, "unit", "g"));
        assertThat(plain(proposal(line).get("price"))).isEqualTo("4");

        stock.purchase("productId", id(product), "amount", 400, "unit", "g", "price", 1, "storeId", id(store));
        assertThat(plain(proposal(line).get("price"))).isEqualTo("2");
    }

    @Test // FM-PR-5: a large package bought later at the same store has a lower price per gram, but is another package
    void proposal_prefersThePriceOfTheBarcodeAtTheStore() throws Exception {
        JsonNode store = stock.store();
        JsonNode small = stock.barcode(product, 500);
        JsonNode large = stock.barcode(product, 2000);
        buyAt(store, small, 1.99, DAY);
        buyAt(store, large, 4.99, LATER);
        Map<String, Object> line = body("productId", id(product), "productBarcodeId", id(small), "amount", 1,
                "storeId", id(store));

        JsonNode proposed = proposal(line);
        assertThat(plain(proposed.get("price"))).isEqualTo("1.99");
        assertThat(proposed.get("date").asString()).isEqualTo(DAY);
        assertThat(proposed.at("/store/id").asLong()).isEqualTo(id(store));
        line.putAll(body("amount", 250, "unit", "g"));
        assertThat(plain(proposal(line).get("price"))).as("not only whole packages").isEqualTo("0.995");
        line.remove("productBarcodeId");
        assertThat(plain(proposal(line).get("price"))).as("without a barcode").isEqualTo("0.6238");
    }

    private JsonNode buyAt(JsonNode store, JsonNode barcode, Object price, String day) throws Exception {
        return stock.purchase("productId", id(product), "productBarcodeId", id(barcode), "amount", 1, "price", price,
                "purchasedOn", day, "storeId", id(store));
    }

    @Test // FM-PR-5, FM-PR-4: barcode at the store, product at the store, last price of the barcode, product anywhere
    void proposal_goesDownTheOrder() throws Exception {
        JsonNode store = stock.store();
        JsonNode other = stock.store();
        JsonNode barcode = stock.barcode(product, 400);
        JsonNode rival = stock.barcode(product, 400);
        Map<String, Object> line = body("productId", id(product), "productBarcodeId", id(barcode), "amount", 1,
                "storeId", id(store));
        buyAt(other, rival, 4, LATER);
        assertThat(plain(proposal(line).get("price"))).isEqualTo("4");
        JsonNode elsewhere = buyAt(other, barcode, 3, DAY);
        assertThat(plain(proposal(line).get("price"))).isEqualTo("3");
        assertThat(proposal(line).has("store")).isFalse();
        buyAt(store, rival, 2, DAY);
        assertThat(plain(proposal(line).get("price"))).isEqualTo("2");
        JsonNode here = buyAt(store, barcode, 1, "2026-01-01");
        JsonNode outlier = buyAt(store, barcode, 99, "2026-01-01");
        assertThat(plain(proposal(line).get("price"))).isEqualTo("99");

        exclude(product, entryOf(outlier), true);
        assertThat(plain(proposal(line).get("price"))).isEqualTo("1");
        reverse(here);
        assertThat(plain(proposal(line).get("price"))).isEqualTo("2");
        line.put("storeId", id(stock.store()));
        assertThat(plain(proposal(line).get("price"))).isEqualTo("3");
        reverse(elsewhere);
        assertThat(plain(proposal(line).get("price"))).isEqualTo("4");
    }

    @Test // FM-PR-5, D44 (d): the last price is about packages of the product, the line about one twice as large
    void proposalForALargerPackage_countsWhatItHolds() throws Exception {
        JsonNode canned = stock.product("stockUnitId", id(pack));
        stock.createMaster("/api/v1/unit-conversions", "productId", id(canned), "fromUnitId", id(pack), "toUnitId",
                stock.unit(ShippedUnit.GRAM), "factor", 500);
        stock.purchase("productId", id(canned), "amount", 1, "unit", Long.toString(id(pack)), "price", 1.29);
        JsonNode large = stock.barcode(canned, 1000);

        assertThat(plain(proposal(body("productId", id(canned), "productBarcodeId", id(large), "amount", 1))
                .get("price"))).isEqualTo("2.58");
        assertThat(plain(proposal(body("productId", id(canned), "productBarcodeId", id(large), "amount", 1000, "unit",
                "g")).get("price"))).isEqualTo("2.58");
    }

    @Test // FM-U-3: where only the barcode knows its content, its packages are those of the price
    void proposalWithoutAConversionOfTheProduct_usesTheBarcode() throws Exception {
        JsonNode canned = stock.product("stockUnitId", id(pack));
        JsonNode can = stock.barcode(canned, 400);
        stock.purchase("productId", id(canned), "amount", 1, "unit", Long.toString(id(pack)), "price", 2);

        assertThat(plain(proposal(body("productId", id(canned), "productBarcodeId", id(can), "amount", 600, "unit",
                "g")).get("price"))).isEqualTo("3");
    }

    @Test // FM-BK-7: a proposal is shown beside the line and never booked by itself
    void proposal_isNotBooked() throws Exception {
        grams(500, 2, DAY);
        Map<String, Object> line = body("productId", id(product), "amount", 500, "unit", "g");

        JsonNode shown = previewLine(line);
        assertThat(shown.has("price")).isFalse();
        assertThat(shown.has("pricePerUnit")).isFalse();
        assertThat(plain(shown.at("/priceProposal/price"))).isEqualTo("2");
        assertThat(plain(shown.at("/proposedPricePerUnit"))).isEqualTo("0.004");
        JsonNode inKilograms = previewLine(body("productId", id(product), "amount", new BigDecimal("0.25"), "unit",
                "kg"));
        assertThat(plain(inKilograms.at("/priceProposal/price"))).isEqualTo("1");
        assertThat(plain(inKilograms.get("proposedPricePerUnit"))).as("of one gram, the stock unit").isEqualTo("0.004");
        assertThat(stock.purchaseLines(List.of(line)).at("/entries/0").has("value")).isFalse();
        assertThat(history(product).get("entries")).hasSize(1);

        line.put("price", 5);
        assertThat(previewLine(line).has("priceProposal")).isFalse();
        assertThat(decimal(previewLine(line).get("price"))).isEqualByComparingTo(new BigDecimal(5));
        line.remove("price");
        line.remove("amount");
        assertThat(previewLine(line).has("priceProposal")).isFalse();
        assertThat(stock.preview(body("useDefaults", false, "lines", List.of(body("productId", id(product), "amount",
                500, "unit", "g")))).at("/preview/lines/0").has("priceProposal")).isFalse();
    }

    @Test // FM-PR-5, FM-PR-4: excluded prices propose nothing, nor does a price too large to be entered
    void proposal_ignoresOutliersAndImpossiblePrices() throws Exception {
        grams(1, 9999, DAY);
        assertThat(proposal(body("productId", id(product), "amount", 1000000, "unit", "g"))).isNull();
        assertThat(proposal(body("productId", id(product), "amount", 2, "unit", "g"))).isNotNull();

        exclude(product, onlyEntry(product), true);
        assertThat(proposal(body("productId", id(product), "amount", 2, "unit", "g"))).isNull();
    }
}
