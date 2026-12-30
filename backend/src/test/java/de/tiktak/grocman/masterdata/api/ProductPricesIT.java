package de.tiktak.grocman.masterdata.api;

import static de.tiktak.grocman.masterdata.api.MasterDataClient.READER;
import static de.tiktak.grocman.masterdata.api.MasterDataClient.STOCK_READER;
import static de.tiktak.grocman.masterdata.api.MasterDataClient.STORES;
import static de.tiktak.grocman.masterdata.api.MasterDataClient.WRITER;
import static de.tiktak.grocman.masterdata.api.MasterDataClient.body;
import static de.tiktak.grocman.masterdata.api.MasterDataClient.unique;
import static de.tiktak.grocman.masterdata.api.PriceApi.number;
import static de.tiktak.grocman.masterdata.api.PriceApi.path;
import static de.tiktak.grocman.masterdata.api.ProductFixtures.PRODUCTS;
import static de.tiktak.grocman.masterdata.api.ProductFixtures.id;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.tiktak.grocman.common.domain.BaseEntity;
import de.tiktak.grocman.masterdata.domain.PriceDraft;
import de.tiktak.grocman.masterdata.domain.PriceSource;
import de.tiktak.grocman.masterdata.domain.ProductPriceService;
import de.tiktak.grocman.masterdata.domain.ShippedUnit;
import de.tiktak.grocman.masterdata.domain.UnitService;
import de.tiktak.grocman.masterdata.persistence.ProductPriceRepository;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.TestUsers;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Price entries through the API (FM-PR-1, FM-PR-3, FM-PR-4, FM-PR-8, FM-PR-9). */
@IntegrationTest
class ProductPricesIT {

    private static final String CONVERSIONS = "/api/v1/unit-conversions";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JsonMapper json;

    @Autowired
    private UnitService units;

    @Autowired
    private ProductPriceService service;

    @Autowired
    private ProductPriceRepository rows;

    @Autowired
    private TestUsers users;

    @Autowired
    private PlatformTransactionManager transactions;

    private MasterDataClient api;
    private ProductFixtures fixtures;
    private PriceApi prices;

    @BeforeEach
    void setUp() {
        api = new MasterDataClient(mvc, json);
        fixtures = new ProductFixtures(api, units);
        prices = new PriceApi(api, fixtures);
    }

    private JsonNode barcode(JsonNode product, Object... namesAndValues) throws Exception {
        return api.create(PRODUCTS + "/" + id(product) + "/barcodes",
                ProductFixtures.with(body("barcode", "P-" + UUID.randomUUID()), namesAndValues));
    }

    /** An entry of another source, as a later module records it. */
    private JsonNode recorded(JsonNode product, PriceSource source) throws Exception {
        TransactionTemplate caller = new TransactionTemplate(transactions);
        caller.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        long id = caller.execute(status -> service.record(id(product), source, new PriceDraft(
                LocalDate.parse(PriceApi.DAY), null, BigDecimal.TWO, BigDecimal.ONE, fixtures.unit(ShippedUnit.GRAM),
                null, false, null))).id();
        return api.getJson(path(product) + "/" + id);
    }

    private void assertRefused(ResultActions result, String code) throws Exception {
        result.andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.code").value(code))
                .andExpect(jsonPath("$.detail").isNotEmpty());
    }

    private static void assertConflict(ResultActions result, String code) throws Exception {
        result.andExpect(status().isConflict()).andExpect(jsonPath("$.code").value(code));
    }

