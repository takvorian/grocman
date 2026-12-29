package de.tiktak.grocman.stock.api;

import static de.tiktak.grocman.stock.api.StockClient.PRODUCTS;
import static de.tiktak.grocman.stock.api.StockClient.body;
import static de.tiktak.grocman.stock.api.StockClient.decimal;
import static de.tiktak.grocman.stock.api.StockClient.id;
import static de.tiktak.grocman.stock.api.StockClient.newKey;
import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.key.domain.BookingKeyService;
import de.tiktak.grocman.key.domain.ShippedKey;
import de.tiktak.grocman.masterdata.domain.ShippedUnit;
import de.tiktak.grocman.masterdata.domain.UnitService;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.MutableClock;
import de.tiktak.grocman.testsupport.MutableClockConfiguration;
import de.tiktak.grocman.testsupport.TestUsers;
import jakarta.persistence.EntityManagerFactory;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The key figures of a product (W04.2). */
@IntegrationTest
@Import(MutableClockConfiguration.class)
class ProductFiguresIT {

    private static final String FIGURES = "/api/v1/stock/products/";
    /** 00:30 on 16 June in Berlin; in UTC it is still 15 June. */
    private static final Instant NOW = Instant.parse("2026-06-15T22:30:00Z");
    private static final String TODAY = "2026-06-16";
    private static final String FIRST_DAY = "2026-05-18";
    /** The first moment of {@link #FIRST_DAY} in Berlin. */
    private static final String FIRST_MOMENT = "2026-05-17T22:00:00Z";
    private static final String LAST_MOMENT_BEFORE = "2026-05-17T21:59:59Z";
    private static final String IN_JUNE = "2026-06-10T10:00:00Z";
    private static final int FEW = 1;
    private static final int MANY = 6;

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
    private MutableClock clock;
    @Autowired
    private EntityManagerFactory entityManagerFactory;

    private StockClient stock;

    @BeforeEach
    void setUp() {
        clock.advance(Duration.between(clock.instant(), NOW));
        stock = new StockClient(mvc, json, units, users);
    }

    private RequestPostProcessor reader() {
        return stock.userWith(Permission.STOCK_READ, Permission.MASTERDATA_READ);
    }

    private JsonNode figures(JsonNode product) throws Exception {
        return stock.expect(stock.getAs(FIGURES + id(product), reader()), 200);
    }

    private static void assertNumber(JsonNode number, String expected) {
        assertThat(decimal(number)).isEqualByComparingTo(expected);
    }

    private JsonNode buy(String occurredAt, Object... line) throws Exception {
        return stock.expect(stock.post(StockClient.PURCHASES, body("occurredAt", occurredAt, "lines",
                List.of(body(line))), newKey(), stock.user()), 200);
    }

    private long use(String path, String occurredAt, ShippedKey reason, Object... line) throws Exception {
        Map<String, Object> request = body("occurredAt", occurredAt, "lines", List.of(body(line)));
        if (reason != null) {
            request.put("keyId", keys.findShipped(reason).orElseThrow().id());
        }
        return id(stock.expect(stock.post(path, request, newKey(), stock.user()), 200).get("transaction"));
    }

    private long consume(String occurredAt, Object... line) throws Exception {
        return use("/api/v1/stock/consumptions", occurredAt, null, line);
    }

    private void spoil(String occurredAt, Object... line) throws Exception {
        use("/api/v1/stock/spoilages", occurredAt, ShippedKey.SPOILAGE_REASON_MOULD, line);
    }

    private void changeUnits(JsonNode product, long stockUnitId, Long purchaseUnitId) throws Exception {
        Map<String, Object> change = body("id", id(product), "version", stock.master(PRODUCTS + "/" + id(product))
                .get("version"), "stockUnitId", stockUnitId);
        if (purchaseUnitId != null) {
            change.put("purchaseUnitId", purchaseUnitId);
        }
        stock.patchMaster(PRODUCTS, body("products", List.of(change)));
    }

    // --- stock ---------------------------------------------------------------------------------------------------

