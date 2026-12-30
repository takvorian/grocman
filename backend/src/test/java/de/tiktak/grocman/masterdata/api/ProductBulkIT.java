package de.tiktak.grocman.masterdata.api;

import static de.tiktak.grocman.masterdata.api.MasterDataClient.READER;
import static de.tiktak.grocman.masterdata.api.MasterDataClient.WRITER;
import static de.tiktak.grocman.masterdata.api.MasterDataClient.body;
import static de.tiktak.grocman.masterdata.api.MasterDataClient.unique;
import static de.tiktak.grocman.masterdata.api.ProductFixtures.PRODUCTS;
import static de.tiktak.grocman.masterdata.api.ProductFixtures.id;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.masterdata.domain.ProductBulkService;
import de.tiktak.grocman.masterdata.domain.ShippedUnit;
import de.tiktak.grocman.masterdata.domain.UnitService;
import de.tiktak.grocman.testsupport.IntegrationTest;
import jakarta.persistence.EntityManagerFactory;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import org.hibernate.engine.spi.SessionFactoryImplementor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Bulk editing of products: {@code PATCH /products} (FM-P-7, W06.1 to W06.4, Q-SEC-5). */
@IntegrationTest
class ProductBulkIT {

    private static final String VERSION = "version";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JsonMapper json;

    @Autowired
    private UnitService units;

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    private MasterDataClient api;
    private ProductFixtures fixtures;

    @BeforeEach
    void setUp() {
        api = new MasterDataClient(mvc, json);
        fixtures = new ProductFixtures(api, units);
    }

    /** A row with the version read; {@code null} values are sent as {@code null}. */
    private static Map<String, Object> row(JsonNode product, Object... namesAndValues) {
        Map<String, Object> row = new HashMap<>(body("id", id(product), VERSION, product.get(VERSION).asLong()));
        for (int index = 0; index < namesAndValues.length; index += 2) {
            row.put((String) namesAndValues[index], namesAndValues[index + 1]);
        }
        return row;
    }

    /** @param rows one JSON object each */
    private ResultActions patch(Object... rows) throws Exception {
        return api.patchJson(PRODUCTS, body("products", Arrays.asList(rows)), WRITER);
    }

    private JsonNode read(JsonNode product) throws Exception {
        return api.getJson(PRODUCTS + "/" + id(product));
    }

    private static Map<String, Object> cleared(String... fields) {
        Map<String, Object> values = new HashMap<>();
        Stream.of(fields).forEach(field -> values.put(field, null));
        return values;
    }

    @Test // FM-P-7, W06.2, W06.4: only the fields sent change; the answer has the order of the request
    void changedFields_areSavedTogether() throws Exception {
        JsonNode first = fixtures.createProduct("description", "keep me", "minStockAmount", 5);
        JsonNode second = fixtures.createProduct();
        JsonNode group = fixtures.group();
        String name = unique("Renamed");

        patch(row(second, "productGroupId", id(group), "minStockAmount", 1.5),
                row(first, "productGroupId", id(group), "name", name))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.products.length()").value(2))
                .andExpect(jsonPath("$.products[0].id").value(id(second)))
                .andExpect(jsonPath("$.products[0].version").value(1))
                .andExpect(jsonPath("$.products[0].minStockAmount").value(1.5))
                .andExpect(jsonPath("$.products[1].name").value(name))
                .andExpect(jsonPath("$.products[1].productGroup.id").value(id(group)))
                .andExpect(jsonPath("$.products[1].description").value("keep me"))
                .andExpect(jsonPath("$.products[1].minStockAmount").value(5.0));
        assertThat(read(first).get("name").asString()).isEqualTo(name);
    }

