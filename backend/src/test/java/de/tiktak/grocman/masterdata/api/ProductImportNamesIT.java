package de.tiktak.grocman.masterdata.api;

import static de.tiktak.grocman.masterdata.api.MasterDataClient.unique;
import static de.tiktak.grocman.masterdata.api.ProductFixtures.PRODUCTS;
import static de.tiktak.grocman.masterdata.api.ProductFixtures.id;
import static de.tiktak.grocman.masterdata.api.ProductImportClient.assertCounts;
import static de.tiktak.grocman.masterdata.api.ProductImportClient.changes;
import static de.tiktak.grocman.masterdata.api.ProductImportClient.errors;
import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.masterdata.domain.UnitService;
import de.tiktak.grocman.testsupport.IntegrationTest;
import java.util.Locale;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Names in an imported CSV file mean the products as they are called after the import (W06.5, FM-P-2). */
@IntegrationTest
class ProductImportNamesIT {

    private static final String HEADER = "id,name,parentProduct";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JsonMapper json;

    @Autowired
    private UnitService units;

    private MasterDataClient api;
    private ProductFixtures fixtures;
    private ProductImportClient csv;
    private String a;
    private String b;
    private String c;

    @BeforeEach
    void setUp() {
        api = new MasterDataClient(mvc, json);
        fixtures = new ProductFixtures(api, units);
        csv = new ProductImportClient(mvc, api);
        a = unique("A");
        b = unique("B");
        c = unique("C");
    }

    private long product(String name) throws Exception {
        return id(fixtures.createProduct("name", name));
    }

    private JsonNode read(long product) throws Exception {
        return api.getJson(PRODUCTS + "/" + product);
    }

    private void assertParent(long product, long parent, String name) throws Exception {
        JsonNode stored = read(product).get("parentProduct");
        assertThat(id(stored)).isEqualTo(parent);
        assertThat(stored.get("name").asString()).isEqualTo(name);
    }

    /** Preview and import say the same. */
    private JsonNode imported(String... lines) throws Exception {
        JsonNode preview = csv.preview(lines);
        JsonNode result = csv.imported(lines);
        assertThat(errors(preview)).isEmpty();
        assertThat(changes(result)).isEqualTo(changes(preview));
        return result;
    }

    @Test // W06.5, FM-P-2: the parent is the product that has the name after the import, not the one that had it
    void parent_isTheProductWithTheNameAfterTheImport() throws Exception {
        long first = product(a);
        long second = product(b);
        long child = product(c);
        String renamed = unique("Fruits");

        JsonNode result = imported(HEADER, first + "," + renamed + ",", second + "," + a + ",",
                child + "," + c + "," + a);

        assertThat(changes(result)).containsExactly("2: name " + a + " -> " + renamed, "3: name " + b + " -> " + a,
                "4: parentProduct none -> " + a);
        assertThat(read(first).get("name").asString()).isEqualTo(renamed);
        assertParent(child, second, a);
    }

    @Test // W06.5, FM-P-2: a chain of renames, the children standing before, between and after their parents
    void chainOfRenames_keepsNamesAndParentsApart() throws Exception {
        long first = product(a);
        long second = product(b);
        long third = product(c);
        String d = unique("D");
        long childOfB = product(unique("child"));
        long childOfC = product(unique("child"));
        long childOfD = product(unique("child"));

        imported(HEADER, childOfD + "," + read(childOfD).get("name").asString() + "," + d, first + "," + b + ",",
                childOfB + "," + read(childOfB).get("name").asString() + "," + b.toUpperCase(Locale.ROOT),
                second + "," + c + ",", third + "," + d + ",",
                childOfC + "," + read(childOfC).get("name").asString() + "," + c);

        assertParent(childOfB, first, b);
        assertParent(childOfC, second, c);
        assertParent(childOfD, third, d);
    }

    @Test // W06.5, FM-P-2: two products swap their names, with a child of each
    void swappedNames_areFollowedByTheirChildren() throws Exception {
        long first = product(a);
        long second = product(b);
        long childOfFirst = id(fixtures.createProduct("name", c, "parentProductId", first));
        String other = unique("child");
        long childOfSecond = id(fixtures.createProduct("name", other, "parentProductId", second));

        JsonNode stays = imported(HEADER, first + "," + b + ",", second + "," + a + ",",
                childOfFirst + "," + c + "," + b, childOfSecond + "," + other + "," + a);

        assertThat(changes(stays)).containsExactly("2: name " + a + " -> " + b, "3: name " + b + " -> " + a);
        assertCounts(stays, 0, 2, 2, 0);
        assertParent(childOfFirst, first, b);
        assertParent(childOfSecond, second, a);

        JsonNode moves = imported(HEADER, first + "," + a + ",", second + "," + b + ",",
                childOfFirst + "," + c + "," + b, childOfSecond + "," + other + "," + a);

        assertThat(changes(moves)).contains("4: parentProduct " + b + " -> " + b, "5: parentProduct " + a + " -> " + a);
        assertParent(childOfFirst, second, b);
        assertParent(childOfSecond, first, a);
    }