    @Test // W04.2, FM-ST-5, FM-U-8: as in the row of the overview, with the second unit; child products stand apart
    void stock_isThatOfTheOverview() throws Exception {
        JsonNode pack = stock.packageUnit();
        JsonNode product = stock.product("purchaseUnitId", id(pack), "consumeUnitId", stock.unit(ShippedUnit.KILOGRAM));
        JsonNode child = stock.product("parentProductId", id(product));
        JsonNode state = stock.state();
        TransitionClient transitions = new TransitionClient(new DivisionClient(mvc, json, units, users));
        JsonNode transition = transitions.transition(product, "toStateId", id(state));
        JsonNode barcode = stock.barcode(product, 500);
        long entry = id(buy(IN_JUNE, "productId", id(product), "amount", 3, "unit", pack.get("abbreviation"),
                "productBarcodeId", id(barcode)).at("/entries/0"));
        stock.entryOf(child, 70, 1);
        stock.expect(stock.post("/api/v1/stock/state-changes", body("lines", List.of(body("stockEntryId",
                entry, "actionId", TransitionClient.actionOf(transition), "amount", 1, "unit",
                pack.get("abbreviation")))), newKey(), stock.user()), 200);

        JsonNode shown = figures(product).get("stock");

        JsonNode row = stock.expect(stock.getAs("/api/v1/stock?productId=" + id(product), stock.user()), 200)
                .at("/content/0");
        assertNumber(shown.at("/stockAmount/amount"), "1500");
        assertNumber(shown.at("/stockAmount/second/amount"), "3");
        assertThat(shown.at("/stockAmount/second/unit/kind").asString()).isEqualTo("PACKAGE");
        assertThat(shown.get("stockAmount")).isEqualTo(row.get("totalAmount"));
        assertThat(shown.get("amountsByState")).hasSize(2).isEqualTo(row.get("amountsByState"));
        assertThat(shown.at("/amountsByState/0").has("state")).as("fresh first").isFalse();
        assertThat(shown.at("/amountsByState/1/state/id").asLong()).isEqualTo(id(state));
        assertNumber(shown.at("/amountsByState/1/stockAmount/amount"), "500");
    }

    @Test // W04.2: what is not known is absent; nothing in stock and nothing used up are a true 0
    void productWithoutAnything_hasNoGuessedFigure() throws Exception {
        JsonNode product = stock.product();

        JsonNode shown = figures(product);

        assertThat(shown.at("/product/id").asLong()).isEqualTo(id(product));
        assertNumber(shown.at("/stock/stockAmount/amount"), "0");
        assertThat(shown.at("/stock/amountsByState")).isEmpty();
        assertThat(shown.at("/averagePrice").has("price")).isFalse();
        assertThat(shown.at("/averagePrice/count").asInt()).isZero();
        assertThat(shown.at("/averagePrice/notComparable").asInt()).isZero();
        assertThat(shown.has("lastPurchase")).isFalse();
        assertNumber(shown.at("/usage/consumption/amount/amount"), "0");
        assertThat(shown.at("/usage/consumption/notConverted")).isEmpty();
        stock.assertProblem(stock.getAs(FIGURES + Long.MAX_VALUE, reader()), 404, "NOT_FOUND");
    }