    @Test // FM-PR-1, FM-PR-3, W04.9: everything entered comes back, with the price per stock unit
    void create_returnsTheEntry() throws Exception {
        JsonNode product = fixtures.createProduct();
        JsonNode store = fixtures.store();
        JsonNode barcode = barcode(product);

        ResultActions result = prices.tryCreate(product, "storeId", id(store), "productBarcodeId", id(barcode),
                "discounted", true, "note", " leaflet ");
        JsonNode price = api.expect(result, 201);

        result.andExpect(header().string("Location", path(product, price)));
        assertThat(price.get("date").asString()).isEqualTo(PriceApi.DAY);
        assertThat(number(price.get("pricePerUnit"))).isEqualTo("0.004");
        assertThat(id(price.get("unit"))).isEqualTo(fixtures.unit(ShippedUnit.GRAM));
        assertThat(result.andReturn().getResponse().getContentAsString()).contains("\"stockAmount\":500,");
        assertThat(number(price.get("packPrice"))).isEqualTo("2");
        assertThat(number(price.get("packAmount"))).isEqualTo("500");
        assertThat(id(price.get("packUnit"))).isEqualTo(fixtures.unit(ShippedUnit.GRAM));
        assertThat(price.get("store").get("name")).isEqualTo(store.get("name"));
        assertThat(price.get("store").get("color").asString()).isEqualTo("#336699");
        assertThat(price.get("barcode").get("barcode")).isEqualTo(barcode.get("barcode"));
        assertThat(price.get("source").asString()).isEqualTo("MANUAL");
        assertThat(price.get("discounted").asBoolean()).isTrue();
        assertThat(price.get("excluded").asBoolean()).isFalse();
        assertThat(price.get("note").asString()).isEqualTo("leaflet");
        assertThat(api.getJson(path(product, price))).isEqualTo(price);
    }

    @Test // FM-PR-1: the smallest entry: no store, not discounted
    void create_withoutOptionalProperties() throws Exception {
        JsonNode price = prices.create(fixtures.createProduct());

        assertThat(price.has("store")).isFalse();
        assertThat(price.has("barcode")).isFalse();
        assertThat(price.has("note")).isFalse();
        assertThat(price.get("discounted").asBoolean()).isFalse();
    }

    @Test // FM-PR-1, FM-U-3: the price per stock unit follows from the conversions, rounded once half up
    void pricePerUnit_isConvertedToTheStockUnit() throws Exception {
        JsonNode inKilograms = fixtures.createProduct("stockUnitId", fixtures.unit(ShippedUnit.KILOGRAM));
        assertThat(number(prices.create(inKilograms, "packPrice", 1.29, "packAmount", 350).get("pricePerUnit")))
                .isEqualTo("3.6857");

        JsonNode inGrams = fixtures.createProduct();
        assertThat(number(prices.create(inGrams, "packPrice", 0.25, "packAmount", 1000).get("pricePerUnit")))
                .isEqualTo("0.0003");
    }

    @Test // FM-U-3, FM-P-4: the content of the package counts for the entry that names its barcode
    void pricePerUnit_usesTheContentOfTheBarcode() throws Exception {
        long pack = fixtures.unit(ShippedUnit.PACKAGE);
        JsonNode product = fixtures.createProduct("purchaseUnitId", pack);
        JsonNode barcode = barcode(product, "amount", 400, "unitId", fixtures.unit(ShippedUnit.GRAM));

        JsonNode price = prices.create(product, "packAmount", 1, "packUnitId", pack, "productBarcodeId",
                id(barcode));

        assertThat(number(price.get("pricePerUnit"))).isEqualTo("0.005");
        assertThat(number(price.get("stockAmount"))).isEqualTo("400");
        assertRefused(prices.tryCreate(product, "packAmount", 1, "packUnitId", pack), "CONVERSION_NOT_FOUND");
    }

    @Test // FM-PR-1: a free item has a price of 0; one that would only be rounded to 0 or not fit is refused
    void pricePerUnit_outOfRange() throws Exception {
        JsonNode product = fixtures.createProduct();
        assertThat(number(prices.create(product, "packPrice", 0).get("pricePerUnit"))).isEqualTo("0");
        assertThat(number(prices.create(product, "packPrice", 0.05, "packAmount", 1000).get("pricePerUnit")))
                .isEqualTo("0.0001");
        fixtures.assertViolations(prices.tryCreate(product, "packPrice", 0.04, "packAmount", 1000),
                "packPrice:PRICE_OUT_OF_RANGE");

        BigDecimal largest = new BigDecimal("99999999.9999");
        assertThat(new BigDecimal(prices.create(product, "packPrice", largest, "packAmount", 1).get("pricePerUnit")
                .asString())).isEqualByComparingTo(largest);
        fixtures.assertViolations(prices.tryCreate(product, "packPrice", largest, "packAmount", 0.5),
                "packPrice:PRICE_OUT_OF_RANGE");
    }

