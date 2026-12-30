package de.tiktak.grocman.masterdata.api;

import static de.tiktak.grocman.masterdata.api.MasterDataClient.OUTSIDER;
import static de.tiktak.grocman.masterdata.api.MasterDataClient.READER;
import static de.tiktak.grocman.masterdata.api.MasterDataClient.STORES;
import static de.tiktak.grocman.masterdata.api.MasterDataClient.WRITER;
import static de.tiktak.grocman.masterdata.api.MasterDataClient.body;
import static de.tiktak.grocman.masterdata.api.MasterDataClient.unique;
import static de.tiktak.grocman.masterdata.api.MasterDataClient.withVersion;
import static de.tiktak.grocman.masterdata.api.ProductFixtures.PRODUCTS;
import static de.tiktak.grocman.masterdata.api.ProductFixtures.id;
import static de.tiktak.grocman.masterdata.api.ProductFixtures.with;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.masterdata.domain.ShippedUnit;
import de.tiktak.grocman.masterdata.domain.UnitService;
import de.tiktak.grocman.testsupport.IntegrationTest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Barcodes with the content of their package, the conversion they keep, and the search for a code (FM-P-4). */
@IntegrationTest
class BarcodesIT {

    private static final String BARCODES = "/api/v1/barcodes/";
    private static final String CONVERSIONS = "/api/v1/unit-conversions";
    private static final String UNITS = "/api/v1/units";
    private static final int PARALLEL_REQUESTS = 6;

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JsonMapper json;

    @Autowired
    private UnitService units;

    private MasterDataClient api;
    private ProductFixtures fixtures;

    @BeforeEach
    void setUp() {
        api = new MasterDataClient(mvc, json);
        fixtures = new ProductFixtures(api, units);
    }

    private static String code() {
        return "T-" + UUID.randomUUID().toString().substring(0, 13).toUpperCase();
    }

    private static String barcodes(JsonNode product) {
        return PRODUCTS + "/" + id(product) + "/barcodes";
    }

    /** A product in grams that is bought in packages. */
    private JsonNode packaged(Object... namesAndValues) throws Exception {
        List<Object> all = new ArrayList<>(List.of("purchaseUnitId", fixtures.unit(ShippedUnit.PACKAGE)));
        Collections.addAll(all, namesAndValues);
        return fixtures.createProduct(all.toArray());
    }

    private Map<String, Object> grams(String code, Object amount) {
        return body("barcode", code, "amount", amount, "unitId", fixtures.unit(ShippedUnit.GRAM));
    }

    private List<JsonNode> conversions(JsonNode product) throws Exception {
        return api.list(CONVERSIONS + "?productId=" + id(product));
    }

    // --- fields -------------------------------------------------------------------------------------------------

    @Test // FM-P-4, W04.4: every field is stored, read, replaced and deleted
    void barcode_lifecycle() throws Exception {
        JsonNode product = packaged();
        JsonNode store = fixtures.store();
        String code = code();
        Map<String, Object> request = with(grams(" " + code + " ", 500), "storeId", id(store), "lastPrice", 1.2345,
                "note", " Family\npack ");

        JsonNode created = api.expect(api.postJson(barcodes(product), request, WRITER)
                .andExpect(header().string(HttpHeaders.LOCATION, startsWith(barcodes(product) + "/")))
                .andExpect(jsonPath("$.length()").value(8)), 201);

        String path = barcodes(product) + "/" + id(created);
        assertThat(api.getJson(path)).isEqualTo(created);
        assertThat(created.get("barcode").asString()).isEqualTo(code);
        assertThat(created.get("version").asLong()).isZero();
        assertThat(created.get("amount").decimalValue()).isEqualByComparingTo("500");
        assertThat(id(created.get("unit"))).isEqualTo(fixtures.unit(ShippedUnit.GRAM));
        assertThat(created.get("store").get("name")).isEqualTo(store.get("name"));
        assertThat(created.get("lastPrice").decimalValue()).isEqualByComparingTo("1.2345");
        assertThat(created.get("note").asString()).isEqualTo("Family\npack");

        api.putJson(path, withVersion(body("barcode", code.toLowerCase()), 0), WRITER)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.barcode").value(code.toLowerCase()))
                .andExpect(jsonPath("$.length()").value(3)); // id, version, barcode: everything else is gone
        api.deleteAs(path, 1, WRITER).andExpect(status().isNoContent());
        api.getAs(path, READER).andExpect(status().isNotFound());
        api.getAs(BARCODES + code, READER).andExpect(status().isNotFound());
        assertThat(api.getJson(PRODUCTS + "/" + id(product)).get("version")).isEqualTo(product.get("version"));
    }