    @Test // W04.1, W04.2, FM-S-7: how many entries, what is opened and what it is worth, as far as that is known
    void stockFigures_countOpenEntriesAndTheirValue() throws Exception {
        JsonNode product = stock.product("consumeUnitId", stock.unit(ShippedUnit.KILOGRAM));
        JsonNode nothing = figures(product).get("stockFigures");
        assertThat(nothing.get("entries").asInt()).isZero();
        assertNumber(nothing.at("/openedAmount/amount"), "0");
        assertNumber(nothing.get("value"), "0");

        buy(IN_JUNE, "productId", id(product), "amount", 10, "unit", "g", "opened", true);
        JsonNode unpriced = figures(product).get("stockFigures");
        assertThat(unpriced.has("value")).as("no price is known of any of it").isFalse();
        assertThat(unpriced.get("entriesWithoutPrice").asLong()).isEqualTo(1);

        buy(IN_JUNE, "productId", id(product), "amount", 1000, "unit", "g", "price", 2);
        buy(IN_JUNE, "productId", id(product), "amount", 500, "unit", "g", "price", 2, "opened", true);
        JsonNode usedUp = buy(IN_JUNE, "productId", id(product), "amount", 7, "unit", "g", "price", 0);
        consume(IN_JUNE, "stockEntryId", id(usedUp.at("/entries/0")));

        JsonNode shown = figures(product).get("stockFigures");
        assertThat(shown.get("entries").asInt()).as("without the one used up").isEqualTo(3);
        assertNumber(shown.at("/openedAmount/amount"), "510");
        assertNumber(shown.at("/openedAmount/second/amount"), "0.51");
        JsonNode totals = stock.expect(stock.getAs("/api/v1/stock?productId=" + id(product), stock.user()), 200)
                .get("totals");
        for (String same : List.of("entries", "value", "entriesAtLastPrice", "entriesWithoutPrice")) {
            assertThat(decimal(shown.get(same))).as(same).isEqualByComparingTo(decimal(totals.get(same)));
        }
        assertThat(shown.get("entriesAtLastPrice").asLong()).isEqualTo(1);
    }

    // --- average price -------------------------------------------------------------------------------------------

    @Test // W04.2, FM-PR-4, FM-PR-6: the mean of the price history over its default period, calculated unrounded
    void averagePrice_isTheMeanOfThePriceHistory() throws Exception {
        JsonNode product = stock.product();
        stock.purchase("productId", id(product), "amount", 1000, "unit", "g", "price", 1);
        stock.purchase("productId", id(product), "amount", 1000, "unit", "g", "price", 2.01);
        stock.purchase("productId", id(product), "amount", 500, "unit", "g");
        String prices = PRODUCTS + "/" + id(product) + "/prices";
        stock.createMaster(prices, "date", "2020-01-01", "packPrice", 99, "packAmount", 1, "packUnitId",
                stock.unit(ShippedUnit.GRAM)); // before the period
        JsonNode outlier = stock.createMaster(prices, "date", "2026-06-01", "packPrice", 99, "packAmount", 1,
                "packUnitId", stock.unit(ShippedUnit.GRAM));
        stock.patchMaster(prices + "/" + id(outlier), body("excluded", true, "version", outlier.get("version")));

        JsonNode average = figures(product).get("averagePrice");

        assertNumber(average.get("price"), "0.0015"); // 0.001505
        assertThat(average.get("count").asInt()).isEqualTo(2);
        assertThat(average.at("/unit/abbreviation").asString()).isEqualTo("g");
        assertThat(average.get("to").asString()).isEqualTo(TODAY);
        JsonNode history = stock.master(prices);
        assertThat(average.get("from")).isEqualTo(history.get("from"));
        assertThat(average.get("price")).isEqualTo(history.at("/statistics/mean"));
    }

    @Test // W04.2, D46, D73: "0.0015 per gram" cannot be read; the mean per kilogram is calculated anew, not from it
    void smallPrices_areReadPerThousand() throws Exception {
        JsonNode product = stock.product();
        stock.purchase("productId", id(product), "amount", 1000, "unit", "g", "price", 1);
        stock.purchase("productId", id(product), "amount", 1000, "unit", "g", "price", 2.01);
        stock.purchase("productId", id(product), "amount", 100_000, "unit", "g", "price", 1); // 0.00001 per g

        JsonNode average = figures(product).get("averagePrice");

        JsonNode readable = average.get("readable");
        assertThat(readable.at("/unit/abbreviation").asString()).isEqualTo("kg");
        JsonNode history = stock.master(PRODUCTS + "/" + id(product) + "/prices?unit=kg");
        assertThat(readable.get("price")).isEqualTo(history.at("/statistics/mean"));
        assertThat(readable.get("count")).isEqualTo(history.at("/statistics/count"));
    }