    @Test // FM-PR-1: so is a package whose content cannot be stored in the stock unit
    void stockAmount_outOfRange() throws Exception {
        long gram = fixtures.unit(ShippedUnit.GRAM);
        JsonNode inKilograms = fixtures.createProduct("stockUnitId", fixtures.unit(ShippedUnit.KILOGRAM));
        assertThat(number(prices.create(inKilograms, "packAmount", new BigDecimal("0.05")).get("stockAmount")))
                .isEqualTo("0.00005");
        JsonNode inLargePackages = fixtures.createProduct("stockUnitId", fixtures.unit(ShippedUnit.PACKAGE));
        convertPackage(inLargePackages, 999_999, ShippedUnit.KILOGRAM);
        assertThat(number(prices.create(inLargePackages, "packPrice", 0, "packAmount", new BigDecimal("0.1"))
                .get("stockAmount"))).isEqualTo("0.0000000001");
        fixtures.assertViolations(prices.tryCreate(inLargePackages, "packPrice", 0, "packAmount",
                new BigDecimal("0.01")), "packPrice:PRICE_OUT_OF_RANGE");

        JsonNode inGrams = fixtures.createProduct("stockUnitId", gram);
        fixtures.assertViolations(prices.tryCreate(inGrams, "packPrice", 99999999, "packAmount",
                new BigDecimal("99999999999"), "packUnitId", fixtures.unit(ShippedUnit.KILOGRAM)),
                "packPrice:PRICE_OUT_OF_RANGE");
        fixtures.assertViolations(prices.tryCreate(inGrams, "packPrice", 0, "packAmount",
                new BigDecimal("99999999999"), "packUnitId", fixtures.unit(ShippedUnit.KILOGRAM)),
                "packPrice:PRICE_OUT_OF_RANGE");
    }

    @Test // FM-PR-3: what is required, and every limit of a value
    void create_validatesTheValues() throws Exception {
        JsonNode product = fixtures.createProduct();

        fixtures.assertViolations(api.postJson(path(product), body(), WRITER), "date:NOT_NULL", "packPrice:NOT_NULL",
                "packAmount:NOT_NULL", "packUnitId:NOT_NULL");
        fixtures.assertViolations(prices.tryCreate(product, "packPrice", -1, "packAmount", 0, "note",
                "n".repeat(501)), "packPrice:POSITIVE_OR_ZERO", "packAmount:POSITIVE", "note:SIZE");
        fixtures.assertViolations(prices.tryCreate(product, "packPrice", new BigDecimal("1.23456")),
                "packPrice:PRICE");
    }

    @Test // FM-PR-3: every reference that cannot be used is named at once
    void create_validatesTheReferences() throws Exception {
        JsonNode product = fixtures.createProduct();
        fixtures.assertViolations(prices.tryCreate(product, "storeId", -1, "packUnitId", -1, "productBarcodeId", -1),
                "storeId:UNKNOWN_ID", "packUnitId:UNIT_UNKNOWN", "productBarcodeId:UNKNOWN_ID");

        JsonNode foreign = barcode(fixtures.createProduct());
        JsonNode store = fixtures.store();
        fixtures.deactivate(STORES + "/" + id(store));
        fixtures.assertViolations(prices.tryCreate(product, "storeId", id(store), "productBarcodeId", id(foreign)),
                "storeId:REFERENCE_INACTIVE", "productBarcodeId:BARCODE_NOT_OF_PRODUCT");
        api.postJson(PRODUCTS + "/-1/prices", prices.price(), WRITER).andExpect(status().isNotFound());
    }

