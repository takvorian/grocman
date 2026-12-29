package de.tiktak.grocman.masterdata.api;

import static de.tiktak.grocman.masterdata.api.MasterDataClient.LOCATIONS;
import static de.tiktak.grocman.masterdata.api.MasterDataClient.OUTSIDER;
import static de.tiktak.grocman.masterdata.api.MasterDataClient.PRODUCT_GROUPS;
import static de.tiktak.grocman.masterdata.api.MasterDataClient.READER;
import static de.tiktak.grocman.masterdata.api.MasterDataClient.STORES;
import static de.tiktak.grocman.masterdata.api.MasterDataClient.WRITER;
import static de.tiktak.grocman.masterdata.api.MasterDataClient.body;
import static de.tiktak.grocman.masterdata.api.MasterDataClient.unique;
import static de.tiktak.grocman.masterdata.api.ProductFixtures.CONTAINER_TYPES;
import static de.tiktak.grocman.masterdata.api.ProductFixtures.KEY_TYPES;
import static de.tiktak.grocman.masterdata.api.ProductFixtures.KEY_WRITER;
import static de.tiktak.grocman.masterdata.api.ProductFixtures.PRODUCTS;
import static de.tiktak.grocman.masterdata.api.ProductFixtures.id;
import static de.tiktak.grocman.masterdata.api.ProductFixtures.with;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.masterdata.domain.Product;
import de.tiktak.grocman.masterdata.domain.ProductFilter;
import de.tiktak.grocman.masterdata.domain.ProductService;
import de.tiktak.grocman.masterdata.domain.RecordUse;
import de.tiktak.grocman.masterdata.domain.ShippedUnit;
import de.tiktak.grocman.masterdata.domain.TestRecordUses;
import de.tiktak.grocman.masterdata.domain.UnitService;
import de.tiktak.grocman.masterdata.persistence.ProductRepository;
import de.tiktak.grocman.setting.domain.SettingsService;
import de.tiktak.grocman.testsupport.IntegrationTest;
import jakarta.persistence.EntityManagerFactory;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.LongStream;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Products through the API (FM-P, FM-NU, FM-K-4; W03 to W06). */
@IntegrationTest
@Import(TestRecordUses.class)
class ProductsIT {

    private static final int PARALLEL_REQUESTS = 6;

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JsonMapper json;

    @Autowired
    private UnitService units;

    @Autowired
    private ProductService products;

    @Autowired
    private ProductRepository productRows;

    @Autowired
    private SettingsService settings;

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    private MasterDataClient api;
    private ProductFixtures fixtures;

    @BeforeEach
    void setUp() {
        api = new MasterDataClient(mvc, json);
        fixtures = new ProductFixtures(api, units);
    }

    // --- FM-P-1: fields and defaults ----------------------------------------------------------------------------

    @Test // FM-P-1: name and stock unit are enough; everything else has its default or stays empty
    void nameAndStockUnit_areEnough() throws Exception {
        String name = unique("Rice");

        api.postJson(PRODUCTS, fixtures.product("  " + name + " "), WRITER)
                .andExpect(status().isCreated())
                .andExpect(header().string(HttpHeaders.LOCATION, startsWith(PRODUCTS + "/")))
                .andExpect(jsonPath("$.name").value(name))
                .andExpect(jsonPath("$.version").value(0))
                .andExpect(jsonPath("$.kind").value("FOOD"))
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.stockUnit.id").value(fixtures.unit(ShippedUnit.GRAM)))
                .andExpect(jsonPath("$.stockTracked").value(true))
                .andExpect(jsonPath("$.checkStockInRecipes").value(true))
                .andExpect(jsonPath("$.freezable").value(true))
                .andExpect(jsonPath("$.openedCountsAsMissing").value(false))
                .andExpect(jsonPath("$.moveOnOpen").value(false))
                .andExpect(jsonPath("$.dueType").value("BEST_BEFORE"))
                .andExpect(jsonPath("$.neverExpires").value(false))
                .andExpect(jsonPath("$.chillMode").value("NONE"))
                .andExpect(jsonPath("$.keys").isEmpty())
                .andExpect(jsonPath("$.usage.total").value(0))
                .andExpect(jsonPath("$.length()").value(17)); // nothing else: absent, never null
    }

    @Test // W05.5, D74: when a product was created is shown and never changes; the server says it
    void createdAt_isShown() throws Exception {
        JsonNode created = fixtures.createProduct();
        Instant shown = Instant.parse(created.get("createdAt").asString());
        assertThat(shown).isBetween(Instant.now().minus(Duration.ofMinutes(5)), Instant.now().plusSeconds(1));

        JsonNode saved = api.expect(api.putJson(PRODUCTS + "/" + id(created), fixtures.update(created), WRITER), 200);

        assertThat(saved.get("createdAt")).isEqualTo(created.get("createdAt"));
        assertThat(api.list(PRODUCTS + "?q=" + created.get("name").asString()))
                .extracting(product -> product.get("createdAt")).containsExactly(created.get("createdAt"));
    }