    @Test // W06.5, FM-P-2: a parent that the file creates, also under a name that it takes from another product
    void parent_mayBeCreatedByTheFile() throws Exception {
        long first = product(a);
        long child = product(c);

        JsonNode result = imported(HEADER + ",stockUnit", child + "," + c + "," + a + ",g", first + "," + b + ",,g",
                "," + a + ",,g");

        long created = result.get("rows").get(2).get("productId").asLong();
        assertCounts(result, 1, 2, 0, 0);
        assertThat(created).isNotEqualTo(first);
        assertThat(changes(result)).contains("2: parentProduct none -> " + a, "4: name none -> " + a);
        assertParent(child, created, a);
        assertThat(read(first).get("name").asString()).isEqualTo(b);
    }

    @Test // W06.5: a name that no product has after the import is refused on the row, also a former one
    void nameWithoutProductAfterTheImport_isRefused() throws Exception {
        long first = product(a);
        long child = product(c);
        String[] file = {HEADER + ",stockUnit", first + "," + b + ",,g", child + "," + c + "," + a + ",g",
            "," + unique("New") + "," + a + ",g"};

        assertThat(errors(csv.preview(file))).contains("3: parentProduct NAME_UNKNOWN",
                "4: parentProduct NAME_UNKNOWN");
        fixtures.assertViolations(csv.importLines(false, file), "rows[1].parentProduct:NAME_UNKNOWN",
                "rows[2].parentProduct:NAME_UNKNOWN");
        assertThat(read(first).get("name").asString()).isEqualTo(a);
    }

    @Test // W06.5: a name that two products would have refuses both and the child that names it
    void nameOfTwoProductsAfterTheImport_isAmbiguous() throws Exception {
        long first = product(a);
        product(b);
        long child = product(c);

        assertThat(errors(csv.preview(HEADER, first + "," + b + ",", child + "," + c + "," + b)))
                .containsExactly("2: name NAME_NOT_UNIQUE", "3: parentProduct NAME_AMBIGUOUS");
    }

    @Test // W06.5: a name given up by id is free for a new product; one kept but for its case is not
    void formerName_canBeTakenByANewProduct() throws Exception {
        long first = product(a);

        JsonNode result = imported("name,id,stockUnit", a + ",,g", b + "," + first + ",g");

        assertCounts(result, 1, 1, 0, 0);
        assertThat(read(first).get("name").asString()).isEqualTo(b);
        assertThat(read(result.get("rows").get(0).get("productId").asLong()).get("name").asString()).isEqualTo(a);
        assertThat(errors(csv.preview("name,id", b + ",", b.toUpperCase(Locale.ROOT) + "," + first)))
                .containsExactly("2: name DUPLICATE");
    }

    @Test // W06.5, FM-P-2: a parent that the same file creates must be active like any other
    void inactiveParentCreatedByTheFile_isRefused() throws Exception {
        assertThat(errors(csv.preview("name,parentProduct,stockUnit,active", a + "," + b + ",g,true",
                b + ",,g,false"))).containsExactly("2: parentProduct REFERENCE_INACTIVE");
        assertThat(errors(csv.preview("name,parentProduct,stockUnit,active", a + "," + b + ",g,true",
                b + ",,g,true"))).isEmpty();
    }

    @Test // W06.5: white space is what names trim: a cell with nothing but a no-break space is empty
    void blankCells_areEmpty() throws Exception {
        long first = product(a);

        assertThat(errors(csv.preview("id,name,description", "\u00A0," + a, "\u3000,\u00A0,\u00A0",
                "\u3000,\u00A0,x"))).containsExactly("4: name REQUIRED");
        assertThat(csv.preview("id,name", "\u00A0," + a).get("rows").get(0).get("productId").asLong())
                .isEqualTo(first);
        assertThat(changes(csv.preview("id,description", first + ",\u00A0"))).isEmpty();
    }
}