    @Test // FM-P-4: every violated rule is reported at its field
    void invalidBarcodes_areFieldErrors() throws Exception {
        String path = barcodes(packaged());
        long gram = fixtures.unit(ShippedUnit.GRAM);

        fixtures.assertViolations(api.postJson(path, body(), WRITER), "barcode:NOT_NULL");
        fixtures.assertViolations(api.postJson(path, body("barcode", "  "), WRITER), "barcode:REQUIRED");
        fixtures.assertViolations(api.postJson(path, body("barcode", "12/3", "amount", 5), WRITER),
                "barcode:BARCODE_INVALID", "unitId:CONTENT_INCOMPLETE");
        fixtures.assertViolations(api.postJson(path, body("barcode", "grocman:p:1", "unitId", gram), WRITER),
                "barcode:BARCODE_IS_LABEL", "amount:CONTENT_INCOMPLETE");
        fixtures.assertViolations(api.postJson(path, body("barcode", code(), "amount", 1, "unitId", -1, "storeId", -1),
                WRITER), "unitId:UNIT_UNKNOWN", "storeId:UNKNOWN_ID");
        fixtures.assertViolations(api.postJson(path, body("barcode", code(), "amount", 0, "unitId", gram, "lastPrice",
                -1, "note", "n".repeat(501)), WRITER), "amount:POSITIVE", "lastPrice:POSITIVE_OR_ZERO", "note:SIZE");
        fixtures.assertViolations(api.postJson(path, body("barcode", code(), "amount", 0.00001, "unitId", gram,
                "lastPrice", 123456789, "note", "a\u0000b"), WRITER), "amount:AMOUNT", "lastPrice:PRICE",
                "note:STORABLE_TEXT");
    }

    @Test // FM-P-8: an inactive unit or store is not chosen anew, but one chosen before stays
    void inactiveReferences_stayButAreNotChosen() throws Exception {
        JsonNode product = packaged();
        JsonNode store = fixtures.store();
        JsonNode barcode = api.create(barcodes(product), body("barcode", code(), "storeId", id(store)));
        fixtures.deactivate(STORES + "/" + id(store));

        api.putJson(barcodes(product) + "/" + id(barcode), withVersion(body("barcode", code(), "storeId", id(store)),
                0), WRITER).andExpect(status().isOk());
        fixtures.assertViolations(api.postJson(barcodes(product), body("barcode", code(), "storeId", id(store)),
                WRITER), "storeId:REFERENCE_INACTIVE");
    }

    @Test // FM-P-4: a code belongs to one product and stands there once, whatever its spelling
    void sameCode_isAFieldConflict() throws Exception {
        String upc = "0" + ThreadLocalRandom.current().nextLong(10_000_000_000L, 100_000_000_000L);
        JsonNode product = packaged();
        api.create(barcodes(product), body("barcode", upc));
        JsonNode other = api.create(barcodes(product), body("barcode", code()));

        for (JsonNode target : List.of(product, packaged())) {
            assertNotUnique(api.postJson(barcodes(target), body("barcode", "0" + upc), WRITER), "barcode");
        }
        assertNotUnique(api.putJson(barcodes(product) + "/" + id(other), withVersion(body("barcode", upc), 0), WRITER),
                "barcode");
        assertThat(api.getJson(BARCODES + "00" + upc).get("barcode").asString()).isEqualTo(upc);
    }

