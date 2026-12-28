package de.tiktak.grocman.masterdata.api;

import static de.tiktak.grocman.masterdata.api.MasterDataClient.READER;
import static de.tiktak.grocman.masterdata.api.MasterDataClient.STOCK_READER;
import static de.tiktak.grocman.masterdata.api.MasterDataClient.WRITER;
import static de.tiktak.grocman.masterdata.api.MasterDataClient.body;
import static de.tiktak.grocman.masterdata.api.MasterDataClient.unique;
import static de.tiktak.grocman.masterdata.api.MasterDataClient.withVersion;
import static de.tiktak.grocman.masterdata.api.ProductFixtures.PRODUCTS;
import static de.tiktak.grocman.masterdata.api.ProductFixtures.id;
import static de.tiktak.grocman.masterdata.api.ProductFixtures.with;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.masterdata.domain.ShippedUnit;
import de.tiktak.grocman.masterdata.domain.UnitService;
import de.tiktak.grocman.testsupport.IntegrationTest;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Conversions of products and barcodes and their precedence, and the nutrition values of amounts (FM-U, FM-NU-5). */
@IntegrationTest
class ProductConversionsIT {

    private static final String CONVERSIONS = "/api/v1/unit-conversions";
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

    private Map<String, Object> conversion(JsonNode product, ShippedUnit from, String factor, ShippedUnit to) {
        return body("productId", id(product), "fromUnitId", fixtures.unit(from), "toUnitId", fixtures.unit(to),
                "factor", new BigDecimal(factor));
    }

    private JsonNode convert(JsonNode product, ShippedUnit from, String factor, ShippedUnit to) throws Exception {
        return api.create(CONVERSIONS, conversion(product, from, factor, to));
    }

    private ResultActions resolve(String amount, ShippedUnit from, ShippedUnit to, Object... context)
            throws Exception {
        var request = get(CONVERSIONS + "/resolve").param("amount", amount)
                .param("from", Long.toString(fixtures.unit(from))).param("to", Long.toString(fixtures.unit(to)));
        for (int index = 0; index < context.length; index += 2) {
            request.param(context[index].toString(), context[index + 1].toString());
        }
        return mvc.perform(request.with(READER));
    }

    private BigDecimal resolved(String amount, ShippedUnit from, ShippedUnit to, Object... context) throws Exception {
        return api.expect(resolve(amount, from, to, context), 200).get("result").decimalValue();
    }

    private List<Long> listed(String query) throws Exception {
        return api.list(CONVERSIONS + query).stream().map(ProductFixtures::id).toList();
    }

    // --- conversions of a product -------------------------------------------------------------------------------

    @Test // FM-U-1, W04.3: a conversion of a product is created, changed and deleted; one per pair in the product
    void productConversion_lifecycle() throws Exception {
        JsonNode egg = fixtures.createProduct();
        JsonNode other = fixtures.createProduct();
        JsonNode created = convert(egg, ShippedUnit.PIECE, "60", ShippedUnit.GRAM);
        String path = CONVERSIONS + "/" + id(created);

        assertThat(created.get("scope").asString()).isEqualTo("PRODUCT");
        assertThat(id(created.get("product"))).isEqualTo(id(egg));
        assertThat(created.get("product").get("name")).isEqualTo(egg.get("name"));
        assertThat(created.has("barcode")).isFalse();
        assertThat(api.getJson(path)).isEqualTo(created);
        convert(other, ShippedUnit.PIECE, "50", ShippedUnit.GRAM); // another product has its own
        for (Map<String, Object> duplicate : List.of(conversion(egg, ShippedUnit.PIECE, "61", ShippedUnit.GRAM),
                conversion(egg, ShippedUnit.GRAM, "0.02", ShippedUnit.PIECE))) {
            api.postJson(CONVERSIONS, duplicate, WRITER).andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value(ErrorCodes.CONVERSION_EXISTS));
        }

