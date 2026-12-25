package de.tiktak.grocman.masterdata.api;

import static de.tiktak.grocman.masterdata.api.MasterDataClient.READER;
import static de.tiktak.grocman.masterdata.api.MasterDataClient.WRITER;
import static de.tiktak.grocman.masterdata.api.MasterDataClient.body;
import static de.tiktak.grocman.masterdata.api.PriceApi.ids;
import static de.tiktak.grocman.masterdata.api.PriceApi.number;
import static de.tiktak.grocman.masterdata.api.PriceApi.path;
import static de.tiktak.grocman.masterdata.api.PriceApi.prices;
import static de.tiktak.grocman.masterdata.api.ProductFixtures.PRODUCTS;
import static de.tiktak.grocman.masterdata.api.ProductFixtures.id;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.tiktak.grocman.common.domain.BaseEntity;
import de.tiktak.grocman.masterdata.domain.LastPrice;
import de.tiktak.grocman.masterdata.domain.PriceHistoryService;
import de.tiktak.grocman.masterdata.domain.ShippedUnit;
import de.tiktak.grocman.masterdata.domain.UnitService;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.setting.domain.SettingsService;
import de.tiktak.grocman.setting.persistence.SettingRepository;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.MutableClock;
import de.tiktak.grocman.testsupport.MutableClockConfiguration;
import de.tiktak.grocman.testsupport.TestUsers;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The price history of a product and its key figures (FM-PR-4, FM-PR-6), with a test clock. */
@IntegrationTest
@Import(MutableClockConfiguration.class)
class PriceHistoryIT {

    private static final String CONVERSIONS = "/api/v1/unit-conversions";
    /** In New York it is still 28 February 2026, 22:00. */
    private static final Instant NOW = Instant.parse("2026-03-01T03:00:00Z");
    private static final String TODAY = "2026-02-28";
    private static final String TOMORROW = "2026-03-01";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JsonMapper json;

    @Autowired
    private UnitService units;

    @Autowired
    private PriceHistoryService histories;

    @Autowired
    private MutableClock clock;

    @Autowired
    private SettingRepository settingRows;

    @Autowired
    private SettingsService settings;

    private MasterDataClient api;
    private ProductFixtures fixtures;
    private PriceApi prices;
    private JsonNode product;

    @BeforeEach
    void setUp() throws Exception {
        clock.advance(Duration.between(clock.instant(), NOW));
        api = new MasterDataClient(mvc, json);
        fixtures = new ProductFixtures(api, units);
        prices = new PriceApi(api, fixtures);
        product = fixtures.createProduct();
        set("general.timeZone", "America/New_York");
    }

    @AfterEach
    void resetTheSettings() {
        settingRows.deleteAll(settingRows.findAll().stream().filter(row -> row.getOwnerId() == 0L).toList());
        settings.loadAtStart();
    }

    private void set(String key, String value) throws Exception {
        Long version = settingRows.findAll().stream().filter(row -> row.getOwnerId() == 0L)
                .filter(row -> row.getSettingKey().equals(key)).map(BaseEntity::getVersion).findFirst().orElse(null);
        api.expect(api.putJson("/api/v1/settings", body("settings", List.of(body("key", key, "value", value,
                "version", version))), TestUsers.withPermissions(Permission.SETTINGS_ADMIN)), 200);
    }

    /** A price per gram on a day. */
    private JsonNode price(String day, Object perGram, Object... namesAndValues) throws Exception {
        Map<String, Object> price = ProductFixtures.with(prices.price("date", day, "packPrice", perGram,
                "packAmount", 1), namesAndValues);
        return api.create(path(product), price);
    }

    private void stockIn(ShippedUnit unit) throws Exception {
        JsonNode current = api.getJson(PRODUCTS + "/" + id(product));
        product = api.expect(api.putJson(PRODUCTS + "/" + id(product), fixtures.update(current, "stockUnitId",
                fixtures.unit(unit)), WRITER), 200);
    }

    private JsonNode convert(ShippedUnit from, Object factor, ShippedUnit to) throws Exception {
        return api.create(CONVERSIONS, body("productId", id(product), "fromUnitId", fixtures.unit(from), "toUnitId",
                fixtures.unit(to), "factor", factor));
    }