    @Test // FM-P-7, FM-QR-3, FM-K-4, FM-NU-3: every field PUT can change can be changed here
    void everyField_canBeChanged() throws Exception {
        JsonNode product = fixtures.createProduct();
        JsonNode parent = fixtures.createProduct();
        long shelf = id(fixtures.location());
        long fridge = id(fixtures.location());
        long store = id(fixtures.store());
        long group = id(fixtures.group());
        long tin = id(fixtures.containerType());
        long tag = id(fixtures.key(fixtures.keyType("PRODUCT"), "Organic"));
        long kilogram = fixtures.unit(ShippedUnit.KILOGRAM);
        Map<String, Object> values = body("name", unique("Changed"), "description", "text", "kind", "DISH",
                "labelText", "short", "active", false, "productGroupId", group, "parentProductId", id(parent),
                "stockUnitId", kilogram, "purchaseUnitId", kilogram, "consumeUnitId", kilogram,
                "defaultContainerTypeId", tin, "defaultLocationId", shelf, "consumeLocationId", fridge,
                "defaultStoreId", store, "stockTracked", true, "checkStockInRecipes", false, "freezable", false,
                "openedCountsAsMissing", true, "moveOnOpen", true, "quickConsumeAmount", 1, "minStockAmount", 2,
                "tareWeight", 3, "dueType", "USE_BY", "neverExpires", false, "defaultDueDays", 4, "dueDaysAfterOpen",
                5, "dueDaysAfterFreezing", 6, "dueDaysAfterThawing", 7, "chillMode", "DAYS_BEFORE_DUE", "chillDays",
                8, "nutrition", body("refAmount", 10, "refUnitId", kilogram, "energyKcal", 9, "fat", 8,
                        "saturatedFat", 7, "carbohydrates", 6, "sugar", 5, "fibre", 4, "protein", 3, "salt", 2),
                "keyIds", List.of(tag));
        Map<String, Object> row = row(product);
        row.putAll(values);

        api.expect(patch(row), 200);
        JsonNode viaPatch = read(product);
        JsonNode other = fixtures.createProduct();
        Map<String, Object> put = new HashMap<>(values);
        put.put("name", unique("Put"));
        put.put(VERSION, 0);
        JsonNode viaPut = api.expect(api.putJson(PRODUCTS + "/" + id(other), put, WRITER), 200);

        assertThat(viaPatch.get("keys")).isEqualTo(viaPut.get("keys")).hasSize(1);
        assertThat(comparable(viaPatch)).isEqualTo(comparable(viaPut));
    }

    /** Everything but what identifies a product. */
    private static Map<String, JsonNode> comparable(JsonNode product) {
        Map<String, JsonNode> values = new HashMap<>();
        product.properties().stream()
                .filter(property -> !List.of("id", "name", "createdAt").contains(property.getKey()))
                .forEach(property -> values.put(property.getKey(), property.getValue()));
        return values;
    }

    @Test // FM-P-7: null clears what can be empty and is refused for the rest
    void nullValues_clearOptionalFields() throws Exception {
        JsonNode product = fixtures.createProduct("description", "text", "labelText", "short", "productGroupId",
                id(fixtures.group()), "defaultLocationId", id(fixtures.location()), "minStockAmount", 2,
                "defaultDueDays", 3, "nutrition", body("energyKcal", 5), "keyIds",
                List.of(id(fixtures.key(fixtures.keyType("PRODUCT"), "Organic"))));
        Map<String, Object> row = row(product, "keyIds", List.of());
        row.putAll(cleared("description", "labelText", "productGroupId", "defaultLocationId", "minStockAmount",
                "defaultDueDays", "nutrition"));

        patch(row).andExpect(status().isOk())
                .andExpect(jsonPath("$.products[0].description").doesNotExist())
                .andExpect(jsonPath("$.products[0].labelText").doesNotExist())
                .andExpect(jsonPath("$.products[0].productGroup").doesNotExist())
                .andExpect(jsonPath("$.products[0].defaultLocation").doesNotExist())
                .andExpect(jsonPath("$.products[0].minStockAmount").doesNotExist())
                .andExpect(jsonPath("$.products[0].defaultDueDays").doesNotExist())
                .andExpect(jsonPath("$.products[0].nutrition").doesNotExist())
                .andExpect(jsonPath("$.products[0].keys").isEmpty());
        row = row(product);
        row.putAll(cleared("name", "stockUnitId", "active", "keyIds"));
        fixtures.assertViolations(patch(row), "products[0].name:NOT_NULL", "products[0].stockUnitId:NOT_NULL",
                "products[0].active:NOT_NULL", "products[0].keyIds:NOT_NULL");
    }