    @Test // W04.2, D46: from 0.10 on, and for units that are no measure, the price stays in the stock unit
    void otherPrices_stayInTheStockUnit() throws Exception {
        JsonNode dear = stock.product();
        stock.purchase("productId", id(dear), "amount", 10, "unit", "g", "price", 1);
        JsonNode packs = stock.product("stockUnitId", id(stock.packageUnit()));
        stock.purchase("productId", id(packs), "amount", 100, "price", 1);

        for (JsonNode product : List.of(dear, packs)) {
            JsonNode average = figures(product).get("averagePrice");
            assertThat(average.at("/readable/unit")).isEqualTo(average.get("unit"));
            assertThat(average.at("/readable/price")).isEqualTo(average.get("price"));
        }
        assertThat(figures(stock.product()).get("averagePrice").has("readable")).as("no price").isFalse();
    }

    @Test // W04.2, D63: the average follows from the price history, which a reader of the stock alone does not see
    void permissions_decideWhatIsShown() throws Exception {
        JsonNode product = stock.product();
        stock.entryOf(product, 100, 1);
        String path = FIGURES + id(product);

        JsonNode stockOnly = stock.expect(stock.getAs(path, stock.userWith(Permission.STOCK_READ)), 200);

        assertThat(stockOnly.has("averagePrice")).isFalse();
        assertNumber(stockOnly.at("/lastPurchase/price"), "1");
        assertNumber(stockOnly.at("/stock/stockAmount/amount"), "100");
        stock.assertProblem(stock.getAs(path, stock.userWith(Permission.MASTERDATA_READ)), 403, "FORBIDDEN");
    }

    // --- last purchase -------------------------------------------------------------------------------------------

    @Test // W04.2: by the day of purchase, not of the booking; all its lines together; a reversed one is none
    void lastPurchase_isTheOneOfTheLatestDay() throws Exception {
        JsonNode product = stock.product();
        JsonNode store = stock.store();
        long shop = id(store);
        JsonNode latest = stock.purchaseLines(List.of(
                body("productId", id(product), "amount", 300, "unit", "g", "price", 1, "storeId", shop,
                        "purchasedOn", "2026-06-12"),
                body("productId", id(product), "amount", 0.2, "unit", "kg", "price", 0.99, "storeId", shop,
                        "purchasedOn", "2026-06-12", "dueDate", "2026-12-24"),
                body("productId", id(product), "amount", 5, "unit", "g", "purchasedOn", "2026-06-12"),
                body("productId", id(stock.product()), "amount", 7, "unit", "g", "storeId", shop, "purchasedOn",
                        "2026-06-12")));
        stock.reverse(id(latest.get("transaction"))); // the same once more: only the second one counts
        latest = stock.purchaseLines(List.of(
                body("productId", id(product), "amount", 5, "unit", "g", "purchasedOn", "2026-06-12"),
                body("productId", id(product), "amount", 300, "unit", "g", "price", 1, "storeId", shop,
                        "purchasedOn", "2026-06-12"),
                body("productId", id(product), "amount", 0.2, "unit", "kg", "price", 0.99, "storeId", shop,
                        "purchasedOn", "2026-06-12", "dueDate", "2026-12-24")));
        stock.purchase("productId", id(product), "amount", 50, "unit", "g", "purchasedOn", "2026-06-11");
        JsonNode undone = stock.purchase("productId", id(product), "amount", 60, "unit", "g");
        stock.expect(stock.reverse(id(undone.get("transaction"))), 200);

        JsonNode last = figures(product).get("lastPurchase");

        assertThat(last.get("transactionId").asLong()).isEqualTo(id(latest.get("transaction")));
        assertThat(last.get("date").asString()).isEqualTo("2026-06-12");
        assertThat(last.at("/store/name")).isEqualTo(store.get("name"));
        assertNumber(last.at("/amount/amount"), "500");
        assertThat(last.at("/amount/unit/abbreviation").asString()).isEqualTo("g");
        assertNumber(last.get("price"), "1.99");
    }