    private static void assertFigures(JsonNode history, int count, String last, String lowest, String highest,
            String mean, String change) {
        JsonNode figures = history.get("statistics");
        assertThat(figures.get("count").asInt()).isEqualTo(count);
        assertThat(List.of("last", "lowest", "highest", "mean", "change")).extracting(name -> number(
                figures.get(name))).containsExactly(last, lowest, highest, mean, change);
    }

    @Test // FM-PR-6, Q-NF-5: without a period the last year up to today, days of the installation
    void defaultPeriod_isOneYear() throws Exception {
        price("2025-02-27", 9);
        JsonNode first = price("2025-02-28", 1);
        JsonNode last = price(TODAY, 2);

        JsonNode history = api.getJson(path(product));

        assertThat(history.get("from").asString()).isEqualTo("2025-02-28");
        assertThat(history.has("to")).isFalse();
        assertThat(ids(history)).containsExactly(id(first), id(last));
    }

    @Test // FM-PR-6, FM-SET: the default period is a setting
    void defaultPeriod_followsTheSetting() throws Exception {
        JsonNode old = price("1999-01-01", 1);
        JsonNode before = price("2025-08-27", 1);
        JsonNode within = price("2025-08-28", 1);

        set("shopping.priceHistoryPeriod", "SIX_MONTHS");
        assertThat(ids(api.getJson(path(product)))).containsExactly(id(within));

        set("shopping.priceHistoryPeriod", "ALL");
        JsonNode everything = api.getJson(path(product));
        assertThat(ids(everything)).containsExactly(id(old), id(before), id(within));
        assertThat(everything.has("from")).isFalse();
    }

    @Test // FM-PR-3, Q-NF-5: "today" is the day of the installation, not of UTC or the server
    void dateByHand_isNotInTheFuture() throws Exception {
        fixtures.assertViolations(prices.tryCreate(product, "date", TOMORROW), "date:DATE_IN_FUTURE");
        price(TODAY, 1);

        clock.advance(Duration.ofHours(2));
        price(TOMORROW, 1);
    }

    @Test // FM-PR-6, W04.9: both days are inclusive, either side can be open
    void period_includesBothDays() throws Exception {
        long first = id(price("2025-01-01", 1));
        long second = id(price("2025-01-02", 1));
        long third = id(price("2025-01-03", 1));
        long fourth = id(price("2025-01-04", 1));

        assertThat(ids(prices.history(product, "from=2025-01-02&to=2025-01-03"))).containsExactly(second, third);
        assertThat(ids(prices.history(product, "from=2025-01-02&to=2025-01-02"))).containsExactly(second);
        assertThat(ids(prices.history(product, "from=2025-01-03"))).containsExactly(third, fourth);
        assertThat(ids(prices.history(product, "to=2025-01-02"))).containsExactly(first, second);
    }

    @Test // FM-PR-6
    void period_isValidated() throws Exception {
        fixtures.assertViolations(api.getAs(path(product) + "?from=2025-01-02&to=2025-01-01", READER),
                "to:PERIOD_REVERSED");
        fixtures.assertViolations(api.getAs(path(product) + "?from=1899-12-31", READER), "from:INVALID");
        fixtures.assertViolations(api.getAs(path(product) + "?to=%2B10000-01-01", READER), "to:INVALID");
        api.getAs(path(product) + "?from=yesterday", READER).andExpect(status().isBadRequest());
    }

    @Test // FM-PR-6: the key figures; the change is that against the first price of the period, not of all
    void figures_ofThePeriod() throws Exception {
        price("2025-01-01", 9);
        price("2025-02-01", 2);
        price("2025-02-02", 1);
        price("2025-02-03", 4);
        price("2025-02-04", 3);

        JsonNode history = prices.history(product, "from=2025-02-01");

        assertFigures(history, 4, "3", "1", "4", "2.5", "1");
        assertThat(number(history.get("statistics").get("changePercent"))).isEqualTo("50");
    }

    @Test // FM-PR-6
    void noEntry_hasNoFigures() throws Exception {
        JsonNode history = prices.everything(product);

        assertThat(history.get("entries")).isEmpty();
        assertThat(history.has("statistics")).isFalse();
        assertThat(id(history.get("unit"))).isEqualTo(fixtures.unit(ShippedUnit.GRAM));
    }

