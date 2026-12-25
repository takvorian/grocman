package de.tiktak.grocman.masterdata.api;

import static de.tiktak.grocman.masterdata.api.MasterDataClient.READER;
import static de.tiktak.grocman.masterdata.api.MasterDataClient.WRITER;
import static de.tiktak.grocman.masterdata.api.MasterDataClient.body;
import static de.tiktak.grocman.masterdata.api.MasterDataClient.unique;
import static de.tiktak.grocman.masterdata.api.ProductFixtures.PRODUCTS;
import static de.tiktak.grocman.masterdata.api.ProductFixtures.id;
import static de.tiktak.grocman.masterdata.api.ProductImportClient.assertCounts;
import static de.tiktak.grocman.masterdata.api.ProductImportClient.changes;
import static de.tiktak.grocman.masterdata.api.ProductImportClient.errors;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.masterdata.domain.ShippedUnit;
import de.tiktak.grocman.masterdata.domain.UnitService;
import de.tiktak.grocman.testsupport.IntegrationTest;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** CSV export and import of products (W06.5, FM-P-7, Q-SEC-5). */
@IntegrationTest
class ProductCsvIT {

    private static final String EXPORT = PRODUCTS + "/export";
    private static final String ENGLISH = "en";
    private static final String HEADER = "id,name,description,kind,labelText,active,productGroup,parentProduct,"
            + "stockUnit,purchaseUnit,consumeUnit,defaultContainerType,defaultLocation,consumeLocation,defaultStore,"
            + "stockTracked,checkStockInRecipes,freezable,openedCountsAsMissing,moveOnOpen,quickConsumeAmount,"
            + "minStockAmount,tareWeight,dueType,neverExpires,defaultDueDays,dueDaysAfterOpen,dueDaysAfterFreezing,"
            + "dueDaysAfterThawing,chillMode,chillDays,keys,nutritionRefAmount,nutritionRefUnit,energyKcal,fat,"
            + "saturatedFat,carbohydrates,sugar,fibre,protein,salt";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JsonMapper json;

    @Autowired
    private UnitService units;

    private MasterDataClient api;
    private ProductFixtures fixtures;
    private ProductImportClient csv;

    @BeforeEach
    void setUp() {
        api = new MasterDataClient(mvc, json);
        fixtures = new ProductFixtures(api, units);
        csv = new ProductImportClient(mvc, api);
    }

    private byte[] export(String search, String language) throws Exception {
        return mvc.perform(get(EXPORT).param("q", search).header(HttpHeaders.ACCEPT_LANGUAGE, language).with(READER))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
    }

    private String exportText(String search, String language) throws Exception {
        return new String(export(search, language), StandardCharsets.UTF_8);
    }

    private JsonNode read(JsonNode product) throws Exception {
        return api.getJson(PRODUCTS + "/" + id(product));
    }

    private List<JsonNode> search(String text) throws Exception {
        List<JsonNode> found = new ArrayList<>();
        api.expect(mvc.perform(get(PRODUCTS).param("q", text).with(READER)), 200).get("content").forEach(found::add);
        return found;
    }

    private JsonNode named(String name) throws Exception {
        List<JsonNode> found = search(name);
        assertThat(found).hasSize(1);
        return read(found.getFirst());
    }