    /** A purchase whose lines have only the days they name. */
    private long buyWithoutProposals(String occurredAt, JsonNode product, Object... amountPriceDay) throws Exception {
        List<Object> lines = new ArrayList<>();
        long location = id(stock.location());
        for (int index = 0; index < amountPriceDay.length; index += 3) {
            Map<String, Object> line = body("productId", id(product), "unit", "g", "locationId", location,
                    "amount", amountPriceDay[index], "price", amountPriceDay[index + 1]);
            if (amountPriceDay[index + 2] != null) {
                line.put("purchasedOn", amountPriceDay[index + 2]);
            }
            lines.add(line);
        }
        return id(stock.expect(stock.post(StockClient.PURCHASES, body("useDefaults", false, "occurredAt", occurredAt,
                "lines", lines), newKey(), stock.user()), 200).get("transaction"));
    }

    private void assertLastPurchase(JsonNode product, long transaction, String day, String amount) throws Exception {
        JsonNode last = figures(product).get("lastPurchase");
        assertThat(last.get("transactionId").asLong()).isEqualTo(transaction);
        assertThat(last.get("date").asString()).isEqualTo(day);
        assertNumber(last.at("/amount/amount"), amount);
    }

    @Test // W04.2: a line that leaves its day out was bought on that of the booking, like the line that names it
    void lastPurchase_hasTheLinesWithAndWithoutTheirDay() throws Exception {
        JsonNode product = stock.product();

        long bought = buyWithoutProposals("2026-06-10T22:30:00Z", product, 10, 1, null, 20, 2, "2026-06-11",
                40, 4, "2026-06-10");

        assertLastPurchase(product, bought, "2026-06-11", "30");
        assertNumber(figures(product).at("/lastPurchase/price"), "3");
    }

    @Test // W04.2: of one day in Berlin the purchase recorded last, whichever of them name their day
    void lastPurchase_ofOneDayIsTheOneRecordedLast() throws Exception {
        JsonNode product = stock.product();
        buyWithoutProposals("2026-06-10T18:00:00Z", product, 1, 1, null);
        long earlierHour = buyWithoutProposals("2026-06-09T22:30:00Z", product, 2, 1, null);
        assertLastPurchase(product, earlierHour, "2026-06-10", "2");

        long withDay = buyWithoutProposals(IN_JUNE, product, 3, 1, "2026-06-10");
        assertLastPurchase(product, withDay, "2026-06-10", "3");

        long withoutDay = buyWithoutProposals("2026-06-10T06:00:00Z", product, 4, 1, null);
        assertLastPurchase(product, withoutDay, "2026-06-10", "4");

        buyWithoutProposals("2026-06-09T21:59:59Z", product, 5, 1, null);
        assertLastPurchase(product, withoutDay, "2026-06-10", "4");
    }

    @Test // W04.2, FM-BK-3: a reversed purchase that left its day out is none either
    void lastPurchase_isNoReversedOneWithoutDay() throws Exception {
        JsonNode product = stock.product();
        long kept = buyWithoutProposals(IN_JUNE, product, 1, 1, null);
        for (String moment : List.of(IN_JUNE, "2026-06-12T10:00:00Z")) {
            stock.expect(stock.reverse(buyWithoutProposals(moment, product, 2, 1, null)), 200);
        }

        assertLastPurchase(product, kept, "2026-06-10", "1");
        stock.expect(stock.reverse(kept), 200);
        assertThat(figures(product).has("lastPurchase")).isFalse();
    }

    @Test // W04.2: a purchase without price or store is one too, and one without a day has that of its booking
    void lastPurchase_mayLackPriceStoreAndDay() throws Exception {
        JsonNode product = stock.product();
        stock.purchase("productId", id(product), "amount", 50, "unit", "g", "price", 1, "purchasedOn", "2026-06-12");
        stock.expect(stock.post(StockClient.PURCHASES, body("useDefaults", false, "occurredAt",
                "2026-06-13T22:30:00Z", "lines", List.of(body("productId", id(product), "amount", 10, "unit", "g",
                        "price", 1, "locationId", id(stock.location())), body("productId", id(product), "amount", 20,
                        "unit", "g", "locationId", id(stock.location())))), newKey(), stock.user()), 200);

        JsonNode last = figures(product).get("lastPurchase");

        assertThat(last.get("date").asString()).as("the day in Berlin").isEqualTo("2026-06-14");
        assertThat(last.has("store")).isFalse();
        assertNumber(last.at("/amount/amount"), "30");
        assertThat(last.has("price")).as("not known of all of it").isFalse();

        stock.purchase("productId", id(product), "amount", 5, "unit", "g", "purchasedOn", "2026-06-15");
        assertThat(figures(product).at("/lastPurchase/date").asString()).isEqualTo("2026-06-15");
    }