    @Test // FM-PR-6
    void oneEntry_isEveryFigure() throws Exception {
        price(TODAY, 2);

        assertFigures(prices.everything(product), 1, "2", "2", "2", "2", "0");
    }

    @Test // FM-PR-4: an outlier is shown but counts for none of the figures, wherever it would show
    void excludedEntries_countForNoFigure() throws Exception {
        JsonNode first = price("2025-01-01", 100);
        price("2025-01-02", 2);
        JsonNode lowest = price("2025-01-03", 1);
        price("2025-01-04", 3);
        JsonNode last = price("2025-01-05", 50);
        for (JsonNode outlier : List.of(first, lowest, last)) {
            prices.patch(product, outlier, "excluded", true);
        }

        JsonNode history = prices.everything(product);

        assertThat(prices(history)).containsExactly("100", "2", "1", "3", "50");
        assertThat(history.get("entries").get(0).get("entry").get("excluded").asBoolean()).isTrue();
        assertFigures(history, 2, "3", "2", "3", "2.5", "1");
    }

    @Test // FM-PR-4: nothing but outliers
    void onlyExcludedEntries_haveNoFigures() throws Exception {
        prices.patch(product, price(TODAY, 1), "excluded", true);

        JsonNode history = prices.everything(product);

        assertThat(history.get("entries")).hasSize(1);
        assertThat(history.has("statistics")).isFalse();
    }

    @Test // FM-PR-5, FM-PR-6: of two prices of one day the one recorded last is the last one
    void sameDate_isOrderedByRecording() throws Exception {
        long later = id(price("2025-01-02", 5));
        long first = id(price("2025-01-01", 1));
        long second = id(price("2025-01-01", 2));
        long third = id(price("2025-01-02", 3));

        JsonNode history = prices.everything(product);

        assertThat(ids(history)).containsExactly(first, second, later, third);
        assertFigures(history, 4, "3", "1", "5", "2.75", "2");
    }

    @Test // FM-PR-6, W04.9: the store filter; without it prices of every store and of none
    void storeFilter() throws Exception {
        JsonNode store = fixtures.store();
        JsonNode there = price("2025-01-01", 1, "storeId", id(store), "discounted", true);
        price("2025-01-02", 2, "storeId", id(fixtures.store()));
        price("2025-01-03", 3);

        JsonNode filtered = prices.history(product, "from=2025-01-01&storeId=" + id(store));
        assertThat(ids(filtered)).containsExactly(id(there));
        assertFigures(filtered, 1, "1", "1", "1", "1", "0");
        assertThat(filtered.get("entries").get(0).get("entry")).isEqualTo(there);

        assertThat(prices.everything(product).get("entries")).hasSize(3);
        assertThat(prices.history(product, "from=2025-01-01&storeId=-1").get("entries")).isEmpty();
    }

    @Test // FM-PR-6: per purchase unit, by id or abbreviation; from the price of the package, not the rounded one per g
    void otherUnit_isConvertedExactly() throws Exception {
        JsonNode created = prices.create(product, "packPrice", 1.29);
        assertThat(number(created.get("pricePerUnit"))).isEqualTo("0.0026");
        JsonNode kilogram = api.getJson("/api/v1/units/" + fixtures.unit(ShippedUnit.KILOGRAM));

        for (String unit : List.of(kilogram.get("id").asString(), kilogram.get("abbreviation").asString())) {
            JsonNode history = prices.history(product, "from=2000-01-01&unit=" + unit);
            assertThat(prices(history)).containsExactly("2.58");
            assertThat(id(history.get("unit"))).isEqualTo(id(kilogram));
            assertFigures(history, 1, "2.58", "2.58", "2.58", "2.58", "0");
        }
        assertThat(prices(prices.everything(product))).containsExactly("0.0026");
    }

    @Test // FM-PR-6: rounded once, half up
    void convertedPrice_isRoundedOnce() throws Exception {
        prices.create(product, "packPrice", 1, "packAmount", 300);
        prices.create(product, "packPrice", new BigDecimal("0.0001"), "packAmount", 1);
        convert(ShippedUnit.PIECE, 1.5, ShippedUnit.GRAM);

        assertThat(prices(prices.history(product, "from=2000-01-01&unit=" + fixtures.unit(ShippedUnit.PIECE))))
                .containsExactly("0.005", "0.0002");
    }