    @Test // FM-PR-3: a change of the price calculates the price per unit; what is not sent stays
    void patch_changesWhatIsSent() throws Exception {
        JsonNode product = fixtures.createProduct();
        JsonNode created = prices.create(product, "storeId", id(fixtures.store()), "note", "leaflet");

        JsonNode changed = prices.patch(product, created, "packPrice", 3, "date", "2024-05-11");

        assertThat(number(changed.get("pricePerUnit"))).isEqualTo("0.006");
        assertThat(changed.get("date").asString()).isEqualTo("2024-05-11");
        assertThat(changed.get("store")).isEqualTo(created.get("store"));
        assertThat(changed.get("note")).isEqualTo(created.get("note"));
        assertThat(changed.get("version").asLong()).isGreaterThan(created.get("version").asLong());

        JsonNode cleared = prices.patch(product, changed, "storeId", null, "note", null, "discounted", true);
        assertThat(cleared.has("store")).isFalse();
        assertThat(cleared.has("note")).isFalse();
        assertThat(cleared.get("discounted").asBoolean()).isTrue();
    }

    @Test // FM-PR-3: the package can be corrected and cleared as well
    void patch_changesThePackage() throws Exception {
        JsonNode product = fixtures.createProduct();
        JsonNode barcode = barcode(product);
        JsonNode created = prices.create(product);

        JsonNode changed = prices.patch(product, created, "packAmount", 1, "packUnitId",
                fixtures.unit(ShippedUnit.KILOGRAM), "productBarcodeId", id(barcode));
        assertThat(number(changed.get("pricePerUnit"))).isEqualTo("0.002");
        assertThat(id(changed.get("barcode"))).isEqualTo(id(barcode));

        assertThat(prices.patch(product, changed, "productBarcodeId", null).has("barcode")).isFalse();
    }

    @Test // FM-PR-3: the rules of a new entry hold for a change; required values cannot be cleared
    void patch_validates() throws Exception {
        JsonNode product = fixtures.createProduct();
        JsonNode created = prices.create(product);

        fixtures.assertViolations(prices.tryPatch(product, created, "date", null, "packPrice", null, "packAmount",
                null, "packUnitId", null, "discounted", null, "excluded", null), "date:NOT_NULL",
                "packPrice:NOT_NULL", "packAmount:NOT_NULL", "packUnitId:NOT_NULL", "discounted:NOT_NULL",
                "excluded:NOT_NULL");
        fixtures.assertViolations(prices.tryPatch(product, created, "date", "9999-12-31", "storeId", -1),
                "date:DATE_IN_FUTURE", "storeId:UNKNOWN_ID");
        fixtures.assertViolations(prices.tryPatch(product, created, "packPrice", 0.01),
                "packPrice:PRICE_OUT_OF_RANGE");
        assertRefused(prices.tryPatch(product, created, "packUnitId", fixtures.unit(ShippedUnit.LITRE)),
                "CONVERSION_NOT_FOUND");
        assertThat(api.getJson(path(product, created))).isEqualTo(created);
    }

    @Test // FM-PR-3: an entry keeps a store that is inactive by now
    void patch_keepsAnInactiveStore() throws Exception {
        JsonNode product = fixtures.createProduct();
        JsonNode store = fixtures.store();
        JsonNode created = prices.create(product, "storeId", id(store));
        fixtures.deactivate(STORES + "/" + id(store));

        assertThat(id(prices.patch(product, created, "note", "x", "storeId", id(store)).get("store")))
                .isEqualTo(id(store));
    }

    private JsonNode convertPackage(JsonNode product, int factor, ShippedUnit unit) throws Exception {
        return api.create(CONVERSIONS, body("productId", id(product), "fromUnitId",
                fixtures.unit(ShippedUnit.PACKAGE), "toUnitId", fixtures.unit(unit), "factor", factor));
    }