    // --- usage ---------------------------------------------------------------------------------------------------

    @Test // W04.2, FM-BK-18, Q-NF-5: today and the 29 days before, in Berlin; spoilage beside it, reversed ones nowhere
    void usage_isThatOfTheLast30Days() throws Exception {
        JsonNode product = stock.product();
        long entry = id(buy("2026-05-01T10:00:00Z", "productId", id(product), "amount", 1000, "unit", "g")
                .at("/entries/0"));
        consume(LAST_MOMENT_BEFORE, "productId", id(product), "amount", 100, "unit", "g");
        consume(FIRST_MOMENT, "productId", id(product), "amount", 10, "unit", "g");
        consume(NOW.toString(), "productId", id(product), "amount", 0.0025, "unit", "kg");
        spoil(IN_JUNE, "stockEntryId", entry, "amount", 7, "unit", "g");
        long undone = consume(IN_JUNE, "productId", id(product), "amount", 50, "unit", "g");
        stock.expect(stock.reverse(undone), 200);

        JsonNode usage = figures(product).get("usage");

        assertThat(usage.get("from").asString()).isEqualTo(FIRST_DAY);
        assertThat(usage.get("to").asString()).isEqualTo(TODAY);
        assertNumber(usage.at("/consumption/amount/amount"), "12.5");
        assertThat(usage.at("/consumption/amount/unit")).isEqualTo(product.get("stockUnit"));
        assertThat(usage.at("/consumption/notConverted")).isEmpty();
        assertNumber(usage.at("/spoilage/amount/amount"), "7");
    }

    @Test // W04.2, FM-U-6: bookings in an earlier stock unit are converted, each package with its own content
    void usageInAnEarlierUnit_isConvertedByItsPackage() throws Exception {
        JsonNode pack = stock.packageUnit();
        JsonNode product = stock.product("stockUnitId", id(pack));
        for (int grams : List.of(100, 250)) {
            long entry = id(buy(IN_JUNE, "productId", id(product), "amount", 10, "unit", pack.get("abbreviation"),
                    "productBarcodeId", id(stock.barcode(product, grams)), "purchasedOn", "2026-06-10")
                    .at("/entries/0"));
            consume(IN_JUNE, "stockEntryId", entry, "amount", 2, "unit", pack.get("abbreviation"));
        }

        changeUnits(product, stock.unit(ShippedUnit.GRAM), id(pack));
        consume(IN_JUNE, "productId", id(product), "amount", 1, "unit", "g");

        JsonNode shown = figures(product);
        assertNumber(shown.at("/stock/stockAmount/amount"), "2799");
        assertNumber(shown.at("/usage/consumption/amount/amount"), "701");
        assertThat(shown.at("/usage/consumption/amount/unit/abbreviation").asString()).isEqualTo("g");
        assertThat(shown.at("/usage/consumption/notConverted")).isEmpty();
        assertThat(shown.at("/lastPurchase/amount/unit/id").asLong()).as("as it was booked").isEqualTo(id(pack));
        assertNumber(shown.at("/lastPurchase/amount/amount"), "10");
    }

    @Test // W04.2, FM-U-6: 0 means that nothing was booked; what would be rounded to 0 stands apart in its own unit
    void usageTooSmallForTheUnit_standsApart() throws Exception {
        JsonNode product = stock.product();
        buy(IN_JUNE, "productId", id(product), "amount", 5000, "unit", "g");
        consume(IN_JUNE, "productId", id(product), "amount", 0.04, "unit", "g");
        changeUnits(product, stock.unit(ShippedUnit.KILOGRAM), null);

        JsonNode consumption = figures(product).at("/usage/consumption");
        assertThat(consumption.has("amount")).isFalse();
        assertThat(consumption.get("notConverted")).hasSize(1);
        assertNumber(consumption.at("/notConverted/0/amount"), "0.04");
        assertThat(consumption.at("/notConverted/0/unit/abbreviation").asString()).isEqualTo("g");
        assertNumber(figures(product).at("/usage/spoilage/amount/amount"), "0");

        consume(IN_JUNE, "productId", id(product), "amount", 1, "unit", "kg");
        consumption = figures(product).at("/usage/consumption");
        assertNumber(consumption.at("/amount/amount"), "1");
        assertNumber(consumption.at("/notConverted/0/amount"), "0.04");
    }