    @Test // FM-PR-6: a conversion corrected later does not change what was recorded per stock unit
    void changedConversion_keepsTheRecordedPrice() throws Exception {
        JsonNode conversion = convert(ShippedUnit.PIECE, 100, ShippedUnit.GRAM);
        prices.create(product, "packPrice", 3, "packAmount", 1, "packUnitId", fixtures.unit(ShippedUnit.PIECE));
        api.deleteAs(CONVERSIONS + "/" + id(conversion), conversion.get("version").asLong(), WRITER)
                .andExpect(status().isNoContent());
        String perKilogram = "from=2000-01-01&unit=" + fixtures.unit(ShippedUnit.KILOGRAM);
        assertThat(prices(prices.history(product, perKilogram))).containsExactly("30");

        convert(ShippedUnit.PIECE, 150, ShippedUnit.GRAM);
        assertThat(prices(prices.history(product, perKilogram))).containsExactly("30");
    }

    private String per(ShippedUnit unit) {
        return "from=2000-01-01&unit=" + fixtures.unit(unit);
    }

    private JsonNode pack(String packPrice, Object... namesAndValues) throws Exception {
        return api.create(path(product), ProductFixtures.with(prices.price("packPrice", new BigDecimal(packPrice),
                "packAmount", 1, "packUnitId", fixtures.unit(ShippedUnit.PACKAGE)), namesAndValues));
    }

    /** A package of 500 g whose content only its barcode knows. */
    private long barcodeOf500Grams() throws Exception {
        return id(barcodeOf(500, ShippedUnit.GRAM));
    }

    private JsonNode barcodeOf(int amount, ShippedUnit unit) throws Exception {
        return api.create(PRODUCTS + "/" + id(product) + "/barcodes", body("barcode", "H-" + UUID.randomUUID(),
                "amount", amount, "unitId", fixtures.unit(unit)));
    }

    private void deleteBarcode(JsonNode barcode) throws Exception {
        api.deleteAs(PRODUCTS + "/" + id(product) + "/barcodes/" + id(barcode), barcode.get("version").asLong(),
                WRITER).andExpect(status().isNoContent());
    }

    /** Bought in packages. */
    private void productStockedIn(ShippedUnit stockUnit) throws Exception {
        product = fixtures.createProduct("stockUnitId", fixtures.unit(stockUnit), "purchaseUnitId",
                fixtures.unit(ShippedUnit.PACKAGE));
    }

    private void restockIn(ShippedUnit stockUnit) throws Exception {
        JsonNode current = api.getJson(PRODUCTS + "/" + id(product));
        api.expect(api.putJson(PRODUCTS + "/" + id(product), fixtures.update(current, "purchaseUnitId",
                fixtures.unit(ShippedUnit.PACKAGE), "stockUnitId", fixtures.unit(stockUnit)), WRITER), 200);
    }

    /** 1.29 for a package of 500 g and 1.20 for one of 400 g, by barcode, then 1.20 for 400 g; the barcode of 400 g. */
    private JsonNode twoSizesAndByHand() throws Exception {
        pack("1.29", "date", "2024-01-01", "productBarcodeId", barcodeOf500Grams());
        JsonNode smaller = barcodeOf(400, ShippedUnit.GRAM);
        pack("1.20", "date", "2024-01-02", "productBarcodeId", id(smaller));
        prices.create(product, "date", "2024-01-03", "packPrice", 1.20, "packAmount", 400);
        return smaller;
    }

    private List<String> pricesPer(ShippedUnit unit) throws Exception {
        return prices(prices.history(product, per(unit)));
    }

    private LastPrice last() {
        return histories.lastPrice(id(product), null).orElseThrow();
    }

