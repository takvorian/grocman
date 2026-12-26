package de.tiktak.grocman.masterdata.api;

import static de.tiktak.grocman.masterdata.api.MasterDataClient.READER;
import static de.tiktak.grocman.masterdata.api.MasterDataClient.WRITER;
import static de.tiktak.grocman.masterdata.api.MasterDataClient.body;
import static de.tiktak.grocman.masterdata.api.MasterDataClient.unique;
import static de.tiktak.grocman.masterdata.api.ProductFixtures.PRODUCTS;
import static de.tiktak.grocman.masterdata.api.ProductFixtures.id;
import static de.tiktak.grocman.masterdata.api.ProductFixtures.with;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import de.tiktak.grocman.masterdata.domain.PriceHistoryService;
import de.tiktak.grocman.masterdata.domain.ShippedUnit;
import de.tiktak.grocman.masterdata.domain.UnitService;
import de.tiktak.grocman.testsupport.IntegrationTest;
import jakarta.persistence.EntityManagerFactory;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * A list needs the same number of statements however many rows and however many different records they name: a lazy
 * reference is a proxy and is not loaded for its own sake (FM-U-1, FM-P-4).
 */
@IntegrationTest
class StatementCountsIT {

    private static final String CONVERSIONS = "/api/v1/unit-conversions";
    private static final int FEW = 2;
    private static final int MANY = 12;
    /** What a bulk change needs, however many products; one writes all of them, two count the uses in the stock. */
    private static final int BULK_STATEMENTS = 22;

    /** The latest days, the last price of each, these prices, and the conversions per scope. */
    private static final int LAST_PRICE_STATEMENTS = 6;
    /** Every price of the products concerned, and their conversions. */
    private static final int PASSING_OVER_STATEMENTS = 4;

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JsonMapper json;

    @Autowired
    private UnitService units;

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    @Autowired
    private PriceHistoryService priceHistories;

    private MasterDataClient api;
    private ProductFixtures fixtures;
    private long box;
    /** One for all products: the names in a CSV file are read per key type. */
    private long tags;

    @BeforeEach
    void setUp() throws Exception {
        api = new MasterDataClient(mvc, json);
        fixtures = new ProductFixtures(api, units);
        box = id(api.create("/api/v1/units", with(UnitApi.unit(unique("Box"), UnitApi.unique("b")), "kind",
                "PACKAGE")));
        tags = fixtures.keyType("PRODUCT");
    }

    /** A product bought in boxes with records of its own in every reference that a list could load by mistake. */
    private JsonNode product() throws Exception {
        return fixtures.createProduct("purchaseUnitId", box, "parentProductId", id(fixtures.createProduct()),
                "defaultStoreId", id(fixtures.store()), "defaultLocationId", id(fixtures.location()));
    }

    private String addBarcode(JsonNode product) throws Exception {
        String code = "S-" + UUID.randomUUID();
        Map<String, Object> barcode = body("barcode", code, "amount", 500, "unitId", fixtures.unit(ShippedUnit.GRAM),
                "storeId", id(fixtures.store()));
        api.create(PRODUCTS + "/" + id(product) + "/barcodes", barcode);
        return code;
    }

    private long statementsOf(String path, int rows) throws Exception {
        return statementsOf(() -> assertThat(api.getJson(path).path("content").size()).isEqualTo(rows));
    }

    private long statementsOf(ThrowingCallable request) throws Exception {
        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.setStatisticsEnabled(true);
        try {
            statistics.clear();
            assertThatCode(request).doesNotThrowAnyException();
            return statistics.getPrepareStatementCount();
        } finally {
            statistics.setStatisticsEnabled(false);
        }
    }

    /** Both pages are smaller than the total, so that both also need the count query. */
    private void assertSameForFewAndMany(String list) throws Exception {
        assertThat(statementsOf(list + "&size=" + MANY, MANY)).as(list)
                .isEqualTo(statementsOf(list + "&size=" + FEW, FEW));
    }

    @Test // FM-U-1: the conversions of the barcodes of 2 and of 12 products
    void conversionsOfManyProducts_needNoStatementPerProduct() throws Exception {
        for (int index = 0; index <= MANY; index++) {
            addBarcode(product());
        }

        assertSameForFewAndMany(CONVERSIONS + "?scope=BARCODE&unitId=" + box);
    }