    @Test // W04.2, FM-U-6: amounts of one unit are added up before they are judged: 0.03 g twice are 0.0001 kg
    void smallUsages_areAddedUpBeforeTheyAreRounded() throws Exception {
        JsonNode product = stock.product();
        for (int packs : List.of(100, 200)) {
            long entry = id(buy(IN_JUNE, "productId", id(product), "amount", 1000, "unit", "g", "productBarcodeId",
                    id(stock.barcode(product, packs))).at("/entries/0"));
            consume(IN_JUNE, "stockEntryId", entry, "amount", 0.03, "unit", "g");
        }
        changeUnits(product, stock.unit(ShippedUnit.KILOGRAM), null);

        JsonNode consumption = figures(product).at("/usage/consumption");

        assertNumber(consumption.at("/amount/amount"), "0.0001");
        assertThat(consumption.get("notConverted")).isEmpty();
    }

    @Test // W04.2, FM-U-6: used-up stock without a way refuses no change beside open stock; its usage stands apart
    void usageOfUsedUpStockWithoutAWay_standsApart() throws Exception {
        JsonNode pack = stock.packageUnit();
        JsonNode product = stock.product("stockUnitId", id(pack));
        long open = id(buy(IN_JUNE, "productId", id(product), "amount", 10, "unit", pack.get("abbreviation"),
                "productBarcodeId", id(stock.barcode(product, 100))).at("/entries/0"));
        long usedUp = id(buy(IN_JUNE, "productId", id(product), "amount", 3, "unit", pack.get("abbreviation"))
                .at("/entries/0"));
        consume(IN_JUNE, "stockEntryId", open, "amount", 1, "unit", pack.get("abbreviation"));
        consume(IN_JUNE, "stockEntryId", usedUp, "amount", 3, "unit", pack.get("abbreviation"));

        changeUnits(product, stock.unit(ShippedUnit.GRAM), id(pack));

        JsonNode shown = figures(product);
        assertNumber(shown.at("/stock/stockAmount/amount"), "900");
        assertNumber(shown.at("/usage/consumption/amount/amount"), "100");
        assertThat(shown.at("/usage/consumption/notConverted")).hasSize(1);
        assertNumber(shown.at("/usage/consumption/notConverted/0/amount"), "3");
        assertThat(shown.at("/usage/consumption/notConverted/0/unit/id").asLong()).isEqualTo(id(pack));
    }

    @Test // W04.2, FM-U-4, FM-U-6, FM-PR-6: without a conversion they stand apart and are never added as if alike
    void figuresInAnEarlierUnit_standApartWithoutConversion() throws Exception {
        JsonNode pack = stock.packageUnit();
        JsonNode product = stock.product();
        JsonNode conversion = stock.createMaster("/api/v1/unit-conversions", "productId", id(product), "fromUnitId",
                id(pack), "toUnitId", stock.unit(ShippedUnit.GRAM), "factor", 100);
        buy(IN_JUNE, "productId", id(product), "amount", 1000, "unit", "g", "price", 5, "purchasedOn", "2026-06-10");
        String prices = PRODUCTS + "/" + id(product) + "/prices";
        JsonNode excluded = stock.createMaster(prices, "date", "2026-06-01", "packPrice", 9, "packAmount", 1,
                "packUnitId", stock.unit(ShippedUnit.GRAM));
        stock.patchMaster(prices + "/" + id(excluded), body("excluded", true, "version", excluded.get("version")));
        consume(IN_JUNE, "productId", id(product), "amount", 300, "unit", "g");
        changeUnits(product, id(pack), null);
        stock.expect(stock.deleteMaster("/api/v1/unit-conversions", stock.master("/api/v1/unit-conversions/"
                + id(conversion))), 204);

        JsonNode before = figures(product);
        assertThat(before.at("/usage/consumption").has("amount")).as("nothing converts: not 0").isFalse();
        assertThat(before.at("/averagePrice").has("price")).isFalse();
        assertThat(before.at("/averagePrice/notComparable").asInt()).as("without the excluded one").isEqualTo(1);

        consume(IN_JUNE, "productId", id(product), "amount", 2, "unit", pack.get("abbreviation"));

        JsonNode consumption = figures(product).at("/usage/consumption");
        assertNumber(consumption.at("/amount/amount"), "2");
        assertThat(consumption.get("notConverted")).hasSize(1);
        assertNumber(consumption.at("/notConverted/0/amount"), "300");
        assertThat(consumption.at("/notConverted/0/unit/abbreviation").asString()).isEqualTo("g");
        assertNumber(figures(product).at("/usage/spoilage/amount/amount"), "0");
    }