    @ParameterizedTest // FM-PR-1, FM-PR-6: the price entered comes back, also for a part of the stock unit
    @ValueSource(ints = {3, 6, 7, 12})
    void pieceOfAPack_isPricedExactly(int pieces) throws Exception {
        productStockedIn(ShippedUnit.PACKAGE);
        convert(ShippedUnit.PACKAGE, pieces, ShippedUnit.PIECE);
        JsonNode one = prices.create(product, "packPrice", 1, "packAmount", 1, "packUnitId",
                fixtures.unit(ShippedUnit.PIECE));
        pack(String.valueOf(pieces));

        assertThat(number(one.get("pricePerUnit"))).isEqualTo(String.valueOf(pieces));
        assertThat(pricesPer(ShippedUnit.PACKAGE)).containsOnly(String.valueOf(pieces));
        JsonNode perPiece = prices.history(product, per(ShippedUnit.PIECE));
        assertThat(prices(perPiece)).containsExactly("1", "1");
        assertFigures(perPiece, 2, "1", "1", "1", "1", "0");
        assertThat(number(perPiece.get("statistics").get("changePercent"))).isEqualTo("0");

        restockIn(ShippedUnit.PIECE);
        assertThat(prices(prices.everything(product))).containsExactly("1", "1");
        assertThat(last().priceOf(BigDecimal.valueOf(pieces))).isEqualByComparingTo(BigDecimal.valueOf(pieces));
    }

    @ParameterizedTest // FM-PR-1, FM-PR-6: contents far below the decimal places of an amount
    @CsvSource({"0.89, 0.05, 17800, 0.00005", "0.89, 0.15, 5933.3333, 0.00015", "0.89, 8.75, 101.7143, 0.00875",
        "3.99, 0.12, 33250, 0.00012"})
    void smallContent_isPricedExactly(BigDecimal price, BigDecimal grams, String perKilogram, String stockAmount)
            throws Exception {
        product = fixtures.createProduct("stockUnitId", fixtures.unit(ShippedUnit.KILOGRAM));
        JsonNode created = prices.create(product, "packPrice", price, "packAmount", grams);

        assertThat(number(created.get("pricePerUnit"))).isEqualTo(perKilogram);
        assertThat(number(created.get("stockAmount"))).isEqualTo(stockAmount);
        assertThat(prices(prices.everything(product))).containsExactly(perKilogram);
        assertThat(last().priceOf(new BigDecimal(stockAmount))).isEqualByComparingTo(price);

        stockIn(ShippedUnit.GRAM);
        assertThat(last().stockAmount()).isEqualTo(grams);
        assertThat(last().priceOf(grams)).isEqualByComparingTo(price);
        assertThat(pricesPer(ShippedUnit.KILOGRAM)).containsExactly(perKilogram);
    }

    @Test // FM-PR-6: "per package" is the package of the product for every entry, whatever size was bought
    void twoPackageSizes_areCompared() throws Exception {
        productStockedIn(ShippedUnit.GRAM);
        convert(ShippedUnit.PACKAGE, 500, ShippedUnit.GRAM);
        JsonNode smaller = twoSizesAndByHand();

        assertThat(pricesPer(ShippedUnit.KILOGRAM)).containsExactly("2.58", "3", "3");
        JsonNode perPack = prices.history(product, per(ShippedUnit.PACKAGE));
        assertThat(prices(perPack)).containsExactly("1.29", "1.5", "1.5");
        assertFigures(perPack, 3, "1.5", "1.29", "1.5", "1.43", "0.21");

        restockIn(ShippedUnit.PACKAGE);
        assertThat(prices(prices.everything(product))).containsExactly("1.29", "1.5", "1.5");
        assertThat(pricesPer(ShippedUnit.KILOGRAM)).containsExactly("2.58", "3", "3");
        deleteBarcode(smaller);
        assertThat(pricesPer(ShippedUnit.KILOGRAM)).containsExactly("2.58", "3", "3");
    }

    /** Without its barcode a price per package is one for the package of the product: a known limit. */
    @Test // FM-PR-6, FM-PR-5: stock kept in packages: the barcode says what its own package held
    void stockInPackages_isComparedByContent() throws Exception {
        productStockedIn(ShippedUnit.PACKAGE);
        convert(ShippedUnit.PACKAGE, 500, ShippedUnit.GRAM);
        JsonNode smaller = barcodeOf(400, ShippedUnit.GRAM);
        prices.create(product, "date", "2024-01-01", "packPrice", 1.20, "packAmount", 400);
        JsonNode bought = pack("1.20", "date", "2024-01-02", "productBarcodeId", id(smaller));

        assertThat(number(bought.get("stockAmount"))).isEqualTo("1");
        assertThat(pricesPer(ShippedUnit.KILOGRAM)).containsExactly("3", "3");
        assertThat(prices(prices.everything(product))).containsExactly("1.5", "1.5");
        assertThat(last().pricePerUnit()).isEqualByComparingTo("1.5");
        assertThat(last().stockAmount()).isEqualByComparingTo("0.8");

        deleteBarcode(smaller);
        assertThat(pricesPer(ShippedUnit.KILOGRAM)).containsExactly("3", "2.4");
        assertThat(prices(prices.everything(product))).containsExactly("1.5", "1.2");
        assertThat(last().pricePerUnit()).isEqualByComparingTo("1.2");
    }