    @Test // FM-U-1, FM-P-4: the conversions and the barcodes of one product, bought in 2 and in 12 stores
    void barcodesFromManyStores_needNoStatementPerStore() throws Exception {
        JsonNode product = product();
        for (int index = 0; index <= MANY; index++) {
            addBarcode(product);
        }

        assertSameForFewAndMany(CONVERSIONS + "?productId=" + id(product));
        assertSameForFewAndMany(PRODUCTS + "/" + id(product) + "/barcodes?sort=barcode");
    }

    @Test // FM-P-4, FM-P-5: a scan is answered with one statement
    void lookup_needsOneStatement() throws Exception {
        String code = addBarcode(product());

        assertThat(statementsOf("/api/v1/barcodes/" + code, 0)).isEqualTo(1);
    }

    /** Products with records of their own in every reference, with tags, barcodes and nutrition values. */
    private List<JsonNode> products(int count, String marker) throws Exception {
        List<JsonNode> products = new ArrayList<>();
        for (int index = 0; index < count; index++) {
            JsonNode product = fixtures.createProduct("name", marker + " " + index, "purchaseUnitId", box,
                    "parentProductId", id(fixtures.createProduct()), "productGroupId", id(fixtures.group()),
                    "defaultContainerTypeId", id(fixtures.containerType()), "defaultStoreId", id(fixtures.store()),
                    "defaultLocationId", id(fixtures.location()), "consumeLocationId", id(fixtures.location()),
                    "keyIds", List.of(id(fixtures.key(tags, unique("Tag")))),
                    "nutrition", body("fat", 1, "refAmount", 1, "refUnitId", fixtures.unit(ShippedUnit.KILOGRAM)));
            addBarcode(product);
            products.add(product);
        }
        return products;
    }

    private long statementsOfBulkChange(int count, String field, Object value) throws Exception {
        List<Map<String, Object>> rows = products(count, unique("Bulk")).stream().map(product -> body("id",
                id(product), "version", 0, field, value)).toList();
        return statementsOf(() -> api.expect(api.patchJson(PRODUCTS, body("products", rows), WRITER), 200));
    }

    @Test // FM-P-7: the updates go to the database together
    void bulkChange_loadsNothingPerRow() throws Exception {
        assertThat(statementsOfBulkChange(FEW, "minStockAmount", 3)).isEqualTo(BULK_STATEMENTS);
        assertThat(statementsOfBulkChange(MANY, "minStockAmount", 3)).isEqualTo(BULK_STATEMENTS);
    }

    @Test // FM-U-6, FM-P-7: whether the products have stock is asked once for all of them
    void bulkChangeOfTheStockUnit_countsTheStockOnce() throws Exception {
        long kilogram = fixtures.unit(ShippedUnit.KILOGRAM);

        assertThat(statementsOfBulkChange(MANY, "stockUnitId", kilogram))
                .isEqualTo(statementsOfBulkChange(FEW, "stockUnitId", kilogram));
    }

    private long statementsOfImport(int count, boolean dryRun) throws Exception {
        ProductImportClient csv = new ProductImportClient(mvc, api);
        List<String> lines = new ArrayList<>(List.of("id,minStockAmount,nutritionRefUnit,nutritionRefAmount"));
        products(count, unique("Import")).forEach(product -> lines.add(id(product) + ",3,,"));
        String[] file = lines.toArray(String[]::new);
        return statementsOf(() -> api.expect(csv.importLines(dryRun, file), 200));
    }

    @Test // W06.5: the preview needs the same number of statements for any number of rows, and so does the import
    void csvImport_loadsNothingPerRow() throws Exception {
        assertThat(statementsOfImport(MANY, true)).isEqualTo(statementsOfImport(FEW, true));
        assertThat(statementsOfImport(MANY, false)).isEqualTo(statementsOfImport(FEW, false));
    }

    @Test // W06.5: the export of 2 and of 12 products
    void csvExport_needsNoStatementPerRow() throws Exception {
        String few = unique("Few");
        String many = unique("Many");
        products(FEW, few);
        products(MANY, many);

        assertThat(statementsOfExport(many, MANY)).isEqualTo(statementsOfExport(few, FEW));
    }

    private long statementsOfExport(String marker, int rows) throws Exception {
        return statementsOf(() -> assertThat(mvc.perform(get(PRODUCTS + "/export").param("q", marker).with(READER))
                .andReturn().getResponse().getContentAsString().lines().count()).isEqualTo(rows + 1L));
    }