    // --- statements ----------------------------------------------------------------------------------------------

    /** A product with {@code count} of everything: child products, packages, entries, stores, bookings, prices. */
    private JsonNode busyProduct(int count) throws Exception {
        JsonNode pack = stock.packageUnit();
        JsonNode product = stock.product("stockUnitId", id(pack));
        for (int index = 0; index < count; index++) {
            stock.entryOf(stock.product("parentProductId", id(product)), 1, 1);
            JsonNode bought = stock.purchaseLines(List.of(
                    body("productId", id(product), "amount", 10, "unit", pack.get("abbreviation"), "price", 5,
                            "productBarcodeId", id(stock.barcode(product, 100 + index)), "storeId",
                            id(stock.store())),
                    body("productId", id(product), "amount", 10, "unit", pack.get("abbreviation"), "price", 4,
                            "productBarcodeId", id(stock.barcode(product, 200 + index)))));
            for (JsonNode entry : bought.get("entries")) {
                consume(IN_JUNE, "stockEntryId", id(entry), "amount", 1, "unit", pack.get("abbreviation"));
                spoil(IN_JUNE, "stockEntryId", id(entry), "amount", 1, "unit", pack.get("abbreviation"));
            }
        }
        changeUnits(product, stock.unit(ShippedUnit.GRAM), id(pack));
        return product;
    }

    private long statementsOf(String path) throws Exception {
        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.setStatisticsEnabled(true);
        try {
            statistics.clear();
            stock.expect(stock.getAs(path, reader()), 200);
            return statistics.getPrepareStatementCount();
        } finally {
            statistics.setStatisticsEnabled(false);
        }
    }

    @Test // Q-NF-1, W04.2, FM-QR-2: as many statements for a product with much as for one with little
    void readings_loadNothingPerRecord() throws Exception {
        JsonNode few = busyProduct(FEW);
        JsonNode many = busyProduct(MANY);
        assertNumber(figures(many).at("/usage/consumption/amount/amount"),
                new BigDecimal(MANY * 300 + MANY * (MANY - 1)).toPlainString());

        assertThat(statementsOf(FIGURES + id(many))).isEqualTo(statementsOf(FIGURES + id(few)));
        List<String> ofMany = pathsOf(many);
        List<String> ofFew = pathsOf(few);
        for (int index = 0; index < ofMany.size(); index++) {
            assertThat(statementsOf(ofMany.get(index))).as(ofMany.get(index))
                    .isEqualTo(statementsOf(ofFew.get(index)));
        }
    }

    private List<String> pathsOf(JsonNode product) throws Exception {
        JsonNode barcode = stock.master(PRODUCTS + "/" + id(product) + "/barcodes").at("/content/0");
        String units = PRODUCTS + "/" + id(product) + "/units";
        return List.of("/api/v1/scan?code=grocman:p:" + id(product),
                "/api/v1/barcodes/" + barcode.get("barcode").asString(), units,
                units + "?productBarcodeId=" + id(barcode));
    }
}