    @Test // FM-PR-6, FM-P-4: only barcodes know what a package holds: their packages are the only ones there are
    void packagesKnownByBarcodesOnly() throws Exception {
        productStockedIn(ShippedUnit.GRAM);
        prices.create(product, "date", "2024-01-03", "packPrice", 1.20, "packAmount", 400);
        restockIn(ShippedUnit.PACKAGE);
        pack("1.29", "date", "2024-01-01", "productBarcodeId", barcodeOf500Grams());
        JsonNode smaller = barcodeOf(400, ShippedUnit.GRAM);
        pack("1.20", "date", "2024-01-02", "productBarcodeId", id(smaller));

        JsonNode perPack = prices.everything(product);
        assertThat(prices(perPack)).containsExactly("1.29", "1.2", "-");
        assertFigures(perPack, 2, "1.2", "1.2", "1.29", "1.245", "-0.09");
        assertThat(pricesPer(ShippedUnit.KILOGRAM)).containsExactly("2.58", "3", "3");
        assertThat(last().pricePerUnit()).isEqualByComparingTo("1.2");
        assertThat(last().priceOf(BigDecimal.TWO)).isEqualByComparingTo("2.4");

        deleteBarcode(smaller);
        assertThat(prices(prices.everything(product))).containsExactly("1.29", "1.2", "-");
        assertThat(pricesPer(ShippedUnit.KILOGRAM)).containsExactly("2.58", "-", "3");
        api.getAs(path(product) + "?" + per(ShippedUnit.LITRE), READER).andExpect(status().isUnprocessableContent());
    }

    @Test // FM-PR-6, FM-PR-5: pieces recorded through a barcode are pieces, not packages of the product
    void piecesOfAnotherPackageSize_staySoMany() throws Exception {
        productStockedIn(ShippedUnit.PIECE);
        convert(ShippedUnit.PACKAGE, 10, ShippedUnit.PIECE);
        pack("6.00", "productBarcodeId", id(barcodeOf(6, ShippedUnit.PIECE)));
        restockIn(ShippedUnit.PACKAGE);

        assertThat(last().stockAmount()).isEqualByComparingTo("0.6");
        assertThat(last().pricePerUnit()).isEqualByComparingTo("10");
        assertThat(prices(prices.everything(product))).containsExactly("10");
        assertThat(pricesPer(ShippedUnit.PIECE)).containsExactly("1");
    }

    @Test // FM-PR-8: what a package held is frozen with its price, whatever its conversion becomes later
    void editedConversion_doesNotRewriteHistory() throws Exception {
        JsonNode conversion = convert(ShippedUnit.PACKAGE, 500, ShippedUnit.GRAM);
        pack("0.19");
        pack("1.29");
        pack("3.00");

        for (int grams : List.of(500, 490, 430)) {
            conversion = api.expect(api.putJson(CONVERSIONS + "/" + id(conversion), body(
                    "fromUnitId", fixtures.unit(ShippedUnit.PACKAGE), "toUnitId", fixtures.unit(ShippedUnit.GRAM),
                    "factor", grams, "version", conversion.get("version").asLong()), WRITER), 200);
            JsonNode history = prices.history(product, per(ShippedUnit.KILOGRAM));
            assertThat(prices(history)).containsExactly("0.38", "2.58", "6");
            assertThat(prices(prices.everything(product))).containsExactly("0.0004", "0.0026", "0.006");
        }
    }