        Map<String, Object> change = with(conversion(egg, ShippedUnit.PIECE, "55", ShippedUnit.GRAM), "productId",
                null, "note", "M");
        JsonNode changed = api.expect(api.putJson(path, withVersion(change, 0), WRITER), 200);
        assertThat(changed.get("scope").asString()).as("the scope stays").isEqualTo("PRODUCT");
        assertThat(id(changed.get("product"))).isEqualTo(id(egg));
        api.putJson(path, withVersion(change, 0), WRITER).andExpect(status().isConflict());
        api.deleteAs(path, 0, WRITER).andExpect(status().isConflict());
        api.deleteAs(path, 1, WRITER).andExpect(status().isNoContent());
        api.getAs(path, READER).andExpect(status().isNotFound());
        fixtures.assertViolations(api.postJson(CONVERSIONS, with(change, "productId", -1), WRITER),
                "productId:UNKNOWN_ID");
        api.postJson(CONVERSIONS, conversion(egg, ShippedUnit.CAN, "1", ShippedUnit.GRAM), READER)
                .andExpect(status().isForbidden());
    }

    @Test // FM-U-1: opposite directions of one pair of a product at once create one conversion
    void parallelProductConversions_createOne() throws Exception {
        JsonNode product = fixtures.createProduct();
        AtomicInteger next = new AtomicInteger();

        List<JsonNode> results = MasterDataClient.parallel(PARALLEL_REQUESTS, () -> api.read(api.postJson(CONVERSIONS,
                next.getAndIncrement() % 2 == 0 ? conversion(product, ShippedUnit.PIECE, "60", ShippedUnit.GRAM)
                        : conversion(product, ShippedUnit.GRAM, "0.02", ShippedUnit.PIECE), WRITER)));

        assertThat(results).filteredOn(result -> result.has("id")).hasSize(1);
        assertThat(results).filteredOn(result -> !result.has("id")).allSatisfy(result -> assertThat(
                result.get("code").asString()).isIn(ErrorCodes.CONVERSION_EXISTS, ErrorCodes.CONCURRENT_MODIFICATION));
        assertThat(listed("?productId=" + id(product))).hasSize(1);
    }

    @Test // W04.3, API-C-9: filters by product (with its barcodes), barcode and scope
    void list_filtersByProductAndBarcode() throws Exception {
        String code = code();
        JsonNode parent = fixtures.createProduct();
        JsonNode product = fixtures.createProduct("parentProductId", id(parent), "purchaseUnitId",
                fixtures.unit(ShippedUnit.PACKAGE), "barcodes", List.of(body("barcode", code, "amount", 500, "unitId",
                        fixtures.unit(ShippedUnit.GRAM))));
        long inherited = id(convert(parent, ShippedUnit.CAN, "400", ShippedUnit.GRAM));
        long own = id(convert(product, ShippedUnit.PIECE, "60", ShippedUnit.GRAM));
        long barcodeId = api.getJson("/api/v1/barcodes/" + code).get("barcodeId").asLong();
        String ofProduct = "?productId=" + id(product);

        List<Long> ofBarcode = listed("?barcodeId=" + barcodeId);
        assertThat(ofBarcode).hasSize(1);
        assertThat(listed(ofProduct)).containsExactlyInAnyOrder(ofBarcode.getFirst(), own).doesNotContain(inherited);
        assertThat(listed(ofProduct + "&scope=PRODUCT")).containsExactly(own);
        assertThat(listed(ofProduct + "&scope=BARCODE")).isEqualTo(ofBarcode);
        assertThat(listed(ofProduct + "&scope=GLOBAL")).isEmpty();
        assertThat(listed(ofProduct + "&unitId=" + fixtures.unit(ShippedUnit.PIECE))).containsExactly(own);
        assertThat(listed(ofProduct + "&sort=factor")).containsExactly(own, ofBarcode.getFirst());
        assertThat(listed(ofProduct + "&barcodeId=" + barcodeId)).isEqualTo(ofBarcode);
        assertThat(listed("?productId=-1")).isEmpty();
    }

    // --- resolution ---------------------------------------------------------------------------------------------

    @Test // FM-U-3: barcode → product → parent product → global, per pair of units
    void resolve_prefersTheMostSpecificLevel() throws Exception {
        String code = code();
        JsonNode parent = fixtures.createProduct();
        JsonNode product = fixtures.createProduct("parentProductId", id(parent), "purchaseUnitId",
                fixtures.unit(ShippedUnit.PACKAGE), "barcodes", List.of(body("barcode", code, "amount", 1000, "unitId",
                        fixtures.unit(ShippedUnit.GRAM))));
        convert(parent, ShippedUnit.PACKAGE, "250", ShippedUnit.GRAM);
        convert(parent, ShippedUnit.PIECE, "60", ShippedUnit.GRAM);
        Object[] ofProduct = {"productId", id(product)};

        assertThat(resolved("1", ShippedUnit.PACKAGE, ShippedUnit.GRAM, ofProduct)).isEqualByComparingTo("250");
        convert(product, ShippedUnit.PACKAGE, "500", ShippedUnit.GRAM);
        assertThat(resolved("1", ShippedUnit.PACKAGE, ShippedUnit.GRAM, ofProduct)).isEqualByComparingTo("500");
        assertThat(resolved("1", ShippedUnit.PACKAGE, ShippedUnit.GRAM, "barcode", code.toLowerCase()))
                .isEqualByComparingTo("1000");
        assertThat(resolved("2", ShippedUnit.PACKAGE, ShippedUnit.KILOGRAM, "productId", id(product), "barcode", code))
                .isEqualByComparingTo("2");
        assertThat(resolved("3", ShippedUnit.PIECE, ShippedUnit.GRAM, "barcode", code)).isEqualByComparingTo("180");
        JsonNode path = api.expect(resolve("600", ShippedUnit.GRAM, ShippedUnit.PIECE, "barcode", code), 200);
        assertThat(path.get("steps").get(0).get("level").asString()).isEqualTo("PARENT_PRODUCT");
        assertThat(path.get("result").decimalValue()).isEqualByComparingTo("10");
    }

    @Test // FM-U-3, D32: product 1 bottle = 1 l, scanned bottle 500 ml: 0.5 l and 500 ml, there and back
    void resolve_conflictingLevels() throws Exception {
        String code = code();
        JsonNode oil = fixtures.createProduct("stockUnitId", fixtures.unit(ShippedUnit.MILLILITRE), "purchaseUnitId",
                fixtures.unit(ShippedUnit.BOTTLE), "barcodes", List.of(body("barcode", code, "amount", 500, "unitId",
                        fixtures.unit(ShippedUnit.MILLILITRE))));
        convert(oil, ShippedUnit.BOTTLE, "1", ShippedUnit.LITRE);

        assertThat(resolved("1", ShippedUnit.BOTTLE, ShippedUnit.LITRE, "barcode", code)).isEqualByComparingTo("0.5");
        assertThat(resolved("1", ShippedUnit.BOTTLE, ShippedUnit.MILLILITRE, "barcode", code))
                .isEqualByComparingTo("500");
        assertThat(resolved("0.5", ShippedUnit.LITRE, ShippedUnit.BOTTLE, "barcode", code)).isEqualByComparingTo("1");
        assertThat(resolved("500", ShippedUnit.MILLILITRE, ShippedUnit.BOTTLE, "barcode", code))
                .isEqualByComparingTo("1");
        assertThat(resolved("1", ShippedUnit.BOTTLE, ShippedUnit.MILLILITRE, "productId", id(oil)))
                .isEqualByComparingTo("1000");
    }

    @Test // FM-U-3, D32: a scanned package replaces a global package in every unit; measures decide by their kind
    void resolve_scannedPackageReplacesTheGlobalOne() throws Exception {
        String code = code();
        long box = id(api.create("/api/v1/units", with(UnitApi.unit(unique("Box"), UnitApi.unique("b")), "kind",
                "PACKAGE")));
        JsonNode global = api.create(CONVERSIONS, body("fromUnitId", box, "toUnitId", fixtures.unit(ShippedUnit.GRAM),
                "factor", 500));
        JsonNode eggs = fixtures.createProduct("purchaseUnitId", box, "barcodes", List.of(body("barcode", code,
                "amount", 10, "unitId", fixtures.unit(ShippedUnit.PIECE))));
        convert(eggs, ShippedUnit.PIECE, "60", ShippedUnit.GRAM);
        String inGrams = CONVERSIONS + "/resolve?amount=1&to=" + unitId(ShippedUnit.GRAM) + "&from=";
        String inKilograms = CONVERSIONS + "/resolve?amount=1&to=" + unitId(ShippedUnit.KILOGRAM) + "&from=";

        assertThat(api.getJson(inGrams + box + "&barcode=" + code).get("result").decimalValue())
                .isEqualByComparingTo("600");
        assertThat(api.getJson(inKilograms + box + "&barcode=" + code).get("result").decimalValue())
                .isEqualByComparingTo("0.6");
        assertThat(resolved("1", ShippedUnit.PIECE, ShippedUnit.GRAM, "barcode", code)).isEqualByComparingTo("60");
        assertThat(api.getJson(inGrams + box + "&productId=" + id(eggs)).get("result").decimalValue())
                .isEqualByComparingTo("500");
        api.deleteAs(CONVERSIONS + "/" + id(global), 0, WRITER).andExpect(status().isNoContent());
    }

    @Test // FM-P-4, FM-U-1, FM-NU-5: a can of 400 g, stocked in cans and without a purchase unit
    void canAsStockUnit_isConvertedByItsBarcode() throws Exception {
        String code = code();
        JsonNode beans = fixtures.createProduct("stockUnitId", fixtures.unit(ShippedUnit.CAN), "barcodes",
                List.of(body("barcode", code, "amount", 400, "unitId", fixtures.unit(ShippedUnit.GRAM))), "nutrition",
                body("refAmount", 100, "refUnitId", fixtures.unit(ShippedUnit.GRAM), "energyKcal", 90));

        assertThat(resolved("1", ShippedUnit.CAN, ShippedUnit.GRAM, "barcode", code)).isEqualByComparingTo("400");
        assertThat(api.expect(nutrition(beans, "1", unitId(ShippedUnit.CAN), "barcode", code), 200).get("energyKcal")
                .decimalValue()).isEqualByComparingTo("360");
    }

    @Test // FM-P-4, FM-U-3, D40: a bag of 600 g of a product in pieces of 60 g is 10 pieces, not one
    void bagOfAProductInPieces_keepsTheWeightOfAPiece() throws Exception {
        String code = code();
        JsonNode rolls = fixtures.createProduct("stockUnitId", fixtures.unit(ShippedUnit.PIECE), "barcodes",
                List.of(body("barcode", code, "amount", 600, "unitId", fixtures.unit(ShippedUnit.GRAM))));
        convert(rolls, ShippedUnit.PIECE, "60", ShippedUnit.GRAM);

        assertThat(api.list(CONVERSIONS + "?scope=BARCODE&productId=" + id(rolls))).isEmpty();
        assertThat(resolved("1", ShippedUnit.PIECE, ShippedUnit.GRAM, "barcode", code)).isEqualByComparingTo("60");
        assertThat(resolved("600", ShippedUnit.GRAM, ShippedUnit.PIECE, "barcode", code)).isEqualByComparingTo("10");
    }

    @Test // FM-U-4: without a path the product is named
    void resolve_withoutPath_namesTheProduct() throws Exception {
        String code = code();
        JsonNode garlic = fixtures.createProduct("barcodes", List.of(body("barcode", code)));

        for (Object[] context : List.of(new Object[] {"productId", id(garlic)}, new Object[] {"barcode", code})) {
            JsonNode problem = api.expect(resolve("1", ShippedUnit.BULB, ShippedUnit.CLOVE, context), 422);
            assertThat(problem.get("code").asString()).isEqualTo(ErrorCodes.CONVERSION_NOT_FOUND);
            assertThat(problem.get("detail").asString()).contains(garlic.get("name").asString());
        }
    }

    @Test // FM-U-3: a context that does not exist or contradicts itself is an error, never ignored
    void resolve_withAWrongContext_isAFieldError() throws Exception {
        String code = code();
        fixtures.createProduct("barcodes", List.of(body("barcode", code)));
        long other = id(fixtures.createProduct());

        fixtures.assertViolations(resolve("1", ShippedUnit.GRAM, ShippedUnit.KILOGRAM, "productId", other, "barcode",
                code), "barcode:BARCODE_NOT_OF_PRODUCT");
        fixtures.assertViolations(resolve("1", ShippedUnit.GRAM, ShippedUnit.KILOGRAM, "productId", -1, "barcode",
                code()), "productId:UNKNOWN_ID", "barcode:BARCODE_UNKNOWN");
        fixtures.assertViolations(resolve("1", ShippedUnit.GRAM, ShippedUnit.KILOGRAM, "productId", -1, "barcode",
                code), "productId:UNKNOWN_ID");
        fixtures.assertViolations(resolve("1", ShippedUnit.GRAM, ShippedUnit.KILOGRAM, "barcode", ""),
                "barcode:INVALID"); // API-C-5: an empty parameter
    }

    @Test // FM-P-4, FM-U-3: a text that cannot be a barcode is unknown, on every database and as in GET /barcodes
    void textThatIsNoBarcode_isUnknown() throws Exception {
        String code = code() + "SS";
        JsonNode product = fixtures.createProduct("barcodes", List.of(body("barcode", code)));
        String sharpS = code.replace("SS", "\u00df"); // its upper case is SS

        for (String text : List.of(sharpS, code + "\u0000", "grocman:p:1", "a/b", "1".repeat(65))) {
            fixtures.assertViolations(resolve("1", ShippedUnit.GRAM, ShippedUnit.KILOGRAM, "barcode", text),
                    "barcode:BARCODE_UNKNOWN");
            fixtures.assertViolations(nutrition(product, "1", unitId(ShippedUnit.GRAM), "barcode", text),
                    "barcode:BARCODE_UNKNOWN");
        }
        assertThat(resolved("1000", ShippedUnit.GRAM, ShippedUnit.KILOGRAM, "barcode", code)).isEqualByComparingTo("1");
    }

    // --- nutrition ----------------------------------------------------------------------------------------------

    private ResultActions nutrition(JsonNode product, String amount, String unit, Object... more) throws Exception {
        var request = get(PRODUCTS + "/" + id(product) + "/nutrition").param("amount", amount).param("unit", unit);
        for (int index = 0; index < more.length; index += 2) {
            request.param(more[index].toString(), more[index + 1].toString());
        }
        return mvc.perform(request.with(READER));
    }

    private String unitId(ShippedUnit unit) {
        return Long.toString(fixtures.unit(unit));
    }

    @Test // FM-NU-5, sketch W04: 1 egg = 60 g of 155 kcal per 100 g; an unknown value stays absent
    void nutrition_ofAnAmountInAnyUnit() throws Exception {
        String code = code();
        JsonNode egg = fixtures.createProduct("purchaseUnitId", fixtures.unit(ShippedUnit.PACKAGE), "barcodes",
                List.of(body("barcode", code, "amount", 10, "unitId", fixtures.unit(ShippedUnit.PIECE))), "nutrition",
                body("energyKcal", 155, "fat", 11));
        convert(egg, ShippedUnit.PIECE, "60", ShippedUnit.GRAM);

        JsonNode one = api.expect(nutrition(egg, "1", unitId(ShippedUnit.PIECE)), 200);
        assertThat(one.get("computable").asBoolean()).isTrue();
        assertThat(one.get("amount").decimalValue()).isEqualByComparingTo("1");
        assertThat(id(one.get("unit"))).isEqualTo(fixtures.unit(ShippedUnit.PIECE));
        assertThat(one.get("energyKcal").decimalValue()).isEqualByComparingTo("93");
        assertThat(one.get("energyKj").decimalValue()).isEqualByComparingTo("389");
        assertThat(one.get("fat").decimalValue()).isEqualByComparingTo("6.6");
        assertThat(one.has("salt")).isFalse();
        assertThat(one.has("reason")).isFalse();
        JsonNode box = api.expect(nutrition(egg, "1", unitId(ShippedUnit.PACKAGE), "barcode", code), 200);
        assertThat(box.get("energyKcal").decimalValue()).isEqualByComparingTo("930");
        String gram = api.getJson("/api/v1/units/" + unitId(ShippedUnit.GRAM)).get("abbreviation").asString();
        assertThat(api.expect(nutrition(egg, "0", gram), 200).get("fat").decimalValue()).isEqualByComparingTo("0");
    }

    @Test // FM-NU-5: 0.04 g of 9,000 kcal per kg are 0.36 kcal, although 0.04 g is no storable amount of kilograms
    void nutrition_isComputedFromTheExactAmount() throws Exception {
        JsonNode oil = fixtures.createProduct("nutrition", body("refAmount", 1, "refUnitId",
                fixtures.unit(ShippedUnit.KILOGRAM), "energyKcal", 9000));

        assertThat(api.expect(nutrition(oil, "0.04", unitId(ShippedUnit.GRAM)), 200).get("energyKcal").decimalValue())
                .isEqualByComparingTo("0.36");
        resolve("0.04", ShippedUnit.GRAM, ShippedUnit.KILOGRAM).andExpect(status().isUnprocessableContent());
    }

    @Test // FM-NU-5: "not computable" is an answer with its reason
    void nutrition_thatCannotBeComputed() throws Exception {
        JsonNode egg = fixtures.createProduct("nutrition", body("energyKcal", 155));

        JsonNode noPath = api.expect(nutrition(egg, "1", unitId(ShippedUnit.PIECE)), 200);
        assertThat(noPath.get("computable").asBoolean()).isFalse();
        assertThat(noPath.get("reason").asString()).isEqualTo("NO_CONVERSION");
        assertThat(noPath.has("energyKcal")).isFalse();
        assertThat(api.expect(nutrition(egg, "99999999999", unitId(ShippedUnit.KILOGRAM)), 200).get("reason")
                .asString()).isEqualTo("OUT_OF_RANGE");
        assertThat(api.expect(nutrition(fixtures.createProduct(), "1", unitId(ShippedUnit.GRAM)), 200).get("reason")
                .asString()).isEqualTo("NO_NUTRITION_TABLE");
    }

    @Test // FM-NU-5, Q-SEC-5: wrong parameters are field errors, the product must exist
    void nutrition_checksItsParameters() throws Exception {
        String code = code();
        fixtures.createProduct("barcodes", List.of(body("barcode", code)));
        JsonNode egg = fixtures.createProduct();

        fixtures.assertViolations(nutrition(egg, "-1", "1"), "amount:POSITIVE_OR_ZERO");
        fixtures.assertViolations(nutrition(egg, "0.00001", "1"), "amount:AMOUNT");
        fixtures.assertViolations(nutrition(egg, "1", code()), "unit:UNIT_UNKNOWN");
        fixtures.assertViolations(nutrition(egg, "1", unitId(ShippedUnit.GRAM), "barcode", code),
                "barcode:BARCODE_NOT_OF_PRODUCT");
        String unknown = PRODUCTS + "/" + Long.MAX_VALUE + "/nutrition?amount=1&unit=" + unitId(ShippedUnit.GRAM);
        api.getAs(unknown, READER).andExpect(status().isNotFound());
        api.getAs(unknown, STOCK_READER).andExpect(status().isForbidden());
        mvc.perform(get(unknown)).andExpect(status().isUnauthorized());
    }
}