    @Test // FM-PR-8, FM-PR-3: a corrected price keeps what the package held; another package is converted anew
    void patch_keepsTheContentOfTheSamePackage() throws Exception {
        long pack = fixtures.unit(ShippedUnit.PACKAGE);
        JsonNode product = fixtures.createProduct();
        JsonNode conversion = convertPackage(product, 500, ShippedUnit.GRAM);
        JsonNode price = prices.create(product, "packPrice", 1.29, "packAmount", 1, "packUnitId", pack);
        api.expect(api.putJson(CONVERSIONS + "/" + id(conversion), body("fromUnitId", pack, "toUnitId",
                fixtures.unit(ShippedUnit.GRAM), "factor", 430, "version", conversion.get("version").asLong()),
                WRITER), 200);

        JsonNode unchanged = prices.patch(product, price, "packPrice", 1.29, "packAmount", 1, "packUnitId", pack,
                "productBarcodeId", null);
        assertThat(unchanged).isEqualTo(price);
        JsonNode corrected = prices.patch(product, price, "packPrice", 2.29);
        assertThat(number(corrected.get("stockAmount"))).isEqualTo("500");
        assertThat(number(corrected.get("pricePerUnit"))).isEqualTo("0.0046");

        JsonNode doubled = prices.patch(product, corrected, "packAmount", 2);
        assertThat(number(doubled.get("stockAmount"))).isEqualTo("860");
        assertThat(number(doubled.get("pricePerUnit"))).isEqualTo("0.0027");
    }

    @Test // FM-PR-3: another barcode alone is another package, in both directions
    void patch_ofTheBarcodeAlone_convertsAnew() throws Exception {
        long pack = fixtures.unit(ShippedUnit.PACKAGE);
        JsonNode product = fixtures.createProduct("purchaseUnitId", pack);
        convertPackage(product, 500, ShippedUnit.GRAM);
        long barcode = id(barcode(product, "amount", 400, "unitId", fixtures.unit(ShippedUnit.GRAM)));
        JsonNode created = prices.create(product, "packAmount", 1, "packUnitId", pack, "productBarcodeId", barcode);
        assertThat(number(created.get("stockAmount"))).isEqualTo("400");

        JsonNode without = prices.patch(product, created, "productBarcodeId", null);
        assertThat(number(without.get("stockAmount"))).isEqualTo("500");
        assertThat(without.get("version").asLong()).isEqualTo(created.get("version").asLong() + 1);

        JsonNode again = prices.patch(product, without, "productBarcodeId", barcode);
        assertThat(number(again.get("stockAmount"))).isEqualTo("400");
    }

    @Test // FM-PR-8, FM-PR-3: a typo is corrected although the barcode that knew the content is deleted
    void patch_ofThePrice_afterTheBarcodeIsDeleted() throws Exception {
        long pack = fixtures.unit(ShippedUnit.PACKAGE);
        JsonNode product = fixtures.createProduct("purchaseUnitId", pack);
        JsonNode barcode = barcode(product, "amount", 400, "unitId", fixtures.unit(ShippedUnit.GRAM));
        JsonNode created = prices.create(product, "packPrice", 12, "packAmount", 1, "packUnitId", pack,
                "productBarcodeId", id(barcode));
        api.deleteAs(PRODUCTS + "/" + id(product) + "/barcodes/" + id(barcode), barcode.get("version").asLong(),
                WRITER).andExpect(status().isNoContent());
        JsonNode orphaned = api.getJson(path(product, created));

        JsonNode corrected = prices.patch(product, orphaned, "packPrice", 1.2);

        assertThat(number(corrected.get("stockAmount"))).isEqualTo("400");
        assertThat(number(corrected.get("pricePerUnit"))).isEqualTo("0.003");
        assertRefused(prices.tryPatch(product, corrected, "packAmount", 2), "CONVERSION_NOT_FOUND");
    }