    @Test // FM-PR-6, FM-U-3: the same price entered for 500 g and for the package of 500 g has not changed
    void contentOfTheBarcode_countsWhenConverting() throws Exception {
        product = fixtures.createProduct("purchaseUnitId", fixtures.unit(ShippedUnit.PACKAGE));
        prices.create(product, "packPrice", 1.29);
        pack("1.29", "productBarcodeId", barcodeOf500Grams());

        JsonNode history = prices.history(product, per(ShippedUnit.KILOGRAM));
        assertThat(prices(history)).containsExactly("2.58", "2.58");
        assertFigures(history, 2, "2.58", "2.58", "2.58", "2.58", "0");

        convert(ShippedUnit.PACKAGE, 490, ShippedUnit.GRAM);
        assertThat(prices(prices.history(product, per(ShippedUnit.KILOGRAM)))).containsExactly("2.58", "2.58");
    }

    @Test // FM-PR-6, FM-PR-5: a price per package is converted with its barcode after a change of the stock unit
    void earlierStockUnit_isConvertedByTheBarcode() throws Exception {
        long pack = fixtures.unit(ShippedUnit.PACKAGE);
        product = fixtures.createProduct("stockUnitId", pack, "purchaseUnitId", pack);
        JsonNode barcode = barcodeOf(500, ShippedUnit.GRAM);
        pack("1.29", "productBarcodeId", id(barcode));
        pack("1.29");
        JsonNode current = api.getJson(PRODUCTS + "/" + id(product));
        api.expect(api.putJson(PRODUCTS + "/" + id(product), fixtures.update(current, "purchaseUnitId", pack,
                "stockUnitId", fixtures.unit(ShippedUnit.GRAM)), WRITER), 200);

        assertThat(prices(prices.everything(product))).containsExactly("0.0026", "-");
        assertThat(prices(prices.history(product, per(ShippedUnit.KILOGRAM)))).containsExactly("2.58", "-");
        assertThat(histories.lastPrice(id(product), null)).hasValueSatisfying(last ->
                assertThat(last.priceOf(new BigDecimal("500"))).isEqualByComparingTo("1.29"));

        restockIn(ShippedUnit.PIECE);
        assertThat(prices(prices.everything(product))).containsExactly("-", "-");
        restockIn(ShippedUnit.GRAM);
        deleteBarcode(barcode);
        assertThat(prices(prices.everything(product))).containsExactly("-", "-");
        assertThat(histories.lastPrice(id(product), null)).isEmpty();
    }

    @Test // FM-PR-6: the same with a package of the product of another size
    void earlierStockUnit_isThePackageOfTheBarcode() throws Exception {
        productStockedIn(ShippedUnit.PACKAGE);
        convert(ShippedUnit.PACKAGE, 500, ShippedUnit.GRAM);
        pack("1.20", "productBarcodeId", id(barcodeOf(400, ShippedUnit.GRAM)));
        restockIn(ShippedUnit.GRAM);

        assertThat(last().stockAmount()).isEqualByComparingTo("400");
        assertThat(pricesPer(ShippedUnit.KILOGRAM)).containsExactly("3");
    }