    /** A product with a value in every field. */
    private JsonNode fullProduct(String name) throws Exception {
        long diet = fixtures.keyType("PRODUCT");
        long label = fixtures.keyType("PRODUCT");
        String shared = unique("Bio");
        return api.create(PRODUCTS, ProductFixtures.with(fixtures.product(name), "description",
                "=SUM(1;2)\nsecond \"line\", end", "labelText", "-short", "productGroupId", id(fixtures.group()),
                "parentProductId", id(fixtures.createProduct()), "purchaseUnitId", fixtures.unit(ShippedUnit.KILOGRAM),
                "consumeUnitId", fixtures.unit(ShippedUnit.GRAM), "defaultContainerTypeId",
                id(fixtures.containerType()), "defaultLocationId", id(fixtures.location()), "consumeLocationId",
                id(fixtures.location()), "defaultStoreId", id(fixtures.store()), "moveOnOpen", true,
                "quickConsumeAmount", 0.25, "minStockAmount", 1234.5, "tareWeight", 12, "dueType", "USE_BY",
                "defaultDueDays", 10, "dueDaysAfterOpen", 3, "dueDaysAfterFreezing", 90, "dueDaysAfterThawing", 1,
                "chillMode", "DAYS_BEFORE_DUE", "chillDays", 2, "keyIds",
                List.of(id(fixtures.key(diet, shared)), id(fixtures.key(label, shared)),
                        id(fixtures.key(diet, unique("a|b\\c")))),
                "nutrition", body("refAmount", 100, "refUnitId", fixtures.unit(ShippedUnit.GRAM), "energyKcal", 250.5,
                        "fat", 10, "saturatedFat", 4, "carbohydrates", 30, "sugar", 20, "fibre", 2.25, "protein", 8,
                        "salt", 0.01)));
    }

    @ParameterizedTest // W06.5: what was exported is read back without any change, in both languages
    @ValueSource(strings = {"de", ENGLISH})
    void roundTrip_changesNothing(String language) throws Exception {
        String name = unique("=Round");
        JsonNode product = fullProduct(name);
        fixtures.createProduct("name", name + " plain", "neverExpires", true, "active", false);
        byte[] file = export(name, language);

        JsonNode result = api.expect(csv.importFile(file, false, WRITER), 200);

        assertThat(changes(result)).isEmpty();
        assertThat(errors(result)).isEmpty();
        assertCounts(result, 0, 0, 2, 0);
        assertThat(result.get("dryRun").asBoolean()).isFalse();
        assertThat(read(product)).isEqualTo(product);
    }

    @Test // W06.5, FM-P-7: into an installation without them the products come back with every field
    void roundTrip_restoresEveryField() throws Exception {
        String name = unique("Restored");
        JsonNode product = fullProduct(name);
        String file = exportText(name, "de");
        api.expect(api.deleteAs(PRODUCTS + "/" + id(product), 0, WRITER), 204);

        JsonNode result = csv.imported(file.replaceFirst("\r\n" + id(product) + ";", "\r\n;"));

        assertCounts(result, 1, 0, 0, 0);
        JsonNode restored = named(name);
        assertThat(result.get("rows").get(0).get("productId").asLong()).isEqualTo(id(restored));
        assertThat(exportText(name, "de")).isEqualTo(file.replace("\r\n" + id(product) + ";",
                "\r\n" + id(restored) + ";"));
    }