    private void assertNotUnique(ResultActions result, String... fields) throws Exception {
        result.andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCodes.BARCODE_NOT_UNIQUE))
                .andExpect(jsonPath("$.errors.length()").value(fields.length));
        for (int index = 0; index < fields.length; index++) {
            result.andExpect(jsonPath("$.errors[" + index + "].field").value(fields[index]))
                    .andExpect(jsonPath("$.errors[" + index + "].code").value(ErrorCodes.BARCODE_NOT_UNIQUE));
        }
    }

    @Test // FM-P-4: one code for several products at once: exactly one gets it
    void sameCodeInParallel_isStoredOnce() throws Exception {
        String code = code();
        List<JsonNode> products = List.of(packaged(), packaged());
        AtomicInteger next = new AtomicInteger();

        List<JsonNode> results = MasterDataClient.parallel(PARALLEL_REQUESTS, () -> api.read(api.postJson(
                barcodes(products.get(next.getAndIncrement() % products.size())), body("barcode", code), WRITER)));

        assertThat(results).filteredOn(result -> result.has("id")).hasSize(1);
        assertThat(results).filteredOn(result -> !result.has("id")).allSatisfy(result -> assertThat(
                result.get("code").asString()).isIn(ErrorCodes.BARCODE_NOT_UNIQUE,
                        ErrorCodes.CONCURRENT_MODIFICATION));
    }

    // --- the conversion of a barcode -----------------------------------------------------------------------------

    @Test // FM-P-4, FM-U-1: "1 purchase unit = content" is created, changed and removed with the content
    void conversion_followsTheContent() throws Exception {
        JsonNode product = packaged();
        JsonNode barcode = api.create(barcodes(product), grams(code(), 500));
        String path = barcodes(product) + "/" + id(barcode);

        JsonNode conversion = conversions(product).getFirst();
        assertThat(conversion.get("scope").asString()).isEqualTo("BARCODE");
        assertThat(conversion.get("product").get("name")).isEqualTo(product.get("name"));
        assertThat(id(conversion.get("barcode"))).isEqualTo(id(barcode));
        assertThat(conversion.get("barcode").get("name")).isEqualTo(barcode.get("barcode"));
        assertThat(id(conversion.get("fromUnit"))).isEqualTo(fixtures.unit(ShippedUnit.PACKAGE));
        assertThat(id(conversion.get("toUnit"))).isEqualTo(fixtures.unit(ShippedUnit.GRAM));
        assertThat(conversion.get("factor").decimalValue()).isEqualByComparingTo("500");
        assertThat(api.list(CONVERSIONS + "?barcodeId=" + id(barcode))).containsExactly(conversion);
        assertThat(api.list(CONVERSIONS + "?barcodeId=" + id(barcode) + "&scope=PRODUCT")).isEmpty();

        api.expect(api.putJson(path, withVersion(body("barcode", barcode.get("barcode").asString(), "amount", 1.5,
                "unitId", fixtures.unit(ShippedUnit.KILOGRAM)), 0), WRITER), 200);
        JsonNode changed = conversions(product).getFirst();
        assertThat(id(changed)).isEqualTo(id(conversion));
        assertThat(id(changed.get("toUnit"))).isEqualTo(fixtures.unit(ShippedUnit.KILOGRAM));
        assertThat(changed.get("factor").decimalValue()).isEqualByComparingTo("1.5");

        api.expect(api.putJson(path, withVersion(body("barcode", code()), 1), WRITER), 200);
        assertThat(conversions(product)).isEmpty();
        api.expect(api.putJson(path, withVersion(grams(code(), 250), 2), WRITER), 200);
        assertThat(conversions(product)).hasSize(1);
        api.deleteAs(path, 3, WRITER).andExpect(status().isNoContent());
        assertThat(conversions(product)).isEmpty();
    }

    @Test // FM-P-4: a changed purchase unit changes the conversions of every barcode of the product
    void conversion_followsThePurchaseUnit() throws Exception {
        JsonNode product = packaged();
        api.create(barcodes(product), grams(code(), 500));
        api.create(barcodes(product), grams(code(), 1000));
        api.create(barcodes(product), body("barcode", code()));
        String path = PRODUCTS + "/" + id(product);
        long can = fixtures.unit(ShippedUnit.CAN);

        JsonNode inCans = api.expect(api.putJson(path, fixtures.update(product, "purchaseUnitId", can), WRITER), 200);
        assertThat(conversions(product)).hasSize(2)
                .allSatisfy(conversion -> assertThat(id(conversion.get("fromUnit"))).isEqualTo(can));

        // bought in the stock unit, and by weight: "1 kg = 500 g" would be wrong
        JsonNode plain = api.expect(api.putJson(path, fixtures.update(inCans), WRITER), 200);
        assertThat(conversions(product)).isEmpty();
        JsonNode byWeight = api.expect(api.putJson(path, fixtures.update(plain, "purchaseUnitId",
                fixtures.unit(ShippedUnit.KILOGRAM)), WRITER), 200);
        assertThat(conversions(product)).isEmpty();
        api.expect(api.putJson(path, fixtures.update(byWeight, "purchaseUnitId", can), WRITER), 200);
        assertThat(conversions(product)).hasSize(2);
        assertThat(api.list(barcodes(product))).as("the content stays").filteredOn(entry -> entry.has("amount"))
                .hasSize(2);
    }

    @Test // FM-P-4, FM-U-1, D40: without a purchase unit a stock unit of kind PACKAGE takes its place, here a can
    void conversion_followsTheStockUnitWithoutPurchaseUnit() throws Exception {
        long can = fixtures.unit(ShippedUnit.CAN);
        long jar = fixtures.unit(ShippedUnit.JAR);
        long box = fixtures.unit(ShippedUnit.PACKAGE);
        JsonNode product = fixtures.createProduct("stockUnitId", can, "barcodes", List.of(grams(code(), 400)));
        api.create(barcodes(product), grams(code(), 800));
        String path = PRODUCTS + "/" + id(product);
        assertBoughtIn(product, can);

        assertPackageRequired(api.putJson(path, fixtures.update(product, "stockUnitId", jar), WRITER)); // FM-U-6
        JsonNode stocked = api.expect(api.putJson(path, fixtures.update(product, "stockUnitId", jar, "purchaseUnitId",
                can), WRITER), 200);
        assertBoughtIn(product, can);
        JsonNode inJars = api.expect(api.putJson(path, fixtures.update(stocked, "stockUnitId", jar), WRITER), 200);
        assertBoughtIn(product, jar);
        JsonNode inBoxes = api.expect(api.putJson(path, fixtures.update(inJars, "stockUnitId", jar, "purchaseUnitId",
                box), WRITER), 200);
        assertBoughtIn(product, box);
        JsonNode again = api.expect(api.putJson(path, fixtures.update(inBoxes, "stockUnitId", jar), WRITER), 200);
        assertBoughtIn(product, jar);
        long gram = fixtures.unit(ShippedUnit.GRAM);
        assertPackageRequired(api.putJson(path, fixtures.update(again, "stockUnitId", gram), WRITER));
        JsonNode inGrams = api.expect(api.putJson(path, fixtures.update(again, "stockUnitId", gram, "purchaseUnitId",
                jar), WRITER), 200);
        assertBoughtIn(product, jar);
        api.expect(api.putJson(path, fixtures.update(inGrams, "stockUnitId", gram), WRITER), 200);
        assertThat(conversions(product)).as("1 g is no package").isEmpty();
    }

    private void assertPackageRequired(ResultActions result) throws Exception {
        assertThat(api.expect(result, 422).at("/errors/0/code").asString()).isEqualTo("PACKAGE_UNIT_REQUIRED");
    }

    @Test // FM-P-4, D40: a stock unit of kind COUNT is no package; the conversions come and go with the purchase unit
    void conversion_ofAProductInPieces_needsAPurchaseUnit() throws Exception {
        long piece = fixtures.unit(ShippedUnit.PIECE);
        long bulb = fixtures.unit(ShippedUnit.BULB);
        JsonNode product = fixtures.createProduct("stockUnitId", piece, "purchaseUnitId", bulb, "barcodes",
                List.of(grams(code(), 600)));
        JsonNode barcode = api.create(barcodes(product), grams(code(), 300));
        String path = PRODUCTS + "/" + id(product);
        assertBoughtIn(product, bulb); // a purchase unit of kind COUNT counts

        JsonNode cleared = api.expect(api.putJson(path, fixtures.update(product, "stockUnitId", piece), WRITER), 200);
        assertThat(conversions(product)).isEmpty();
        api.expect(api.putJson(barcodes(product) + "/" + id(barcode), withVersion(grams(code(), 250), 0), WRITER),
                200);
        assertThat(conversions(product)).as("saving a barcode follows the same rule").isEmpty();

        api.expect(api.putJson(path, fixtures.update(cleared, "stockUnitId", piece, "purchaseUnitId", bulb), WRITER),
                200);
        assertBoughtIn(product, bulb);
    }

    private void assertBoughtIn(JsonNode product, long unitId) throws Exception {
        assertThat(conversions(product)).hasSize(2)
                .allSatisfy(conversion -> assertThat(id(conversion.get("fromUnit"))).isEqualTo(unitId));
    }

    @Test // FM-P-4, W07.1: after a changed kind of the unit, saving the product adds or removes the conversions
    void savedProduct_followsTheKindOfItsUnit() throws Exception {
        Map<String, Object> unit = UnitApi.unit(unique("Sack"), UnitApi.unique("s"));
        long sack = id(api.create(UNITS, unit)); // a weight
        JsonNode product = fixtures.createProduct("purchaseUnitId", sack, "barcodes", List.of(grams(code(), 400)));
        String path = PRODUCTS + "/" + id(product);
        assertThat(conversions(product)).isEmpty();

        api.expect(api.putJson(UNITS + "/" + sack, withVersion(with(unit, "kind", "PACKAGE"), 0), WRITER), 200);
        JsonNode saved = api.expect(api.putJson(path, fixtures.update(product, "purchaseUnitId", sack), WRITER), 200);
        List<JsonNode> added = conversions(product);
        assertThat(added).hasSize(1);
        JsonNode unchanged = api.expect(api.putJson(path, fixtures.update(saved, "purchaseUnitId", sack), WRITER),
                200);
        assertThat(conversions(product)).as("a conversion that fits is not touched").isEqualTo(added);

        api.expect(api.putJson(UNITS + "/" + sack, withVersion(with(unit, "kind", "WEIGHT"), 1), WRITER), 200);
        api.expect(api.putJson(path, fixtures.update(unchanged, "purchaseUnitId", sack), WRITER), 200);
        assertThat(conversions(product)).isEmpty();
    }

    @Test // FM-P-4: without packages there is no "1 purchase unit = content"
    void conversion_needsAUnitThatCountsPackages() throws Exception {
        for (ShippedUnit measure : List.of(ShippedUnit.KILOGRAM, ShippedUnit.LITRE, ShippedUnit.CUP)) {
            JsonNode product = fixtures.createProduct("purchaseUnitId", fixtures.unit(measure));
            api.create(barcodes(product), grams(code(), 500));
            assertThat(conversions(product)).as(measure.name()).isEmpty();
        }
        JsonNode inStockUnit = fixtures.createProduct();
        api.create(barcodes(inStockUnit), grams(code(), 500));
        assertThat(conversions(inStockUnit)).isEmpty();
        JsonNode sameUnit = packaged();
        api.create(barcodes(sameUnit), body("barcode", code(), "amount", 6, "unitId",
                fixtures.unit(ShippedUnit.PACKAGE)));
        assertThat(conversions(sameUnit)).isEmpty();
    }

    @Test // FM-P-4: such a conversion is read-only at /unit-conversions
    void conversionOfABarcode_isReadOnly() throws Exception {
        JsonNode product = packaged();
        api.create(barcodes(product), grams(code(), 500));
        String path = CONVERSIONS + "/" + id(conversions(product).getFirst());

        api.getJson(path);
        api.putJson(path, body("fromUnitId", fixtures.unit(ShippedUnit.PACKAGE), "toUnitId",
                fixtures.unit(ShippedUnit.GRAM), "factor", 400, "version", 0), WRITER)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value(ErrorCodes.BARCODE_CONVERSION_READ_ONLY));
        api.deleteAs(path, 0, WRITER)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value(ErrorCodes.BARCODE_CONVERSION_READ_ONLY));
        assertThat(conversions(product)).hasSize(1);
    }

    // --- with the product ----------------------------------------------------------------------------------------

    @Test // FM-P-4, W05.3: barcodes are created together with their product
    void product_isCreatedWithBarcodes() throws Exception {
        String first = code();
        JsonNode product = packaged("barcodes", List.of(grams(first, 500), body("barcode", code())));

        assertThat(api.list(barcodes(product))).extracting(entry -> entry.has("amount")).containsExactly(true, false);
        assertThat(conversions(product)).hasSize(1);
        assertThat(id(api.getJson(BARCODES + first).get("product"))).isEqualTo(id(product));
        assertThat(product.get("usage").get("total").asLong()).as("barcodes are no use").isZero();
    }

    @Test // FM-P-4, W05.3: errors name the barcode; nothing is created
    void productWithWrongBarcodes_isRefused() throws Exception {
        String taken = code();
        String name = unique("Product");
        api.create(barcodes(packaged()), body("barcode", taken));
        String twice = code();

        fixtures.assertViolations(api.postJson(PRODUCTS, with(fixtures.product(name), "labelText", "a\nb",
                "barcodes", List.of(
                body("barcode", twice), body("barcode", "a;b", "amount", 1), body("barcode", twice.toLowerCase()))),
                WRITER), "labelText:TEXT_NOT_SINGLE_LINE", "barcodes[1].barcode:BARCODE_INVALID",
                "barcodes[1].unitId:CONTENT_INCOMPLETE", "barcodes[2].barcode:DUPLICATE");
        fixtures.assertViolations(api.postJson(PRODUCTS, with(fixtures.product(name), "barcodes",
                List.of(body("amount", -1))), WRITER), "barcodes[0].barcode:NOT_NULL", "barcodes[0].amount:POSITIVE");
        fixtures.assertViolations(api.postJson(PRODUCTS, with(fixtures.product(name), "barcodes",
                Collections.nCopies(101, body("barcode", twice))), WRITER), "barcodes:SIZE");
        assertNotUnique(api.postJson(PRODUCTS, with(fixtures.product(name), "barcodes", List.of(body("barcode", twice),
                body("barcode", taken))), WRITER), "barcodes[1].barcode");
        String alsoTaken = code();
        api.create(barcodes(packaged()), body("barcode", alsoTaken));
        // all of them at once: the unique constraint alone would name only the first
        assertNotUnique(api.postJson(PRODUCTS, with(fixtures.product(name), "barcodes", List.of(body("barcode", taken),
                body("barcode", twice), body("barcode", alsoTaken))), WRITER), "barcodes[0].barcode",
                "barcodes[2].barcode");
        api.create(PRODUCTS, fixtures.product(name)); // neither name nor code was taken
        api.getAs(BARCODES + twice, READER).andExpect(status().isNotFound());
    }

    @Test // FM-P-8: a product is deleted with its barcodes and conversions
    void productDeletion_takesBarcodesAlong() throws Exception {
        String code = code();
        JsonNode product = packaged("barcodes", List.of(grams(code, 500), body("barcode", code())));
        api.create(CONVERSIONS, body("productId", id(product), "fromUnitId", fixtures.unit(ShippedUnit.PIECE),
                "toUnitId", fixtures.unit(ShippedUnit.GRAM), "factor", 60));

        api.deleteAs(PRODUCTS + "/" + id(product), 0, WRITER).andExpect(status().isNoContent());

        assertThat(conversions(product)).isEmpty();
        api.getAs(BARCODES + code, READER).andExpect(status().isNotFound());
        api.getAs(barcodes(product), READER).andExpect(status().isNotFound());
        api.create(barcodes(packaged()), body("barcode", code));
    }

    @Test // W07.4, W10.1: units and stores of a barcode are in use
    void unitAndStoreOfABarcode_areInUse() throws Exception {
        JsonNode unit = api.create(UNITS, UnitApi.unit(unique("Sack"), UnitApi.unique("s")));
        JsonNode store = fixtures.store();
        JsonNode product = fixtures.createProduct();
        JsonNode barcode = api.create(barcodes(product), body("barcode", code(), "amount", 2, "unitId", id(unit),
                "storeId", id(store)));

        assertThat(api.getJson(UNITS + "/" + id(unit)).get("usageCount").asLong()).isEqualTo(1);
        api.deleteAs(UNITS + "/" + id(unit), 0, WRITER).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCodes.UNIT_IN_USE));
        assertThat(api.getJson(STORES + "/" + id(store)).get("usage").get("total").asLong()).isEqualTo(1);
        api.deleteAs(STORES + "/" + id(store), 0, WRITER).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCodes.STORE_IN_USE));

        api.deleteAs(barcodes(product) + "/" + id(barcode), 0, WRITER).andExpect(status().isNoContent());
        api.deleteAs(UNITS + "/" + id(unit), 0, WRITER).andExpect(status().isNoContent());
        api.deleteAs(STORES + "/" + id(store), 0, WRITER).andExpect(status().isNoContent());
    }

    // --- reading ------------------------------------------------------------------------------------------------

    @Test // W04.4: the barcodes of a product, sortable; without a value last in both directions
    void list_sorts() throws Exception {
        String suffix = code();
        JsonNode product = packaged();
        long b = id(api.create(barcodes(product), with(grams("b" + suffix, 500), "lastPrice", 2)));
        long a = id(api.create(barcodes(product), body("barcode", "A" + suffix)));
        long c = id(api.create(barcodes(product), with(grams("C" + suffix, 100), "lastPrice", 3)));

        assertThat(ids(product, "")).containsExactly(b, a, c);
        assertThat(ids(product, "?sort=barcode")).containsExactly(a, b, c);
        assertThat(ids(product, "?sort=amount")).containsExactly(c, b, a);
        assertThat(ids(product, "?sort=lastPrice,desc")).containsExactly(c, b, a);
        assertThat(ids(product, "?sort=store")).containsExactly(b, a, c);
        assertThat(ids(product, "?size=1&page=1")).containsExactly(a);
        api.getAs(barcodes(product) + "?sort=note", READER).andExpect(status().isBadRequest());
        api.getAs(PRODUCTS + "/" + Long.MAX_VALUE + "/barcodes", READER).andExpect(status().isNotFound());
    }

    private List<Long> ids(JsonNode product, String query) throws Exception {
        return api.list(barcodes(product) + query).stream().map(ProductFixtures::id).toList();
    }

    @Test // FM-P-5, A00.10: a scanned code names the product, its units and the content of the package
    void lookup_answersWhatAScanNeeds() throws Exception {
        String code = code();
        JsonNode product = packaged("stockTracked", false);
        JsonNode barcode = api.create(barcodes(product), with(grams(code, 500), "lastPrice", 1.99));

        JsonNode found = api.expect(mvc.perform(get(BARCODES + "{code}", " " + code.toLowerCase()).with(READER))
                .andExpect(jsonPath("$.length()").value(6))
                .andExpect(jsonPath("$.product.length()").value(6)), 200);

        assertThat(found.get("barcodeId").asLong()).isEqualTo(id(barcode));
        assertThat(found.get("barcode").asString()).isEqualTo(code);
        assertThat(found.get("amount").decimalValue()).isEqualByComparingTo("500");
        assertThat(id(found.get("unit"))).isEqualTo(fixtures.unit(ShippedUnit.GRAM));
        assertThat(found.get("lastPrice").decimalValue()).isEqualByComparingTo("1.99");
        assertThat(id(found.get("product"))).isEqualTo(id(product));
        assertThat(found.get("product").get("name")).isEqualTo(product.get("name"));
        assertThat(found.get("product").get("active").asBoolean()).isTrue();
        assertThat(found.get("product").get("stockTracked").asBoolean()).isFalse();
        assertThat(id(found.get("product").get("stockUnit"))).isEqualTo(fixtures.unit(ShippedUnit.GRAM));
        assertThat(id(found.get("product").get("purchaseUnit"))).isEqualTo(fixtures.unit(ShippedUnit.PACKAGE));

        fixtures.deactivate(PRODUCTS + "/" + id(product));
        assertThat(api.getJson(BARCODES + code).get("product").get("active").asBoolean()).isFalse();
        JsonNode inSpoons = fixtures.createProduct("consumeUnitId", fixtures.unit(ShippedUnit.TEASPOON), "barcodes",
                List.of(body("barcode", "x?#" + code)));
        JsonNode special = api.expect(mvc.perform(get(BARCODES + "{code}", "X?#" + code).with(READER)), 200);
        assertThat(id(special.get("product"))).isEqualTo(id(inSpoons));
        assertThat(id(special.get("product").get("consumeUnit"))).isEqualTo(fixtures.unit(ShippedUnit.TEASPOON));
    }

    @Test // FM-P-4: an unknown code, also one that cannot be a barcode, has a code of its own
    void lookup_unknownCode() throws Exception {
        for (String code : List.of(code(), "grocman:p:1", "K\u00e4se", "-", " ")) {
            mvc.perform(get(BARCODES + "{code}", code).with(READER))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value(ErrorCodes.BARCODE_NOT_FOUND));
        }
    }

    // --- versions and permissions --------------------------------------------------------------------------------

    @Test // Q-NF-2, API-C-6: stale and missing versions are refused; a barcode is found only below its product
    void optimisticLockingAndPaths() throws Exception {
        JsonNode product = packaged();
        JsonNode barcode = api.create(barcodes(product), body("barcode", code()));
        String path = barcodes(product) + "/" + id(barcode);
        api.expect(api.putJson(path, withVersion(body("barcode", code()), 0), WRITER), 200);

        api.putJson(path, withVersion(body("barcode", code()), 0), WRITER).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCodes.CONCURRENT_MODIFICATION));
        api.deleteAs(path, 0, WRITER).andExpect(status().isConflict());
        api.putJson(path, body("barcode", code()), WRITER).andExpect(status().isBadRequest());
        String elsewhere = barcodes(packaged()) + "/" + id(barcode);
        api.getAs(elsewhere, READER).andExpect(status().isNotFound());
        api.putJson(elsewhere, withVersion(body("barcode", code()), 1), WRITER).andExpect(status().isNotFound());
        api.deleteAs(elsewhere, 1, WRITER).andExpect(status().isNotFound());
        api.postJson(PRODUCTS + "/" + Long.MAX_VALUE + "/barcodes", body("barcode", code()), WRITER)
                .andExpect(status().isNotFound());
    }

    @Test // Q-SEC-5: MASTERDATA_READ reads and scans, MASTERDATA_WRITE changes
    void permissions() throws Exception {
        JsonNode product = packaged();
        String code = code();
        JsonNode barcode = api.create(barcodes(product), body("barcode", code));
        String path = barcodes(product) + "/" + id(barcode);

        for (String read : List.of(barcodes(product), path, BARCODES + code)) {
            mvc.perform(get(read)).andExpect(status().isUnauthorized());
            api.getAs(read, OUTSIDER).andExpect(status().isForbidden());
            api.getAs(read, READER).andExpect(status().isOk());
        }
        api.postJson(barcodes(product), body("barcode", code()), READER).andExpect(status().isForbidden());
        api.putJson(path, withVersion(body("barcode", code), 0), READER).andExpect(status().isForbidden());
        api.deleteAs(path, 0, READER).andExpect(status().isForbidden());
    }
}