    @Test // FM-NU-3: nutrition values are single columns; a product without table gets one per 100 g
    void nutrition_isChangedValueByValue() throws Exception {
        JsonNode without = fixtures.createProduct();
        JsonNode with = fixtures.createProduct("nutrition", body("refAmount", 50, "energyKcal", 155, "fat", 11));

        patch(row(without, "nutrition", body("sugar", 1)),
                row(with, "nutrition", new HashMap<>(Collections.singletonMap("fat", null))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.products[0].nutrition.refAmount").value(100.0))
                .andExpect(jsonPath("$.products[0].nutrition.sugar").value(1.0))
                .andExpect(jsonPath("$.products[1].nutrition.refAmount").value(50.0))
                .andExpect(jsonPath("$.products[1].nutrition.energyKcal").value(155.0))
                .andExpect(jsonPath("$.products[1].nutrition.fat").doesNotExist());
    }

    @Test // W06.4: all or nothing, and every violation of every row is named, stale versions included
    void violations_areNamedByRowAndFieldAndNothingIsSaved() throws Exception {
        JsonNode valid = fixtures.createProduct();
        JsonNode wrong = fixtures.createProduct();
        JsonNode stale = fixtures.createProduct();
        JsonNode taken = fixtures.createProduct();
        api.expect(patch(row(stale, "description", "changed")), 200);

        fixtures.assertViolations(patch(row(valid, "description", "new"),
                        row(wrong, "stockTracked", false, "minStockAmount", 1, "productGroupId", -1, "chillMode",
                                "DAYS_AFTER_PURCHASE", "keyIds", List.of(-1)),
                        row(stale, "name", taken.get("name").asString().toUpperCase()),
                        row(valid), Map.of("id", -1, VERSION, 0)),
                "products[1].minStockAmount:STOCK_NOT_TRACKED", "products[1].productGroupId:UNKNOWN_ID",
                "products[1].chillDays:NOT_NULL", "products[1].keyIds[0]:UNKNOWN_ID",
                "products[2].version:CONCURRENT_MODIFICATION", "products[2].name:NAME_NOT_UNIQUE",
                "products[3].id:DUPLICATE", "products[4].id:UNKNOWN_ID");
        assertThat(read(valid)).isEqualTo(valid);
    }

    @Test // W06.4: values out of range are refused by the same limits as in a single save
    void limits_areThoseOfASingleSave() throws Exception {
        JsonNode product = fixtures.createProduct();

        fixtures.assertViolations(patch(row(product, "quickConsumeAmount", 0, "minStockAmount", 1.00001, "tareWeight",
                        -1, "defaultDueDays", 36_501, "description", "x".repeat(2001), "nutrition",
                        body("fat", -1), "labelText", "a\u0000b")),
                "products[0].quickConsumeAmount:POSITIVE", "products[0].minStockAmount:AMOUNT",
                "products[0].tareWeight:POSITIVE_OR_ZERO", "products[0].defaultDueDays:MAX",
                "products[0].description:SIZE", "products[0].nutrition.fat:POSITIVE_OR_ZERO",
                "products[0].labelText:STORABLE_TEXT");
        fixtures.assertViolations(patch(row(product, "name", " ", "labelText", "two\nlines")),
                "products[0].name:REQUIRED", "products[0].labelText:TEXT_NOT_SINGLE_LINE");
        fixtures.assertViolations(patch(), "products:SIZE");
        fixtures.assertViolations(patch(Map.of()), "products[0].id:NOT_NULL", "products[0].version:NOT_NULL");
        fixtures.assertViolations(api.patchJson(PRODUCTS, body("products", Collections.nCopies(
                ProductBulkService.MAX_PRODUCTS + 1, row(product))), WRITER), "products:SIZE");
    }

    @Test // W06.4: with nothing but conflicts the answer is a 409, by its cause
    void conflictsOnly_areA409() throws Exception {
        JsonNode stale = fixtures.createProduct();
        JsonNode other = fixtures.createProduct();
        api.expect(patch(row(stale, "description", "changed")), 200);
        String taken = fixtures.createProduct().get("name").asString();

        fixtures.assertConflict(patch(row(other, "name", taken)), ErrorCodes.NAME_NOT_UNIQUE,
                "products[0].name:NAME_NOT_UNIQUE");
        fixtures.assertConflict(patch(row(other, "name", taken), row(stale, "description", "again")),
                ErrorCodes.CONCURRENT_MODIFICATION, "products[0].name:NAME_NOT_UNIQUE",
                "products[1].version:CONCURRENT_MODIFICATION");
    }

    @Test // W06.4, Q-NF-2: more products than one JDBC batch holds, a stale one in the middle: nothing is written
    void staleProductAmongManyBatches_changesNothing() throws Exception {
        int count = 2 * entityManagerFactory.unwrap(SessionFactoryImplementor.class).getSessionFactoryOptions()
                .getJdbcBatchSize() + 2;
        String marker = unique("Batch");
        List<JsonNode> products = new ArrayList<>();
        for (int index = 0; index < count; index++) {
            products.add(fixtures.createProduct("name", marker + " " + index, "description", "before"));
        }
        int middle = count / 2;
        api.expect(patch(row(products.get(middle), "description", "by somebody else")), 200);

        fixtures.assertConflict(patch(products.stream().map(product -> row(product, "description",
                        unique("after"))).toArray()), ErrorCodes.CONCURRENT_MODIFICATION,
                "products[" + middle + "].version:CONCURRENT_MODIFICATION");

        for (int index = 0; index < count; index++) {
            JsonNode stored = read(products.get(index));
            assertThat(stored.get("description").asString())
                    .isEqualTo(index == middle ? "by somebody else" : "before");
            assertThat(stored.get(VERSION).asLong()).isEqualTo(index == middle ? 1 : 0);
        }
    }

    @Test // W06.4: two rows with the same name collide; one that keeps its name is not to blame
    void sameNameInTwoRows_isRefused() throws Exception {
        JsonNode first = fixtures.createProduct();
        JsonNode second = fixtures.createProduct();
        String name = unique("Same");

        fixtures.assertConflict(patch(row(first, "name", name), row(second, "name", name.toUpperCase())),
                ErrorCodes.NAME_NOT_UNIQUE, "products[0].name:NAME_NOT_UNIQUE", "products[1].name:NAME_NOT_UNIQUE");
        fixtures.assertConflict(patch(row(first, "active", true), row(second, "name", first.get("name").asString())),
                ErrorCodes.NAME_NOT_UNIQUE, "products[1].name:NAME_NOT_UNIQUE");
    }

    @Test // W06.4: names count as they are once every row is saved: swapped, and passed on along a chain
    void names_canBeSwappedAndPassedOn() throws Exception {
        List<JsonNode> products = List.of(fixtures.createProduct(), fixtures.createProduct(),
                fixtures.createProduct());
        List<String> names = products.stream().map(product -> product.get("name").asString()).toList();

        api.expect(patch(row(products.get(0), "name", names.get(1)), row(products.get(1), "name", names.get(0))), 200);
        assertThat(read(products.get(0)).get("name").asString()).isEqualTo(names.get(1));
        assertThat(read(products.get(1)).get("name").asString()).isEqualTo(names.get(0));

        String fresh = unique("Fresh");
        api.expect(patch(row(read(products.get(0)), "name", names.get(2)), row(products.get(2), "name", fresh)), 200);
        assertThat(read(products.get(0)).get("name").asString()).isEqualTo(names.get(2));
        assertThat(api.list(PRODUCTS + "?q=" + names.get(2))).extracting(ProductFixtures::id)
                .containsExactly(id(products.get(0)));
    }

    @Test // FM-P-2: one level of parents, judged by what all rows make of the products together
    void parents_areJudgedTogether() throws Exception {
        JsonNode a = fixtures.createProduct();
        JsonNode b = fixtures.createProduct();
        JsonNode c = fixtures.createProduct();
        JsonNode child = fixtures.createProduct("parentProductId", id(c));

        fixtures.assertViolations(patch(row(a, "parentProductId", id(b)), row(b, "parentProductId", id(c))),
                "products[0].parentProductId:PARENT_IS_CHILD", "products[1].parentProductId:PRODUCT_HAS_CHILDREN");
        fixtures.assertViolations(patch(row(c, "parentProductId", id(a)), row(b, "parentProductId", id(b))),
                "products[0].parentProductId:PRODUCT_HAS_CHILDREN", "products[1].parentProductId:PARENT_IS_SELF");
        fixtures.assertViolations(patch(row(a, "parentProductId", id(b)), row(b, "active", false)),
                "products[0].parentProductId:REFERENCE_INACTIVE");

        Map<String, Object> top = row(child, "active", true);
        top.put("parentProductId", null);
        patch(row(a, "parentProductId", id(child)), top, row(c, "parentProductId", id(child)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.products[0].parentProduct.id").value(id(child)))
                .andExpect(jsonPath("$.products[1].parentProduct").doesNotExist())
                .andExpect(jsonPath("$.products[1].usage.children").value(2));
    }

    @Test // FM-P-4: the conversions of the barcodes follow the purchase unit of every product
    void barcodeConversions_followTheUnits() throws Exception {
        long gram = fixtures.unit(ShippedUnit.GRAM);
        long pack = fixtures.unit(ShippedUnit.PACKAGE);
        List<JsonNode> products = List.of(withBarcode(gram), withBarcode(gram));

        api.expect(patch(row(products.get(0), "purchaseUnitId", pack), row(products.get(1), "purchaseUnitId", pack)),
                200);
        for (JsonNode product : products) {
            assertThat(api.list("/api/v1/unit-conversions?productId=" + id(product))).singleElement()
                    .satisfies(conversion -> assertThat(conversion.get("scope").asString()).isEqualTo("BARCODE"));
        }
    }

    private JsonNode withBarcode(long unitId) throws Exception {
        return fixtures.createProduct("barcodes", List.of(body("barcode", UUID.randomUUID().toString(), "amount", 500,
                "unitId", unitId)));
    }

    @Test // Q-SEC-5: changing needs MASTERDATA_WRITE
    void permission() throws Exception {
        JsonNode product = fixtures.createProduct();

        api.patchJson(PRODUCTS, body("products", List.of(row(product, "active", false))), READER)
                .andExpect(status().isForbidden());
    }

    @Test // FM-NU-4, FM-P-7: the answer has the nutrition warnings of every product; they refuse nothing
    void implausibleNutrition_isSavedWithWarnings() throws Exception {
        JsonNode grams = fixtures.createProduct();
        JsonNode kilograms = fixtures.createProduct("nutrition", body("refAmount", 1, "refUnitId",
                fixtures.unit(ShippedUnit.KILOGRAM), "fat", 600));
        JsonNode plausible = fixtures.createProduct("nutrition", body("fat", 1));
        JsonNode without = fixtures.createProduct();

        JsonNode changed = api.expect(patch(row(grams, "nutrition", body("fat", 5, "saturatedFat", 50)),
                row(kilograms, "nutrition", body("carbohydrates", 500)), row(plausible, "description", "x"),
                row(without, "description", "x")), 200).get("products");

        assertThat(changed.get(0).get("nutrition").get("warnings").toString()).isEqualTo(
                "[{\"field\":\"nutrition.saturatedFat\",\"code\":\"SATURATED_FAT_EXCEEDS_FAT\"}]");
        assertThat(changed.get(1).get("nutrition").get("warnings").toString()).isEqualTo(
                "[{\"field\":\"nutrition.refAmount\",\"code\":\"SUM_EXCEEDS_REFERENCE\"}]");
        assertThat(changed.get(2).get("nutrition").get("warnings")).isEmpty();
        assertThat(changed.get(3).has("nutrition")).isFalse();
        assertThat(changed.get(0)).isEqualTo(read(grams));
        assertThat(changed.get(1)).isEqualTo(read(kilograms));
    }

    @Test // FM-NU-1, FM-NU-3: without any value there is no table, as in the CSV file
    void emptyNutrition_makesNoTable() throws Exception {
        JsonNode product = fixtures.createProduct();

        JsonNode changed = api.expect(patch(row(product, "nutrition", cleared("fat"))), 200).get("products").get(0);

        assertThat(changed.has("nutrition")).isFalse();
        assertThat(read(product).has("nutrition")).isFalse();
    }

    @Test // W06.4: the values are checked before the rules that need the stored products, as the contract says
    void violations_areNamedStageByStage() throws Exception {
        JsonNode first = fixtures.createProduct();
        JsonNode second = fixtures.createProduct();
        Map<String, Object> stale = body("id", id(second), VERSION, 7);

        fixtures.assertViolations(patch(row(first, "active", "yes", "minStockAmount", -1), stale),
                "products[0].active:INVALID");
        fixtures.assertViolations(patch(row(first, "minStockAmount", -1, "tareWeight", -1), stale),
                "products[0].minStockAmount:POSITIVE_OR_ZERO", "products[0].tareWeight:POSITIVE_OR_ZERO");
        fixtures.assertConflict(patch(row(first, "minStockAmount", 1), stale), ErrorCodes.CONCURRENT_MODIFICATION,
                "products[1].version:CONCURRENT_MODIFICATION");
    }
}