    @Test // W04.9: a purchase unit whose content only a barcode knows is no unit for the whole history
    void purchaseUnit_knownByABarcodeOnly_isRefused() throws Exception {
        product = fixtures.createProduct("purchaseUnitId", fixtures.unit(ShippedUnit.PACKAGE));
        pack("1.29", "productBarcodeId", barcodeOf500Grams());

        api.getAs(path(product) + "?" + per(ShippedUnit.PACKAGE), READER)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("CONVERSION_NOT_FOUND"));
    }

    @Test // W04.9, FM-U-4: what a barcode holds says nothing about a stock unit that is not its package
    void contentOfABarcode_isNoWayFromAnotherStockUnit() throws Exception {
        productStockedIn(ShippedUnit.GRAM);
        barcodeOf(500, ShippedUnit.MILLILITRE);

        api.getAs(path(product) + "?" + per(ShippedUnit.LITRE), READER)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("CONVERSION_NOT_FOUND"));
    }

    @Test // FM-PR-6: the key figures come from the prices before they are rounded
    void figures_areNotCalculatedFromRoundedPrices() throws Exception {
        prices.create(product, "packPrice", 2.54, "packAmount", 1000);
        prices.create(product, "packPrice", 2.55, "packAmount", 1000);

        JsonNode history = prices.everything(product);

        assertThat(prices(history)).containsExactly("0.0025", "0.0026");
        assertFigures(history, 2, "0.0026", "0.0025", "0.0026", "0.0025", "0");
        assertThat(number(history.get("statistics").get("changePercent"))).isEqualTo("0.39");
    }

    @Test // FM-U-4: a unit the stock unit does not convert into, or that does not exist
    void otherUnit_withoutConversion() throws Exception {
        api.getAs(path(product) + "?unit=" + fixtures.unit(ShippedUnit.PIECE), READER)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("CONVERSION_NOT_FOUND"));
        fixtures.assertViolations(api.getAs(path(product) + "?unit=no-such-unit", READER), "unit:UNIT_UNKNOWN");
    }

    @Test // FM-PR-6: an entry in an earlier stock unit stands apart without a conversion and counts once there is one
    void earlierStockUnit() throws Exception {
        price("2025-01-01", 0.01);
        stockIn(ShippedUnit.PIECE);
        prices.create(product, "date", "2025-01-02", "packPrice", 3, "packAmount", 4, "packUnitId",
                fixtures.unit(ShippedUnit.PIECE));

        JsonNode apart = prices.everything(product);
        assertThat(prices(apart)).containsExactly("-", "0.75");
        assertFigures(apart, 1, "0.75", "0.75", "0.75", "0.75", "0");
        JsonNode earlier = apart.get("entries").get(0).get("entry");
        assertThat(number(earlier.get("pricePerUnit"))).isEqualTo("0.01");
        assertThat(id(earlier.get("unit"))).isEqualTo(fixtures.unit(ShippedUnit.GRAM));

        convert(ShippedUnit.PIECE, 50, ShippedUnit.GRAM);
        JsonNode together = prices.everything(product);
        assertThat(prices(together)).containsExactly("0.5", "0.75");
        assertFigures(together, 2, "0.75", "0.5", "0.75", "0.625", "0.25");
    }

    @Test // FM-PR-6: a stock unit changed to a measure of the same kind converts without further ado
    void earlierStockUnit_ofTheSameKind() throws Exception {
        prices.create(product, "packPrice", 1.29);
        stockIn(ShippedUnit.KILOGRAM);

        assertThat(prices(prices.everything(product))).containsExactly("2.58");
    }

    @Test // FM-PR-6: a converted price that would be rounded to 0 or does not fit stands apart instead of misleading
    void convertedPrice_outOfRange() throws Exception {
        convert(ShippedUnit.PIECE, new BigDecimal("0.001"), ShippedUnit.GRAM);
        price("2025-01-01", 0.01);
        price("2025-01-02", 0);
        price("2025-01-03", 2);

        JsonNode tiny = prices.history(product, "from=2025-01-01&unit=" + fixtures.unit(ShippedUnit.PIECE));
        assertThat(prices(tiny)).containsExactly("-", "0", "0.002");
        assertFigures(tiny, 2, "0.002", "0", "0.002", "0.001", "0.002");

        convert(ShippedUnit.PACKAGE, 999999, ShippedUnit.GRAM);
        price("2025-01-04", 99999999);
        assertThat(prices(prices.history(product, "from=2025-01-04&unit=" + fixtures.unit(ShippedUnit.PACKAGE))))
                .containsExactly("-");
    }

    @Test // FM-U-3, FM-P-2: the conversions of the parent product count as well
    void parentConversion_isUsed() throws Exception {
        JsonNode parent = product;
        convert(ShippedUnit.PIECE, 200, ShippedUnit.GRAM);
        product = fixtures.createProduct("parentProductId", id(parent));
        price("2025-01-01", 0.01);

        assertThat(prices(prices.history(product, "from=2025-01-01&unit=" + fixtures.unit(ShippedUnit.PIECE))))
                .containsExactly("2");
    }

    @Test // FM-PR-6: reading needs no change of prices; the setting is readable by everybody
    void defaultPeriodSetting_isReadableByAll() throws Exception {
        List<String> keys = api.expect(api.getAs("/api/v1/settings", MasterDataClient.OUTSIDER), 200)
                .findValuesAsString("key");

        assertThat(keys).contains("shopping.priceHistoryPeriod");
    }
}