    @Test // FM-PR-6, FM-PR-8: only another package moves an entry to the present stock unit
    void patch_afterAChangeOfTheStockUnit() throws Exception {
        JsonNode product = fixtures.createProduct();
        JsonNode created = prices.create(product);
        long kilogram = fixtures.unit(ShippedUnit.KILOGRAM);
        api.expect(api.putJson(PRODUCTS + "/" + id(product), fixtures.update(product, "stockUnitId", kilogram),
                WRITER), 200);

        JsonNode noted = prices.patch(product, created, "note", "leaflet");
        assertThat(noted.get("unit")).isEqualTo(created.get("unit"));
        assertThat(noted.get("pricePerUnit")).isEqualTo(created.get("pricePerUnit"));

        JsonNode corrected = prices.patch(product, noted, "packPrice", 3);
        assertThat(corrected.get("unit")).isEqualTo(created.get("unit"));
        assertThat(number(corrected.get("stockAmount"))).isEqualTo("500");
        assertThat(number(corrected.get("pricePerUnit"))).isEqualTo("0.006");

        JsonNode larger = prices.patch(product, corrected, "packAmount", 750);
        assertThat(id(larger.get("unit"))).isEqualTo(kilogram);
        assertThat(number(larger.get("stockAmount"))).isEqualTo("0.75");
        assertThat(number(larger.get("pricePerUnit"))).isEqualTo("4");
    }

    @Test // FM-PR-3
    void delete_removesTheEntry() throws Exception {
        JsonNode product = fixtures.createProduct();
        JsonNode price = prices.create(product);

        api.deleteAs(path(product, price), 0, WRITER).andExpect(status().isNoContent());

        api.getAs(path(product, price), READER).andExpect(status().isNotFound());
        api.deleteAs(path(product, price), 0, WRITER).andExpect(status().isNotFound());
    }

    @ParameterizedTest // FM-PR-3, FM-PR-4: entries of the other sources can be excluded, nothing else
    @EnumSource(value = PriceSource.class, names = "MANUAL", mode = EnumSource.Mode.EXCLUDE)
    void otherSources_canOnlyBeExcluded(PriceSource source) throws Exception {
        JsonNode product = fixtures.createProduct();
        JsonNode price = recorded(product, source);
        assertThat(price.get("source").asString()).isEqualTo(source.name());

        for (Object[] change : List.of(new Object[] {"date", "2024-01-01"}, new Object[] {"storeId", null},
                new Object[] {"packPrice", 1}, new Object[] {"packAmount", 1},
                new Object[] {"packUnitId", fixtures.unit(ShippedUnit.GRAM)},
                new Object[] {"productBarcodeId", null}, new Object[] {"discounted", true},
                new Object[] {"note", "x", "excluded", true})) {
            assertRefused(prices.tryPatch(product, price, change), "PRICE_NOT_MANUAL");
        }
        assertRefused(api.deleteAs(path(product, price), 0, WRITER), "PRICE_NOT_MANUAL");

        JsonNode excluded = prices.patch(product, price, "excluded", true);
        assertThat(excluded.get("excluded").asBoolean()).isTrue();
        assertThat(prices.patch(product, excluded, "excluded", false).get("excluded").asBoolean()).isFalse();
    }

    @Test // FM-PR-4: also for entries by hand, together with another change
    void manualEntry_canBeExcluded() throws Exception {
        JsonNode product = fixtures.createProduct();

        JsonNode excluded = prices.patch(product, prices.create(product), "excluded", true, "note", "typo");

        assertThat(excluded.get("excluded").asBoolean()).isTrue();
        assertThat(excluded.get("note").asString()).isEqualTo("typo");
    }

    @Test // API-C-6: a stale version is a conflict, a missing one is refused; If-Match works as well
    void changes_checkTheVersion() throws Exception {
        JsonNode product = fixtures.createProduct();
        JsonNode stale = prices.create(product);
        JsonNode current = prices.patch(product, stale, "excluded", true);

        assertConflict(prices.tryPatch(product, stale, "excluded", false), "CONCURRENT_MODIFICATION");
        assertConflict(api.deleteAs(path(product, stale), 0, WRITER), "CONCURRENT_MODIFICATION");
        api.patchJson(path(product, stale), body("excluded", false), WRITER).andExpect(status().isBadRequest());
        mvc.perform(delete(path(product, stale)).with(WRITER)).andExpect(status().isBadRequest());

        String tag = "\"" + current.get("version").asLong() + "\"";
        JsonNode included = api.expect(mvc.perform(patch(path(product, stale)).with(WRITER).header("If-Match", tag)
                .contentType(MediaType.APPLICATION_JSON).content("{\"excluded\":false}")), 200);
        mvc.perform(delete(path(product, stale)).with(WRITER).header("If-Match", "\""
                + included.get("version").asLong() + "\"")).andExpect(status().isNoContent());
    }