    @Test // FM-ST-1: transitions of many products, each with an action, states and a location of its own
    void transitions_needNoStatementPerRow() throws Exception {
        String marker = unique("Transition");
        for (int index = 0; index <= MANY; index++) {
            api.create("/api/v1/product-transitions", body(
                    "productId", id(fixtures.createProduct("name", marker + " " + index)),
                    "actionId", id(api.create(MasterDataClient.ACTIONS, body("name", unique("Action"), "icon", "COOK",
                            "active", true))),
                    "fromStateId", state(), "toStateId", state(), "dueMode", "KEEP",
                    "targetLocationId", id(fixtures.location())));
        }

        assertSameForFewAndMany("/api/v1/product-transitions?q=" + marker);
    }

    /** Prices in stores and for packages of their own, in the stock unit of today and in an earlier one. */
    private JsonNode pricedProduct(int prices) throws Exception {
        PriceApi priceApi = new PriceApi(api, fixtures);
        JsonNode product = product();
        for (int index = 0; index < prices; index++) {
            JsonNode barcode = api.create(PRODUCTS + "/" + id(product) + "/barcodes",
                    body("barcode", "S-" + UUID.randomUUID()));
            priceApi.create(product, "storeId", id(fixtures.store()), "productBarcodeId", id(barcode));
            if (index == 0) {
                api.expect(api.putJson(PRODUCTS + "/" + id(product), fixtures.update(product, "stockUnitId",
                        fixtures.unit(ShippedUnit.KILOGRAM)), WRITER), 200);
            }
        }
        return product;
    }

    private long statementsOfHistory(int prices, String parameters) throws Exception {
        String path = PriceApi.path(pricedProduct(prices)) + "?from=2000-01-01" + parameters;
        return statementsOf(() -> assertThat(PriceApi.prices(api.getJson(path))).hasSize(prices)
                .doesNotContain("-"));
    }

    @Test // FM-PR-6: 2 and 12 prices, per stock unit and per another unit
    void priceHistory_needsNoStatementPerPrice() throws Exception {
        for (String unit : List.of("", "&unit=" + fixtures.unit(ShippedUnit.GRAM))) {
            assertThat(statementsOfHistory(MANY, unit)).isEqualTo(statementsOfHistory(FEW, unit));
        }
    }

    /** Products with a number of prices, the latest of which has no value in the stock unit of today. */
    private List<Long> productsWithAVanishingPrice(int count, int prices) throws Exception {
        PriceApi priceApi = new PriceApi(api, fixtures);
        List<Long> products = new ArrayList<>();
        for (int index = 0; index < count; index++) {
            JsonNode product = pricedProduct(prices);
            priceApi.create(product, "date", "2025-01-01", "packPrice", new BigDecimal("0.0001"), "packAmount", 1,
                    "packUnitId", fixtures.unit(ShippedUnit.KILOGRAM));
            JsonNode current = api.getJson(PRODUCTS + "/" + id(product));
            api.expect(api.putJson(PRODUCTS + "/" + id(product), fixtures.update(current, "stockUnitId",
                    fixtures.unit(ShippedUnit.GRAM)), WRITER), 200);
            products.add(id(product));
        }
        return products;
    }

    @Test // FM-PR-5: the last prices of 2 and of 12 products, and of products with 2 and with 12 prices
    void lastPrices_needNoStatementPerProductOrPrice() throws Exception {
        List<Long> products = new ArrayList<>();
        for (int index = 0; index < MANY; index++) {
            products.add(id(pricedProduct(FEW)));
        }

        long few = statementsOfLastPrices(products.subList(0, FEW));
        assertThat(few).isEqualTo(LAST_PRICE_STATEMENTS);
        assertThat(statementsOfLastPrices(products)).isEqualTo(few);
        assertThat(statementsOfLastPrices(List.of(id(pricedProduct(MANY)), products.getFirst()))).isEqualTo(few);
    }

    @Test // FM-PR-5: passing over latest prices that cannot be shown reads the others at once, not one by one
    void lastPrices_passingOver_needNoStatementPerProductOrPrice() throws Exception {
        long few = statementsOfLastPrices(productsWithAVanishingPrice(FEW, FEW));

        assertThat(few).isEqualTo(LAST_PRICE_STATEMENTS + PASSING_OVER_STATEMENTS);
        assertThat(statementsOfLastPrices(productsWithAVanishingPrice(MANY, FEW))).isEqualTo(few);
        assertThat(statementsOfLastPrices(productsWithAVanishingPrice(FEW, MANY))).isEqualTo(few);
    }

    private long statementsOfLastPrices(List<Long> products) throws Exception {
        return statementsOf(() -> assertThat(priceHistories.lastPrices(products, null)).hasSize(products.size()));
    }

    private long state() throws Exception {
        return id(api.create(MasterDataClient.STATES, body("name", unique("State"), "color", "#112233", "active",
                true)));
    }
}