    @Test // W06.5: byte-order mark, CRLF, columns in English in every language, separator and decimal mark by language
    void export_hasTheFormatOfTheLanguage() throws Exception {
        String name = unique("Format");
        JsonNode product = fixtures.createProduct("name", name, "minStockAmount", 1.5, "description", "+a");
        String gram = product.get("stockUnit").get("name").asString();

        mvc.perform(get(EXPORT).param("q", name).header(HttpHeaders.ACCEPT_LANGUAGE, "de").with(READER))
                .andExpect(status().isOk())
                .andExpect(content().contentType("text/csv;charset=UTF-8"))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"products.csv\""));
        assertThat(exportText(name, "de")).startsWith("\uFEFF" + HEADER.replace(',', ';') + "\r\n" + id(product) + ";"
                + name + ";'+a;FOOD;;true;;;" + gram + ";").contains(";1,5;").endsWith("\r\n");
        assertThat(exportText(name, ENGLISH)).startsWith("\uFEFF" + HEADER + "\r\n" + id(product) + "," + name
                + ",'+a,FOOD,,true,,," + gram + ",").contains(",1.5,");
    }

    @Test // W06.5: the filters and the sort order of the list; paging has no effect
    void export_isFilteredAndSorted() throws Exception {
        String prefix = unique("Sorted");
        JsonNode first = fixtures.createProduct("name", prefix + " a");
        JsonNode second = fixtures.createProduct("name", prefix + " b");
        fixtures.createProduct("name", prefix + " c", "kind", "DISH");

        String file = mvc.perform(get(EXPORT + "?sort=name,desc&page=3&size=1&kind=FOOD").param("q", prefix)
                        .header(HttpHeaders.ACCEPT_LANGUAGE, ENGLISH).with(READER))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);

        assertThat(file.lines().skip(1).map(line -> line.substring(0, line.indexOf(','))))
                .containsExactly(Long.toString(id(second)), Long.toString(id(first)));
        mvc.perform(get(EXPORT).param("sort", "description").with(READER)).andExpect(status().isBadRequest());
    }

    @Test // W06.5: the preview shows old and new, saves nothing, and the import then does just that
    void dryRun_showsChangesAndSavesNothing() throws Exception {
        JsonNode product = fixtures.createProduct("minStockAmount", 2, "description", "old");
        JsonNode same = fixtures.createProduct("minStockAmount", 2.5);
        JsonNode location = fixtures.location();
        String created = unique("Created");
        String[] file = {"name;minStockAmount;defaultLocation;stockUnit;description",
            product.get("name").asString().toUpperCase(Locale.ROOT) + ";2,50;"
                    + location.get("name").asString() + ";g;",
            same.get("name").asString() + ";2,5;;g;", created + ";;;g;new"};
        List<String> expected = List.of("2: name " + product.get("name").asString() + " -> "
                        + product.get("name").asString().toUpperCase(Locale.ROOT), "2: description old -> none",
                "2: defaultLocation none -> " + location.get("name").asString(), "2: minStockAmount 2 -> 2.5");

        JsonNode preview = csv.preview(file);

        assertThat(preview.get("dryRun").asBoolean()).isTrue();
        assertCounts(preview, 1, 1, 1, 0);
        assertThat(changes(preview)).containsAll(expected).contains("4: name none -> " + created,
                "4: description none -> new", "4: kind none -> FOOD").noneMatch(change -> change.startsWith("3:"));
        assertThat(preview.get("rows").get(0).get("productId").asLong()).isEqualTo(id(product));
        assertThat(preview.get("rows").get(2).has("productId")).isFalse();
        assertThat(read(product)).isEqualTo(product);
        assertThat(search(created)).isEmpty();

        JsonNode result = csv.imported(file);

        assertThat(changes(result)).isEqualTo(changes(preview));
        assertThat(read(product).get("minStockAmount").asDouble()).isEqualTo(2.5);
        assertThat(read(product).has("description")).isFalse();
        assertThat(read(same).get("version").asLong()).isZero();
        assertThat(named(created).get("description").asString()).isEqualTo("new");
    }

    @Test // W06.5: a missing column leaves the field alone, the id allows another name
    void missingColumns_areUnchanged() throws Exception {
        JsonNode product = fixtures.createProduct("description", "stays", "minStockAmount", 3);
        String name = unique("Renamed");

        csv.imported("ID,Name", id(product) + "," + name);

        assertThat(read(product).get("name").asString()).isEqualTo(name);
        assertThat(read(product).get("description").asString()).isEqualTo("stays");
        assertThat(changes(csv.preview("id,tareWeight", id(product) + ",5")))
                .containsExactly("2: tareWeight none -> 5");
    }

    @Test // W06.5: what spreadsheets make of truth values and enum values
    void truthValues_areReadAsSpreadsheetsWriteThem() throws Exception {
        JsonNode product = fixtures.createProduct();

        csv.imported("id;freezable;moveOnOpen;stockTracked;kind", id(product) + ";FALSCH;WAHR;1;dish");

        JsonNode read = read(product);
        assertThat(read.get("freezable").asBoolean()).isFalse();
        assertThat(read.get("moveOnOpen").asBoolean()).isTrue();
        assertThat(read.get("stockTracked").asBoolean()).isTrue();
        assertThat(read.get("kind").asString()).isEqualTo("DISH");
    }

    @Test // W06.5, FM-NU-2, FM-NU-3: any nutrition cell makes a table with the default reference; none removes it
    void nutrition_comesAndGoesWithItsCells() throws Exception {
        JsonNode product = fixtures.createProduct();

        List<String> preview = changes(csv.preview("id,fat", id(product) + ",1.5"));
        csv.imported("id,fat", id(product) + ",1.5");

        assertThat(preview).contains("2: fat none -> 1.5", "2: nutritionRefAmount none -> 100");
        JsonNode nutrition = read(product).get("nutrition");
        assertThat(nutrition.get("refAmount").asDouble()).isEqualTo(100);
        assertThat(preview).contains("2: nutritionRefUnit none -> " + nutrition.get("refUnit").get("name").asString());
        csv.imported("id,fat,nutritionRefAmount,nutritionRefUnit", id(product) + ",,,");
        assertThat(read(product).has("nutrition")).isFalse();
    }

    @Test // W06.5, FM-P-2: a parent may be another row of the file, wherever it stands
    void parents_mayBeCreatedByTheSameFile() throws Exception {
        String parent = unique("Parent");
        String child = unique("Child");
        JsonNode renamed = fixtures.createProduct();
        String newName = unique("Renamed parent");
        String other = unique("Other");
        String[] file = {"id,name,parentProduct,stockUnit", "," + child + "," + parent + ",g", "," + parent + ",,g",
            "," + other + "," + newName + ",g", id(renamed) + "," + newName + ",,g"};

        assertThat(changes(csv.preview(file))).contains("2: parentProduct none -> " + parent);
        JsonNode result = csv.imported(file);

        assertThat(named(child).get("parentProduct").get("id").asLong())
                .isEqualTo(result.get("rows").get(1).get("productId").asLong());
        assertThat(named(other).get("parentProduct").get("id").asLong()).isEqualTo(id(renamed));
        assertThat(errors(csv.preview("name,parentProduct,stockUnit", child + "1," + child + "1,g",
                child + "2," + child + ",g"))).containsExactly("2: parentProduct PARENT_IS_SELF",
                "3: parentProduct PARENT_IS_CHILD");
    }

    @Test // W06.5: every error with row and column, those of the cells and those of the rules of a single save
    void errors_nameRowAndColumn() throws Exception {
        JsonNode product = fixtures.createProduct();
        JsonNode taken = fixtures.createProduct();
        JsonNode retired = fixtures.location();
        fixtures.deactivate(MasterDataClient.LOCATIONS + "/" + id(retired));
        String twice = unique("Twice");
        String[] file = {"id;name;stockUnit;minStockAmount;active;kind;defaultDueDays;neverExpires;defaultLocation;fat",
            id(product) + ";" + taken.get("name").asString() + ";nothing;1.234;maybe;TOY;1,5;;;-1",
            "999999999999;x;g", "abc;x;g", ";;g", ";" + twice + ";;1,12345;;;1;true;"
                    + retired.get("name").asString(), ";" + twice.toUpperCase(Locale.ROOT) + ";g",
            id(product) + ";x;g"};

        JsonNode preview = csv.preview(file);

        assertThat(errors(preview)).contains("2: name NAME_NOT_UNIQUE", "2: stockUnit NAME_UNKNOWN",
                "2: minStockAmount CSV_NUMBER_FORMAT", "2: active VALUE_NOT_ALLOWED", "2: kind VALUE_NOT_ALLOWED",
                "2: defaultDueDays INVALID", "2: neverExpires NOT_NULL", "2: fat POSITIVE_OR_ZERO", "3: id UNKNOWN_ID",
                "4: id INVALID", "5: name REQUIRED", "6: minStockAmount AMOUNT", "6: defaultDueDays NEVER_EXPIRES",
                "6: defaultLocation REFERENCE_INACTIVE", "6: name NAME_NOT_UNIQUE", "7: name NAME_NOT_UNIQUE",
                "8: id DUPLICATE");
        assertCounts(preview, 0, 0, 0, 7);
        assertThat(preview.get("rows").get(1).has("action")).isFalse();
        JsonNode problem = api.expect(csv.importLines(false, file), 400);
        assertThat(problem.get("errors").size()).isEqualTo(errors(preview).size());
        assertThat(problem.get("errors").get(0).get("field").asString()).startsWith("rows[0].");
        assertThat(read(product)).isEqualTo(product);
    }

    @Test // W06.5, FM-P-7: all or nothing; only conflicts are a 409
    void import_isAllOrNothing() throws Exception {
        String created = unique("Never");
        JsonNode product = fixtures.createProduct();
        JsonNode taken = fixtures.createProduct();

        fixtures.assertConflict(csv.importLines(false, "id,name,stockUnit", "," + created + ",g",
                id(product) + "," + taken.get("name").asString() + ",g"), ErrorCodes.NAME_NOT_UNIQUE,
                "rows[1].name:NAME_NOT_UNIQUE");

        assertThat(search(created)).isEmpty();
    }

    @Test // W06.5, FM-K-4: tags by name, by key type and name, or by id
    void tags_areNamed() throws Exception {
        long type = fixtures.keyType("PRODUCT");
        String typeName = api.expect(api.getAs(ProductFixtures.KEY_TYPES + "/" + type, ProductFixtures.KEY_WRITER), 200)
                .get("name").asString();
        JsonNode first = fixtures.key(type, unique("First"));
        JsonNode second = fixtures.key(type, "Same name");
        JsonNode third = fixtures.key(fixtures.keyType("PRODUCT"), "Same name");
        JsonNode product = fixtures.createProduct();

        assertThat(errors(csv.preview("id,keys", id(product) + ",same name")))
                .containsExactly("2: keys NAME_AMBIGUOUS");
        csv.imported("id,keys", id(product) + "," + first.get("name").asString() + " | " + typeName + ": same name|#"
                + id(third));

        List<Long> tags = new ArrayList<>();
        read(product).get("keys").forEach(key -> tags.add(id(key)));
        assertThat(tags).containsExactlyInAnyOrder(id(first), id(second), id(third));
        assertThat(errors(csv.preview("id,keys", id(product) + ",#" + id(first) + "|#" + id(first))))
                .containsExactly("2: keys DUPLICATE");
        csv.imported("id,keys", id(product) + ",");
        assertThat(read(product).get("keys").size()).isZero();
    }

    @ParameterizedTest // W06.5: a file that cannot be read as a whole is refused, the preview included
    @CsvSource(quoteCharacter = '`', delimiter = '#', value = {"`` # FILE_EMPTY", "`name,\"x` # CSV_UNREADABLE",
        "`name,price` # CSV_COLUMN_UNKNOWN", "`name,NAME` # CSV_COLUMN_TWICE", "`fat,salt` # CSV_COLUMN_MISSING",
        "`name\nx,y` # CSV_SURPLUS_CELL"})
    void unreadableFiles_areRefused(String content, String code) throws Exception {
        String file = content.replace("\\n", "\n");
        fixtures.assertViolations(csv.importLines(true, file), "file:" + code);
        fixtures.assertViolations(csv.importLines(false, file), "file:" + code);
    }

    @Test // W06.5: the limit of the rows, in both directions of the message
    void tooManyRows_areRefused() throws Exception {
        String rows = IntStream.rangeClosed(0, 2000).mapToObj(row -> "x" + row).collect(Collectors.joining("\n"));

        fixtures.assertViolations(csv.importLines(true, "name\n" + rows), "file:CSV_TOO_MANY_ROWS");
    }

    @Test // Q-SEC-5: exporting needs MASTERDATA_READ, importing MASTERDATA_WRITE
    void permissions() throws Exception {
        csv.importFile("name".getBytes(StandardCharsets.UTF_8), true, READER).andExpect(status().isForbidden());
        mvc.perform(get(EXPORT).with(ProductFixtures.KEY_WRITER)).andExpect(status().isForbidden());
        csv.importFile("name".getBytes(StandardCharsets.UTF_8), false, WRITER).andExpect(status().isOk())
                .andExpect(jsonPath("$.rows.length()").value(0));
    }

    @Test // W06.5: names that look like a formula or an id stay what they are
    void strangeNames_areKept() throws Exception {
        String name = "#" + UUID.randomUUID().toString().replaceAll("\\D", "").substring(0, 8);
        csv.imported("name,stockUnit", name + ",g", "'=" + name + ",g");

        assertThat(search(name).stream()
                .map(product -> product.get("name").asString())).containsExactlyInAnyOrder(name, "=" + name);
        assertThat(errors(csv.preview("name,stockUnit", name + ",g"))).isEmpty();
    }

    /** {@code row: field CODE} for every nutrition warning. */
    private static List<String> warnings(JsonNode result) {
        List<String> warnings = new ArrayList<>();
        result.get("rows").forEach(row -> row.get("warnings").forEach(warning -> warnings.add(row.get("row").asInt()
                + ": " + warning.get("field").asString() + " " + warning.get("code").asString())));
        return warnings;
    }

    @Test // W06.5, FM-NU-4: preview and import name implausible nutrition values as the product does; both go through
    void implausibleNutrition_isReportedAndSaved() throws Exception {
        JsonNode changed = fixtures.createProduct();
        JsonNode unchanged = fixtures.createProduct("nutrition", body("sugar", 2, "carbohydrates", 1));
        String created = unique("Created");
        long jar = id(api.create("/api/v1/units", UnitApi.unit(unique("Jar"), UnitApi.unique("j"))));
        JsonNode parent = fixtures.createProduct();
        api.create("/api/v1/unit-conversions", body("productId", id(parent), "fromUnitId", jar,
                "toUnitId", fixtures.unit(ShippedUnit.GRAM), "factor", 10));
        String[] file = {"id,name,stockUnit,fat,saturatedFat,sugar,carbohydrates,nutritionRefAmount,nutritionRefUnit,"
                + "parentProduct",
            id(changed) + "," + changed.get("name").asString() + ",g,5,50,,,,,",
            id(unchanged) + "," + unchanged.get("name").asString() + ",g,,,2,1,100,g,",
            "," + created + ",g,11,,,,1,#" + jar + ",#" + id(parent),
            "," + created + " plausible,g,1,,,,,,"};
        List<String> expected = List.of("2: nutrition.saturatedFat SATURATED_FAT_EXCEEDS_FAT",
                "3: nutrition.sugar SUGAR_EXCEEDS_CARBOHYDRATES", "4: nutrition.refAmount SUM_EXCEEDS_REFERENCE");

        JsonNode preview = csv.preview(file);
        assertThat(errors(preview)).isEmpty();
        assertThat(warnings(preview)).isEqualTo(expected);
        assertCounts(preview, 2, 1, 1, 0);
        JsonNode result = csv.imported(file);
        assertThat(warnings(result)).isEqualTo(expected);
        assertThat(read(changed).get("nutrition").get("warnings").get(0).get("field").asString())
                .isEqualTo("nutrition.saturatedFat");
        assertThat(api.getJson(PRODUCTS + "/" + result.get("rows").get(2).get("productId").asLong()).get("nutrition")
                .get("warnings").get(0).get("code").asString()).isEqualTo("SUM_EXCEEDS_REFERENCE");
    }
}