    @Test // FM-PR-1: an entry is found only under its own product
    void entryOfAnotherProduct_isNotFound() throws Exception {
        JsonNode product = fixtures.createProduct();
        JsonNode other = fixtures.createProduct();
        JsonNode price = prices.create(product);

        api.getAs(path(other, price), READER).andExpect(status().isNotFound());
        prices.tryPatch(other, price, "excluded", true).andExpect(status().isNotFound());
        api.deleteAs(path(other, price), 0, WRITER).andExpect(status().isNotFound());
        api.getAs(PRODUCTS + "/-1/prices", READER).andExpect(status().isNotFound());
    }

    @Test // FM-PR-8: a dish has no prices; those of a product that became one are hidden and kept
    void dish_hasNoPrices() throws Exception {
        JsonNode dish = fixtures.createProduct("kind", "DISH");
        assertRefused(prices.tryCreate(dish), "DISH_HAS_NO_PRICES");
        assertThat(prices.everything(dish).get("entries")).isEmpty();

        JsonNode product = fixtures.createProduct();
        JsonNode price = prices.create(product);
        JsonNode cooked = changeKind(product, "DISH");
        assertThat(prices.everything(product).get("entries")).isEmpty();
        assertThat(prices.everything(product).has("statistics")).isFalse();
        assertRefused(api.getAs(path(product, price), READER), "DISH_HAS_NO_PRICES");
        assertRefused(prices.tryPatch(product, price, "excluded", true), "DISH_HAS_NO_PRICES");
        assertRefused(api.deleteAs(path(product, price), 0, WRITER), "DISH_HAS_NO_PRICES");

        changeKind(cooked, "FOOD");
        assertThat(PriceApi.ids(prices.everything(product))).containsExactly(id(price));
    }

    private JsonNode changeKind(JsonNode product, String kind) throws Exception {
        return api.expect(api.putJson(PRODUCTS + "/" + id(product), fixtures.update(product, "kind", kind), WRITER),
                200);
    }

    @Test // FM-PR-8, FM-P-8: an inactive product keeps its history and can get prices
    void inactiveProduct_hasPrices() throws Exception {
        JsonNode product = fixtures.createProduct();
        JsonNode before = prices.create(product);
        fixtures.deactivate(PRODUCTS + "/" + id(product));

        JsonNode after = prices.create(product);

        assertThat(PriceApi.ids(prices.everything(product))).containsExactly(id(before), id(after));
    }

    @Test // FM-PR-8, FM-P-8: prices do not keep a product, whatever their source; they go with it
    void productDeletion_takesThePrices() throws Exception {
        JsonNode product = fixtures.createProduct();
        prices.create(product, "productBarcodeId", id(barcode(product)));
        recorded(product, PriceSource.PURCHASE);

        api.deleteAs(PRODUCTS + "/" + id(product), product.get("version").asLong(), WRITER)
                .andExpect(status().isNoContent());

        assertThat(rows.findByProductId(id(product))).isEmpty();
    }

    @Test // FM-PR-8: a price outlives the barcode of its package
    void barcodeDeletion_keepsThePrice() throws Exception {
        JsonNode product = fixtures.createProduct();
        JsonNode barcode = barcode(product);
        JsonNode price = prices.create(product, "productBarcodeId", id(barcode));

        api.deleteAs(PRODUCTS + "/" + id(product) + "/barcodes/" + id(barcode), barcode.get("version").asLong(),
                WRITER).andExpect(status().isNoContent());

        JsonNode kept = api.getJson(path(product, price));
        assertThat(kept.has("barcode")).isFalse();
        assertThat(kept.get("pricePerUnit")).isEqualTo(price.get("pricePerUnit"));
    }