    @Test // FM-P-1: both are required; every missing or wrong value is reported
    void nameAndStockUnit_areRequired() throws Exception {
        fixtures.assertViolations(api.postJson(PRODUCTS, body("stockUnitId", 1), WRITER), "name:NOT_NULL");
        fixtures.assertViolations(api.postJson(PRODUCTS, body("name", "  ", "stockUnitId", 1), WRITER),
                "name:REQUIRED");
        fixtures.assertViolations(api.postJson(PRODUCTS, body("name", unique("No unit")), WRITER),
                "stockUnitId:NOT_NULL");
        fixtures.assertViolations(api.postJson(PRODUCTS, body("name", unique("Wrong"), "stockUnitId", -1,
                "purchaseUnitId", -1, "consumeUnitId", -1, "productGroupId", -1, "parentProductId", -1,
                "defaultContainerTypeId", -1, "defaultLocationId", -1, "consumeLocationId", -1, "defaultStoreId", -1,
                "labelText", "two\nlines", "nutrition", body("refUnitId", -1), "keyIds", List.of(-1)), WRITER),
                "stockUnitId:UNIT_UNKNOWN", "purchaseUnitId:UNIT_UNKNOWN", "consumeUnitId:UNIT_UNKNOWN",
                "nutrition.refUnitId:UNIT_UNKNOWN", "productGroupId:UNKNOWN_ID", "parentProductId:UNKNOWN_ID",
                "defaultContainerTypeId:UNKNOWN_ID", "defaultLocationId:UNKNOWN_ID", "consumeLocationId:UNKNOWN_ID",
                "defaultStoreId:UNKNOWN_ID", "keyIds[0]:UNKNOWN_ID", "labelText:TEXT_NOT_SINGLE_LINE");
    }