    @Test // FM-PR-8, W10.1: a store with prices is not deleted, so that no price loses its store
    void store_isUsedByItsPrices() throws Exception {
        JsonNode product = fixtures.createProduct();
        JsonNode store = fixtures.store();
        JsonNode price = prices.create(product, "storeId", id(store));
        String storePath = STORES + "/" + id(store);

        api.getAs(storePath, READER).andExpect(jsonPath("$.usage.total").value(1));
        assertConflict(api.deleteAs(storePath, 0, WRITER), "STORE_IN_USE");
        api.deleteAs(path(product, price), 0, WRITER).andExpect(status().isNoContent());
        api.deleteAs(storePath, 0, WRITER).andExpect(status().isNoContent());
    }

    @Test // FM-U-5: neither the unit of the package nor an earlier stock unit is deleted
    void units_areUsedByPrices() throws Exception {
        JsonNode bag = api.create("/api/v1/units", ProductFixtures.with(UnitApi.unit(unique("Bag"),
                UnitApi.unique("b")), "kind", "PACKAGE"));
        JsonNode product = fixtures.createProduct("stockUnitId", id(bag));
        prices.create(product, "packAmount", 1, "packUnitId", id(bag));
        api.expect(api.putJson(PRODUCTS + "/" + id(product), fixtures.update(product, "stockUnitId",
                fixtures.unit(ShippedUnit.GRAM)), WRITER), 200);

        api.getAs("/api/v1/units/" + id(bag), READER).andExpect(jsonPath("$.usageCount").value(1));
        assertConflict(api.deleteAs("/api/v1/units/" + id(bag), 0, WRITER), "UNIT_IN_USE");
    }

    @Test // FM-PR-9: reading needs MASTERDATA_READ, entering and excluding MASTERDATA_WRITE
    void permissions_perEndpoint() throws Exception {
        assertPermissions(READER, STOCK_READER, WRITER);
    }

    @Test // FM-PR-9, Q-SEC-3: the same with a token
    void permissions_withAToken() throws Exception {
        assertPermissions(users.tokenWithPermissions(Permission.MASTERDATA_READ),
                users.tokenWithPermissions(Permission.STOCK_READ),
                users.tokenWithPermissions(Permission.MASTERDATA_WRITE));
    }

    private void assertPermissions(RequestPostProcessor reader, RequestPostProcessor outsider,
            RequestPostProcessor writer) throws Exception {
        JsonNode product = fixtures.createProduct();
        JsonNode price = prices.create(product);
        String entry = path(product, price);
        for (String readable : List.of(path(product), entry)) {
            api.getAs(readable, reader).andExpect(status().isOk());
            api.getAs(readable, outsider).andExpect(status().isForbidden());
        }
        for (RequestPostProcessor refused : List.of(reader, outsider)) {
            api.postJson(path(product), prices.price(), refused).andExpect(status().isForbidden());
            api.patchJson(entry, body("excluded", true, "version", 0), refused).andExpect(status().isForbidden());
            api.deleteAs(entry, 0, refused).andExpect(status().isForbidden());
        }
        api.expect(api.postJson(path(product), prices.price(), writer), 201);
        JsonNode excluded = api.expect(api.patchJson(entry, body("excluded", true, "version", 0), writer), 200);
        api.deleteAs(entry, excluded.get("version").asLong(), writer).andExpect(status().isNoContent());
    }

    @Test // FM-PR-1: the audit columns are those of every entity
    void entry_isAudited() throws Exception {
        JsonNode price = prices.create(fixtures.createProduct());

        assertThat(rows.findById(id(price)).map(BaseEntity::getCreatedBy)).contains(TestUsers.SYNTHETIC_USER_ID);
    }
}