    @Test // FM-P: every field is stored and read back, and replaced by the next PUT
    void everyField_isStoredAndReplaced() throws Exception {
        JsonNode parent = fixtures.createProduct();
        JsonNode group = fixtures.group();
        JsonNode location = fixtures.location();
        JsonNode freezer = fixtures.location();
        JsonNode store = fixtures.store();
        JsonNode tin = fixtures.containerType();
        long millilitre = fixtures.unit(ShippedUnit.MILLILITRE);
        JsonNode created = fixtures.createProduct("description", "Line 1\nLine 2", "kind", "DISH", "labelText",
                " Short  text ", "active", false, "productGroupId", id(group), "parentProductId", id(parent),
                "stockUnitId", millilitre, "purchaseUnitId", fixtures.unit(ShippedUnit.PACKAGE), "consumeUnitId",
                fixtures.unit(ShippedUnit.TABLESPOON), "defaultContainerTypeId", id(tin), "defaultLocationId",
                id(location), "consumeLocationId", id(freezer), "defaultStoreId", id(store), "stockTracked", true,
                "checkStockInRecipes", false, "freezable", false, "openedCountsAsMissing", true, "moveOnOpen", true,
                "quickConsumeAmount", 0.5, "minStockAmount", 3, "tareWeight", 12.25, "dueType", "USE_BY",
                "defaultDueDays", 0, "dueDaysAfterOpen", 2, "dueDaysAfterFreezing", 90, "dueDaysAfterThawing", 1,
                "chillMode", "DAYS_BEFORE_DUE", "chillDays", 14);

        JsonNode read = api.getJson(PRODUCTS + "/" + id(created));
        assertThat(read).isEqualTo(created);
        assertThat(read.get("description").asString()).isEqualTo("Line 1\nLine 2");
        assertThat(read.get("kind").asString()).isEqualTo("DISH");
        assertThat(read.get("labelText").asString()).isEqualTo("Short text");
        assertThat(read.get("active").asBoolean()).isFalse();
        assertThat(read.get("productGroup").get("name")).isEqualTo(group.get("name"));
        assertThat(read.get("parentProduct").get("name")).isEqualTo(parent.get("name"));
        assertThat(id(read.get("stockUnit"))).isEqualTo(millilitre);
        assertThat(id(read.get("purchaseUnit"))).isEqualTo(fixtures.unit(ShippedUnit.PACKAGE));
        assertThat(id(read.get("consumeUnit"))).isEqualTo(fixtures.unit(ShippedUnit.TABLESPOON));
        assertThat(read.get("defaultContainerType").get("name")).isEqualTo(tin.get("name"));
        assertThat(id(read.get("defaultLocation"))).isEqualTo(id(location));
        assertThat(id(read.get("consumeLocation"))).isEqualTo(id(freezer));
        assertThat(id(read.get("defaultStore"))).isEqualTo(id(store));
        assertThat(read.get("checkStockInRecipes").asBoolean()).isFalse();
        assertThat(read.get("freezable").asBoolean()).isFalse();
        assertThat(read.get("openedCountsAsMissing").asBoolean()).isTrue();
        assertThat(read.get("moveOnOpen").asBoolean()).isTrue();
        assertThat(read.get("quickConsumeAmount").decimalValue()).isEqualByComparingTo("0.5");
        assertThat(read.get("minStockAmount").decimalValue()).isEqualByComparingTo("3");
        assertThat(read.get("tareWeight").decimalValue()).isEqualByComparingTo("12.25");
        assertThat(read.get("dueType").asString()).isEqualTo("USE_BY");
        assertThat(read.get("defaultDueDays").asInt()).isZero();
        assertThat(read.get("dueDaysAfterOpen").asInt()).isEqualTo(2);
        assertThat(read.get("dueDaysAfterFreezing").asInt()).isEqualTo(90);
        assertThat(read.get("dueDaysAfterThawing").asInt()).isEqualTo(1);
        assertThat(read.get("chillMode").asString()).isEqualTo("DAYS_BEFORE_DUE");
        assertThat(read.get("chillDays").asInt()).isEqualTo(14);

        api.putJson(PRODUCTS + "/" + id(created), fixtures.update(created), WRITER)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(1))
                .andExpect(jsonPath("$.length()").value(17)); // everything optional is gone
    }

    @Test // FM-P-1: the update names every switch; amounts and days have their limits
    void invalidValues_areFieldErrors() throws Exception {
        JsonNode product = fixtures.createProduct();
        fixtures.assertViolations(api.putJson(PRODUCTS + "/" + id(product),
                body("name", "x", "version", 0), WRITER), "kind:NOT_NULL", "active:NOT_NULL", "stockUnitId:NOT_NULL",
                "stockTracked:NOT_NULL", "checkStockInRecipes:NOT_NULL", "freezable:NOT_NULL",
                "openedCountsAsMissing:NOT_NULL", "moveOnOpen:NOT_NULL", "dueType:NOT_NULL", "neverExpires:NOT_NULL",
                "chillMode:NOT_NULL", "keyIds:NOT_NULL");
        fixtures.assertViolations(api.postJson(PRODUCTS, with(fixtures.product(unique("Bad")), "quickConsumeAmount", 0,
                "minStockAmount", -1, "tareWeight", -1, "defaultDueDays", -1, "dueDaysAfterOpen", 36_501,
                "nutrition", body("refAmount", 0, "fat", -1, "salt", new BigDecimal("0.00001"))), WRITER),
                "quickConsumeAmount:POSITIVE", "minStockAmount:POSITIVE_OR_ZERO", "tareWeight:POSITIVE_OR_ZERO",
                "defaultDueDays:POSITIVE_OR_ZERO", "dueDaysAfterOpen:MAX", "nutrition.refAmount:POSITIVE",
                "nutrition.fat:POSITIVE_OR_ZERO", "nutrition.salt:AMOUNT");
    }

    @Test // FM-CH-1: a chill mode needs its days
    void chillMode_needsDays() throws Exception {
        fixtures.assertViolations(api.postJson(PRODUCTS, with(fixtures.product(unique("Milk")), "chillMode",
                "DAYS_AFTER_PURCHASE"), WRITER), "chillDays:NOT_NULL");
    }

    @Test // FM-P, D35: a product may keep without limit; its days until a due date are absent, never a far-off date
    void neverExpires_isStoredAndReplaced() throws Exception {
        JsonNode salt = fixtures.createProduct("neverExpires", true, "chillMode", "DAYS_AFTER_PURCHASE",
                "chillDays", 3);

        assertThat(api.getJson(PRODUCTS + "/" + id(salt))).isEqualTo(salt);
        assertThat(salt.get("neverExpires").asBoolean()).isTrue();
        assertThat(salt.get("chillMode").asString()).isEqualTo("DAYS_AFTER_PURCHASE");
        for (String days : List.of("defaultDueDays", "dueDaysAfterOpen", "dueDaysAfterFreezing",
                "dueDaysAfterThawing")) {
            assertThat(salt.get(days)).as(days).isNull();
        }
        api.putJson(PRODUCTS + "/" + id(salt), fixtures.update(salt, "defaultDueDays", 30), WRITER)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.neverExpires").value(false))
                .andExpect(jsonPath("$.defaultDueDays").value(30));
    }

    @Test // D35: the refused chill mode is reported alone, not the days it would need
    void neverExpires_doesNotAskForTheDaysOfARefusedMode() throws Exception {
        fixtures.assertViolations(api.postJson(PRODUCTS, with(fixtures.product(unique("Salt")), "neverExpires", true,
                "chillMode", "DAYS_BEFORE_DUE"), WRITER), "chillMode:NEVER_EXPIRES");
        fixtures.assertViolations(api.postJson(PRODUCTS, with(fixtures.product(unique("Salt")), "neverExpires", true,
                "chillMode", "DAYS_AFTER_PURCHASE"), WRITER), "chillDays:NOT_NULL");
    }

    @Test // FM-P, D35: what needs a due date is refused for a product without one, also 0 days, in both languages
    void neverExpires_refusesWhatNeedsADueDate() throws Exception {
        JsonNode product = fixtures.createProduct();
        Object[] refused = {"neverExpires", true, "defaultDueDays", 0, "dueDaysAfterOpen", 2, "dueDaysAfterFreezing",
                90, "dueDaysAfterThawing", 1, "chillMode", "DAYS_BEFORE_DUE", "chillDays", 14};
        String[] violations = {"defaultDueDays:NEVER_EXPIRES", "dueDaysAfterOpen:NEVER_EXPIRES",
                "dueDaysAfterFreezing:NEVER_EXPIRES", "dueDaysAfterThawing:NEVER_EXPIRES", "chillMode:NEVER_EXPIRES"};

        fixtures.assertViolations(api.postJson(PRODUCTS, with(fixtures.product(unique("Salt")), refused), WRITER),
                violations);
        fixtures.assertViolations(api.putJson(PRODUCTS + "/" + id(product), fixtures.update(product, refused), WRITER),
                violations);
    }

    @ParameterizedTest // FM-P, D35: each value alone is refused at its own field
    @CsvSource({"defaultDueDays, 5", "dueDaysAfterOpen, 5", "dueDaysAfterFreezing, 5", "dueDaysAfterThawing, 5"})
    void neverExpires_refusesEachNumberOfDays(String field, int days) throws Exception {
        fixtures.assertViolations(api.postJson(PRODUCTS, with(fixtures.product(unique("Salt")), "neverExpires", true,
                field, days), WRITER), field + ":NEVER_EXPIRES");
    }

    @Test // FM-P, D11: the name is unique ignoring case and accents, also under concurrent creation
    void names_areUnique() throws Exception {
        String name = unique("Cr\u00e8me");
        JsonNode first = fixtures.createProduct("name", name);
        api.postJson(PRODUCTS, fixtures.product(name.toUpperCase(Locale.ROOT).replace("\u00c8", "E")), WRITER)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCodes.NAME_NOT_UNIQUE));
        api.putJson(PRODUCTS + "/" + id(first), fixtures.update(first), WRITER).andExpect(status().isOk());

        Map<String, Object> raced = fixtures.product(unique("Raced"));
        List<Integer> statuses = MasterDataClient.parallel(PARALLEL_REQUESTS,
                () -> api.postJson(PRODUCTS, raced, WRITER).andReturn().getResponse().getStatus());
        assertThat(statuses).containsOnlyOnce(201).containsOnly(201, 409);
    }

    @Test // API-C-6, Q-SEC-5: version and permissions
    void versionsAndPermissions_areChecked() throws Exception {
        JsonNode product = fixtures.createProduct();
        String path = PRODUCTS + "/" + id(product);
        api.expect(api.putJson(path, fixtures.update(product, "description", "Edited"), WRITER), 200);

        api.putJson(path, fixtures.update(product), WRITER).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCodes.CONCURRENT_MODIFICATION));
        api.deleteAs(path, 0, WRITER).andExpect(status().isConflict());
        api.getAs(PRODUCTS, OUTSIDER).andExpect(status().isForbidden());
        api.getAs(path, OUTSIDER).andExpect(status().isForbidden());
        api.postJson(PRODUCTS, fixtures.product(unique("No")), READER).andExpect(status().isForbidden());
        api.putJson(path, fixtures.update(product), READER).andExpect(status().isForbidden());
        api.deleteAs(path, 1, READER).andExpect(status().isForbidden());
        api.getAs(PRODUCTS + "/999999999", READER).andExpect(status().isNotFound());
    }

    @Test // FM conventions: an inactive record cannot be chosen anew, but a product keeps the one it has
    void inactiveReferences_areKeptButNotChosen() throws Exception {
        JsonNode location = fixtures.location();
        JsonNode product = fixtures.createProduct("defaultLocationId", id(location));
        api.expect(api.putJson(LOCATIONS + "/" + id(location), body("name", location.get("name").asString(), "type",
                "NORMAL", "active", false, "version", 0), WRITER), 200);

        api.putJson(PRODUCTS + "/" + id(product), fixtures.update(product, "defaultLocationId", id(location)), WRITER)
                .andExpect(status().isOk());
        fixtures.assertViolations(api.postJson(PRODUCTS, with(fixtures.product(unique("New")), "defaultLocationId",
                id(location)), WRITER), "defaultLocationId:REFERENCE_INACTIVE");
        fixtures.assertViolations(api.putJson(PRODUCTS + "/" + id(product), fixtures.update(product,
                "defaultLocationId", id(location), "consumeLocationId", id(location)), WRITER),
                "consumeLocationId:REFERENCE_INACTIVE");
    }

    /** Every reference of a product, with the way to create, use and deactivate its record. */
    private enum Reference {
        PRODUCT_GROUP("productGroupId"), PARENT("parentProductId"), STOCK_UNIT("stockUnitId"),
        PURCHASE_UNIT("purchaseUnitId"), CONSUME_UNIT("consumeUnitId"), CONTAINER_TYPE("defaultContainerTypeId"),
        DEFAULT_LOCATION("defaultLocationId"), CONSUME_LOCATION("consumeLocationId"), STORE("defaultStoreId"),
        NUTRITION_UNIT("nutrition.refUnitId");

        private final String field;

        Reference(String field) {
            this.field = field;
        }

        /** The property and value of a request that refers to {@code id}. */
        Object[] to(long id) {
            return this == NUTRITION_UNIT ? new Object[] {"nutrition", body("refUnitId", id)}
                    : new Object[] {field, id};
        }
    }

    private long createReferenced(Reference reference) throws Exception {
        return switch (reference) {
            case PRODUCT_GROUP -> id(fixtures.group());
            case PARENT -> id(fixtures.createProduct());
            case STOCK_UNIT, PURCHASE_UNIT, CONSUME_UNIT, NUTRITION_UNIT -> new UnitApi(mvc, json).createUnitId();
            case CONTAINER_TYPE -> id(fixtures.containerType());
            case DEFAULT_LOCATION, CONSUME_LOCATION -> id(fixtures.location());
            case STORE -> id(fixtures.store());
        };
    }

    private void deactivate(Reference reference, long id) throws Exception {
        String path = switch (reference) {
            case PRODUCT_GROUP -> PRODUCT_GROUPS;
            case PARENT -> PRODUCTS;
            case STOCK_UNIT, PURCHASE_UNIT, CONSUME_UNIT, NUTRITION_UNIT -> UnitApi.UNITS;
            case CONTAINER_TYPE -> CONTAINER_TYPES;
            case DEFAULT_LOCATION, CONSUME_LOCATION -> LOCATIONS;
            case STORE -> STORES;
        };
        fixtures.deactivate(path + "/" + id);
    }

    @ParameterizedTest // FM-P-1, FM-P-2, FM-P-8: every reference: an inactive record stays, but is not chosen anew
    @EnumSource(Reference.class)
    void inactiveRecord_isKeptOnlyWhereItIs(Reference reference) throws Exception {
        long referenced = createReferenced(reference);
        JsonNode product = fixtures.createProduct(reference.to(referenced));
        JsonNode other = fixtures.createProduct(reference.to(createReferenced(reference)));
        deactivate(reference, referenced);

        api.putJson(PRODUCTS + "/" + id(product), with(fixtures.update(product, "description", "Edited"),
                reference.to(referenced)), WRITER).andExpect(status().isOk());

        String refused = reference.field + ":REFERENCE_INACTIVE";
        fixtures.assertViolations(api.postJson(PRODUCTS, with(fixtures.product(unique("New")),
                reference.to(referenced)), WRITER), refused);
        fixtures.assertViolations(api.putJson(PRODUCTS + "/" + id(other), fixtures.update(other,
                reference.to(referenced)), WRITER), refused);
    }

    // --- FM-P-2, FM-P-3 -----------------------------------------------------------------------------------------

    @Test // FM-P-2: one level only: no grandparents, from either side, and no product below itself
    void parents_haveOneLevel() throws Exception {
        JsonNode parent = fixtures.createProduct();
        JsonNode child = fixtures.createProduct("parentProductId", id(parent));
        JsonNode other = fixtures.createProduct();

        fixtures.assertViolations(api.postJson(PRODUCTS, with(fixtures.product(unique("Grandchild")),
                "parentProductId", id(child)), WRITER), "parentProductId:PARENT_IS_CHILD");
        fixtures.assertViolations(api.putJson(PRODUCTS + "/" + id(parent),
                fixtures.update(parent, "parentProductId", id(other)), WRITER), "parentProductId:PRODUCT_HAS_CHILDREN");
        fixtures.assertViolations(api.putJson(PRODUCTS + "/" + id(other),
                fixtures.update(other, "parentProductId", id(other)), WRITER), "parentProductId:PARENT_IS_SELF");
        api.getAs(PRODUCTS + "/" + id(parent), READER).andExpect(jsonPath("$.usage.children").value(1));

        // the child becomes independent, then the former parent may get a parent
        api.expect(api.putJson(PRODUCTS + "/" + id(child), fixtures.update(child), WRITER), 200);
        api.putJson(PRODUCTS + "/" + id(parent), fixtures.update(parent, "parentProductId", id(other)), WRITER)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.parentProduct.id").value(id(other)));
    }

    @Test // FM-P-3: without tracked stock there is no minimum stock; 0 says the same as none
    void untrackedStock_hasNoMinimum() throws Exception {
        JsonNode salt = fixtures.createProduct("stockTracked", false, "minStockAmount", 0);
        assertThat(salt.get("stockTracked").asBoolean()).isFalse();

        fixtures.assertViolations(api.putJson(PRODUCTS + "/" + id(salt), fixtures.update(salt, "stockTracked", false,
                "minStockAmount", 1), WRITER), "minStockAmount:STOCK_NOT_TRACKED");
    }

    // --- FM-P-8 -------------------------------------------------------------------------------------------------

    @Test // FM-P-8: a product with children or uses of other modules is deactivated, not deleted
    void usedProduct_isOnlyDeactivated() throws Exception {
        JsonNode parent = fixtures.createProduct();
        JsonNode child = fixtures.createProduct("parentProductId", id(parent));
        JsonNode stocked = fixtures.createProduct();
        TestRecordUses.use(RecordUse.PRODUCT_STOCK_ENTRIES, id(stocked), 2);

        for (JsonNode used : List.of(parent, stocked)) {
            api.deleteAs(PRODUCTS + "/" + id(used), 0, WRITER)
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value(ErrorCodes.PRODUCT_IN_USE));
        }
        api.putJson(PRODUCTS + "/" + id(stocked), fixtures.update(stocked, "active", false), WRITER)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.usage.stockEntries").value(2))
                .andExpect(jsonPath("$.usage.total").value(2));

        // readable, but not in a selection list
        api.getAs(PRODUCTS + "/" + id(stocked), READER).andExpect(jsonPath("$.active").value(false));
        String name = stocked.get("name").asString();
        assertThat(api.list(PRODUCTS + "?q=" + name)).hasSize(1);
        assertThat(api.list(PRODUCTS + "?active=true&q=" + name)).isEmpty();

        api.deleteAs(PRODUCTS + "/" + id(child), 0, WRITER).andExpect(status().isNoContent());
        api.deleteAs(PRODUCTS + "/" + id(parent), 0, WRITER).andExpect(status().isNoContent());
        api.getAs(PRODUCTS + "/" + id(parent), READER).andExpect(status().isNotFound());
    }

    @Test // FM-P-8: the records a product refers to report the use and cannot be deleted
    void referencedRecords_areInUse() throws Exception {
        JsonNode group = fixtures.group();
        JsonNode location = fixtures.location();
        JsonNode consume = fixtures.location();
        JsonNode store = fixtures.store();
        JsonNode tin = fixtures.containerType();
        UnitApi unitApi = new UnitApi(mvc, json);
        JsonNode product = fixtures.createProduct("productGroupId", id(group), "defaultLocationId", id(location),
                "consumeLocationId", id(consume), "defaultStoreId", id(store), "defaultContainerTypeId", id(tin));

        assertInUse(PRODUCT_GROUPS, id(group), "$.usage.products", ErrorCodes.PRODUCT_GROUP_IN_USE);
        assertInUse(LOCATIONS, id(location), "$.usage.defaultLocationForProducts", ErrorCodes.LOCATION_IN_USE);
        assertInUse(LOCATIONS, id(consume), "$.usage.consumeLocationForProducts", ErrorCodes.LOCATION_IN_USE);
        assertInUse(STORES, id(store), "$.usage.products", ErrorCodes.STORE_IN_USE);
        assertInUse(CONTAINER_TYPES, id(tin), "$.usageCount", ErrorCodes.CONTAINER_TYPE_IN_USE);
        long version = 0;
        for (String role : List.of("stockUnitId", "purchaseUnitId", "consumeUnitId", "nutrition")) {
            long unit = unitApi.createUnitId();
            Object value = role.equals("nutrition") ? body("refUnitId", unit) : unit;
            api.expect(api.putJson(PRODUCTS + "/" + id(product), fixtures.update(product, "version", version, role,
                    value), WRITER), 200);
            version++;
            assertInUse(UnitApi.UNITS, unit, "$.usageCount", ErrorCodes.UNIT_IN_USE);
        }
        long everywhere = unitApi.createUnitId();
        api.expect(api.putJson(PRODUCTS + "/" + id(product), fixtures.update(product, "version", version,
                "stockUnitId", everywhere, "purchaseUnitId", everywhere), WRITER), 200);
        assertInUse(UnitApi.UNITS, everywhere, "$.usageCount", ErrorCodes.UNIT_IN_USE);
        api.deleteAs(PRODUCT_GROUPS + "/" + id(group), 0, WRITER).andExpect(status().isNoContent());
    }

    private void assertInUse(String path, long id, String countPath, String code) throws Exception {
        api.getAs(path + "/" + id, READER).andExpect(jsonPath(countPath).value(1));
        api.deleteAs(path + "/" + id, 0, WRITER).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(code));
    }

    @Test // API-MD: a page of products costs a constant number of statements, however many it shows
    void list_usesAConstantNumberOfStatements() throws Exception {
        String marker = unique("Page");
        long tags = fixtures.keyType("PRODUCT");
        for (int index = 0; index < 5; index++) {
            fixtures.createProduct("name", marker + index, "productGroupId", id(fixtures.group()), "stockUnitId",
                    new UnitApi(mvc, json).createUnitId(), "defaultLocationId", id(fixtures.location()),
                    "parentProductId", id(fixtures.createProduct()), "nutrition", body("fat", 1), "keyIds",
                    List.of(id(fixtures.key(tags, "Tag " + index))));
        }

        assertThat(statementsOfList(marker, 4)).isEqualTo(statementsOfList(marker, 2));
    }

    @Test // W27.1: products without any barcode, or with one
    void list_filtersByBarcode() throws Exception {
        String marker = unique("Oats");
        long without = id(fixtures.createProduct("name", marker + " a"));
        long with = id(fixtures.createProduct("name", marker + " b", "barcodes", List.of(
                body("barcode", UUID.randomUUID().toString()), body("barcode", UUID.randomUUID().toString()))));
        String found = PRODUCTS + "?q=" + marker;

        assertThat(api.list(found).stream().map(ProductFixtures::id)).containsExactly(without, with);
        assertThat(api.list(found + "&hasBarcode=false").stream().map(ProductFixtures::id)).containsExactly(without);
        assertThat(api.list(found + "&hasBarcode=true").stream().map(ProductFixtures::id)).containsExactly(with);
    }

    @Test // W27.1, Q-NF-5: "new since" a day that begins at midnight in the time zone of the installation
    void list_filtersByDayOfCreation() throws Exception {
        String marker = unique("Oats");
        long product = id(fixtures.createProduct("name", marker));
        ZoneId zone = settings.timeZone();
        LocalDate created = productRows.findById(product).orElseThrow().getCreatedAt().atZone(zone).toLocalDate();
        String since = PRODUCTS + "?q=" + marker + "&createdSince=";

        assertThat(api.list(since + created)).hasSize(1);
        assertThat(api.list(since + created.minusDays(1))).hasSize(1);
        assertThat(api.list(since + created.plusDays(1))).isEmpty();
        for (String invalid : List.of("yesterday", "2026-02-30", "1899-12-31", "10000-01-01")) {
            fixtures.assertViolations(api.getAs(since + invalid, READER), "createdSince:INVALID");
        }
        fixtures.assertViolations(api.getAs(PRODUCTS + "?hasBarcode=perhaps&kind=DRINK", READER),
                "hasBarcode:INVALID", "kind:INVALID");
        fixtures.assertViolations(api.getAs(PRODUCTS + "?q=" + "x".repeat(101), READER), "q:SIZE");
    }

    /** A first page smaller than the total, so that both sizes also need the count query. */
    private long statementsOfList(String marker, int size) {
        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.setStatisticsEnabled(true);
        try {
            statistics.clear();
            ProductFilter filter = new ProductFilter(marker, null, null, null, null, null, null, null, null, null,
                    null, null);
            assertThat(products.list(filter, PageRequest.of(0, size)).getContent()).hasSize(size);
            return statistics.getPrepareStatementCount();
        } finally {
            statistics.setStatisticsEnabled(false);
        }
    }

    // --- FM-NU --------------------------------------------------------------------------------------------------

    @Test // FM-NU-1, FM-NU-2: per 100 g unless said otherwise; unknown values are absent, 0 stays 0; kJ is derived
    void nutrition_isStoredPerReferenceAmount() throws Exception {
        JsonNode egg = fixtures.createProduct("nutrition", body("energyKcal", 155, "fat", 11, "saturatedFat", 3.3,
                "sugar", 0));

        JsonNode nutrition = egg.get("nutrition");
        assertThat(nutrition.get("refAmount").decimalValue()).isEqualByComparingTo("100");
        assertThat(id(nutrition.get("refUnit"))).isEqualTo(fixtures.unit(ShippedUnit.GRAM));
        assertThat(nutrition.get("energyKcal").decimalValue()).isEqualByComparingTo("155");
        assertThat(nutrition.get("energyKj").decimalValue()).isEqualByComparingTo("649");
        assertThat(nutrition.get("saturatedFat").decimalValue()).isEqualByComparingTo("3.3");
        assertThat(nutrition.get("sugar").decimalValue()).isZero();
        assertThat(nutrition.get("protein")).isNull();
        assertThat(nutrition.get("warnings")).isEmpty();

        JsonNode milk = fixtures.createProduct("stockUnitId", fixtures.unit(ShippedUnit.LITRE), "nutrition", body());
        assertThat(id(milk.get("nutrition").get("refUnit"))).isEqualTo(fixtures.unit(ShippedUnit.MILLILITRE));

        JsonNode perPiece = fixtures.createProduct("nutrition", body("refAmount", 1, "refUnitId",
                fixtures.unit(ShippedUnit.PIECE), "energyKcal", 80));
        assertThat(perPiece.get("nutrition").get("refAmount").decimalValue()).isEqualByComparingTo("1");
        assertThat(id(perPiece.get("nutrition").get("refUnit"))).isEqualTo(fixtures.unit(ShippedUnit.PIECE));
    }

    @Test // FM-NU-4: implausible values are saved and reported as warnings
    void implausibleNutrition_isSavedWithWarnings() throws Exception {
        JsonNode created = fixtures.createProduct("nutrition", body("fat", 60, "saturatedFat", 61, "carbohydrates",
                50, "sugar", 51));

        for (JsonNode product : List.of(created, api.getJson(PRODUCTS + "/" + id(created)))) {
            assertThat(warnings(product)).containsExactly("nutrition.saturatedFat:SATURATED_FAT_EXCEEDS_FAT",
                    "nutrition.sugar:SUGAR_EXCEEDS_CARBOHYDRATES", "nutrition.refAmount:SUM_EXCEEDS_REFERENCE");
        }
        JsonNode listed = api.list(PRODUCTS + "?q=" + created.get("name").asString()).getFirst();
        assertThat(listed.get("nutrition").get("warnings")).isNull();
        assertThat(listed.get("nutrition").get("fat")).isEqualTo(created.get("nutrition").get("fat"));
    }

    @Test // FM-NU-4: the sum is compared in grams: kilograms are converted, pieces cannot be judged
    void nutritionSum_isComparedInGrams() throws Exception {
        Map<String, Object> values = body("fat", 600, "carbohydrates", 500);
        JsonNode perKilogram = fixtures.createProduct("nutrition", with(values, "refAmount", 1, "refUnitId",
                fixtures.unit(ShippedUnit.KILOGRAM)));
        assertThat(warnings(perKilogram)).containsExactly("nutrition.refAmount:SUM_EXCEEDS_REFERENCE");

        JsonNode perPortion = fixtures.createProduct("nutrition", with(values, "refAmount", 1, "refUnitId",
                new UnitApi(mvc, json).createUnitId()));
        assertThat(warnings(perPortion)).isEmpty();
    }

    private static List<String> warnings(JsonNode product) {
        List<String> warnings = new ArrayList<>();
        product.get("nutrition").get("warnings").forEach(warning -> warnings.add(warning.get("field").asString() + ":"
                + warning.get("code").asString()));
        return warnings;
    }

    // --- FM-K-4 -------------------------------------------------------------------------------------------------

    @Test // FM-K-4, FM-K-3: tags from key types for products, shown as badges, filterable, not deletable while used
    void tags_areKeysForProducts() throws Exception {
        long type = fixtures.keyType("PRODUCT");
        JsonNode organic = fixtures.key(type, "Organic");
        JsonNode reserve = fixtures.key(type, "Reserve");
        JsonNode product = fixtures.createProduct("keyIds", List.of(id(reserve), id(organic)));
        JsonNode untagged = fixtures.createProduct();

        assertThat(product.get("keys")).hasSize(2);
        assertThat(product.get("keys").get(0).get("name").asString()).isEqualTo("Organic"); // order of the keys
        assertThat(product.get("keys").get(0).get("color").asString()).isEqualTo("#11AA22");
        assertThat(api.list(PRODUCTS + "?keyId=" + id(organic))).singleElement().isEqualTo(product);

        String keyPath = KEY_TYPES + "/" + type + "/keys/" + id(organic);
        api.getAs(keyPath, KEY_WRITER).andExpect(jsonPath("$.usageCount").value(1));
        api.deleteAs(keyPath, 0, KEY_WRITER).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCodes.KEY_IN_USE));

        // an inactive key stays on the product, but no other product gets it
        api.expect(api.putJson(keyPath, body("name", "Organic", "color", "#11AA22", "isDefault", false, "active",
                false, "version", 0), KEY_WRITER), 200);
        JsonNode updated = api.expect(api.putJson(PRODUCTS + "/" + id(product), fixtures.update(product, "keyIds",
                List.of(id(organic))), WRITER), 200);
        assertThat(updated.get("version").asLong()).isEqualTo(1);
        assertThat(updated.get("keys")).singleElement()
                .satisfies(key -> assertThat(key.get("active").asBoolean()).isFalse());
        fixtures.assertViolations(api.putJson(PRODUCTS + "/" + id(untagged), fixtures.update(untagged, "keyIds",
                List.of(id(organic))), WRITER), "keyIds[0]:REFERENCE_INACTIVE");

        api.deleteAs(PRODUCTS + "/" + id(product), 1, WRITER).andExpect(status().isNoContent());
        api.deleteAs(keyPath, 1, KEY_WRITER).andExpect(status().isNoContent());
    }

    @Test // FM-K-4, API-C-6: changing only the tags is a change of the product: the version counts
    void changedTags_raiseTheVersion() throws Exception {
        JsonNode key = fixtures.key(fixtures.keyType("PRODUCT"), "Spare");
        JsonNode product = fixtures.createProduct();

        JsonNode tagged = api.expect(api.putJson(PRODUCTS + "/" + id(product), fixtures.update(product, "keyIds",
                List.of(id(key))), WRITER), 200);

        assertThat(tagged.get("version").asLong()).isEqualTo(1);
        api.putJson(PRODUCTS + "/" + id(product), fixtures.update(product), WRITER).andExpect(status().isConflict());
    }

    @Test // FM-K-4: keys for bookings are no tags; each tag once
    void otherKeysAndDuplicates_areRefused() throws Exception {
        long reason = id(fixtures.key(fixtures.keyType("BOOKING"), "Reason"));
        long tag = id(fixtures.key(fixtures.keyType("PRODUCT"), "Tag"));

        fixtures.assertViolations(api.postJson(PRODUCTS, with(fixtures.product(unique("Tagged")), "keyIds",
                List.of(tag, reason, tag)), WRITER), "keyIds:DUPLICATE", "keyIds[1]:KEY_NOT_FOR_PRODUCTS");
    }

    @Test // FM-K-4: the number of tags is limited, before anything is looked up
    void tooManyTags_areAFieldError() throws Exception {
        List<Long> tooMany = LongStream.rangeClosed(1, Product.MAX_KEYS + 1L).boxed().toList();
        JsonNode product = fixtures.createProduct();

        fixtures.assertViolations(api.postJson(PRODUCTS, with(fixtures.product(unique("Tagged")), "keyIds", tooMany),
                WRITER), "keyIds:SIZE");
        fixtures.assertViolations(api.putJson(PRODUCTS + "/" + id(product), fixtures.update(product, "keyIds",
                tooMany), WRITER), "keyIds:SIZE");
    }

    @Test // FM-K-4: the largest allowed number of tags can be stored
    void mostTags_areStored() throws Exception {
        long type = fixtures.keyType("PRODUCT");
        List<Long> most = new ArrayList<>();
        for (int index = 0; index < Product.MAX_KEYS; index++) {
            most.add(id(fixtures.key(type, "Tag " + index)));
        }

        assertThat(fixtures.createProduct("keyIds", most).get("keys")).hasSize(Product.MAX_KEYS);
    }

    // --- API-MD /products: list ----------------------------------------------------------------------------------

    @Test // API-MD, W03 to W06: every filter alone and combined
    void list_filters() throws Exception {
        String marker = unique("Filter");
        JsonNode group = fixtures.group();
        JsonNode location = fixtures.location();
        JsonNode store = fixtures.store();
        JsonNode parent = fixtures.createProduct("name", marker + " Parent", "productGroupId", id(group));
        JsonNode child = fixtures.createProduct("name", marker + " Child", "parentProductId", id(parent),
                "defaultLocationId", id(location), "defaultStoreId", id(store), "stockTracked", false);
        JsonNode dish = fixtures.createProduct("name", marker + " D\u00edsh 100%", "kind", "DISH", "active", false);

        String base = PRODUCTS + "?q=" + marker.toUpperCase(Locale.ROOT);
        assertThat(api.list(base)).containsExactly(child, dish, withChildren(parent)); // by name
        assertFound(base + "&active=false", dish);
        assertFound(base + "&kind=DISH", dish);
        assertFound(base + "&productGroupId=" + id(group), parent);
        assertFound(base + "&parentProductId=" + id(parent), child);
        assertFound(base + "&topLevel=false", child);
        assertFound(base + "&topLevel=true", dish, parent);
        assertFound(base + "&locationId=" + id(location), child);
        assertFound(base + "&storeId=" + id(store), child);
        assertFound(base + "&stockTracked=false", child);
        assertFound(base + "&kind=FOOD&topLevel=true&active=true", parent);
        assertFound(PRODUCTS + "?q=dish 100%", dish);
    }

    private JsonNode withChildren(JsonNode parent) throws Exception {
        return api.getJson(PRODUCTS + "/" + id(parent));
    }

    private void assertFound(String path, JsonNode... expected) throws Exception {
        assertThat(api.list(path)).extracting(ProductFixtures::id)
                .containsExactly(List.of(expected).stream().map(ProductFixtures::id).toArray(Long[]::new));
    }

    @Test // Q-UX-2, D11: sorting by references uses their comparison keys; products without one come last, both ways
    void list_sorts() throws Exception {
        String marker = unique("Sort");
        long early = id(api.create(PRODUCT_GROUPS, body("name", unique("\u00c4 early"), "active", true)));
        long late = id(api.create(PRODUCT_GROUPS, body("name", unique("b late"), "active", true)));
        JsonNode none = fixtures.createProduct("name", marker + " 1");
        JsonNode second = fixtures.createProduct("name", marker + " 2", "productGroupId", late, "minStockAmount", 1);
        JsonNode first = fixtures.createProduct("name", marker + " 3", "productGroupId", early, "minStockAmount", 5);

        String base = PRODUCTS + "?q=" + marker + "&sort=";
        assertFound(base + "productGroup", first, second, none);
        assertFound(base + "productGroup,desc", second, first, none);
        assertFound(base + "minStockAmount", second, first, none);
        assertFound(base + "minStockAmount,desc", first, second, none);
        assertFound(base + "name,desc", first, second, none);
        assertFound(base + "createdAt", none, second, first);
        assertFound(base + "createdAt,desc", first, second, none);
        for (String field : List.of("kind", "defaultLocation", "defaultStore", "stockTracked", "active", "id")) {
            assertThat(api.list(base + field)).as(field).hasSize(3);
        }
        api.getAs(base + "description", READER).andExpect(status().isBadRequest());
        api.getAs(PRODUCTS + "?q=" + marker + "&size=2&page=1", READER)
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.content.length()").value(1));
    }
}
