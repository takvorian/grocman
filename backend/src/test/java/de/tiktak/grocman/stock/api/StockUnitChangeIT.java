package de.tiktak.grocman.stock.api;

import static de.tiktak.grocman.stock.api.StockClient.MASTER;
import static de.tiktak.grocman.stock.api.StockClient.PRODUCTS;
import static de.tiktak.grocman.stock.api.StockClient.body;
import static de.tiktak.grocman.stock.api.StockClient.id;
import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.masterdata.domain.ShippedUnit;
import de.tiktak.grocman.masterdata.domain.UnitService;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.TestUsers;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** FM-U-6: the amounts of stock and bookings are in the stock unit, so a product that has any keeps it. */
@IntegrationTest
class StockUnitChangeIT {

    private static final String CODE = "STOCK_UNIT_IN_USE";

    @Autowired
    private MockMvc mvc;
    @Autowired
    private JsonMapper json;
    @Autowired
    private UnitService units;
    @Autowired
    private TestUsers users;

    private StockClient stock;
    private JsonNode stocked;
    private JsonNode unused;
    private long kilogram;

    @BeforeEach
    void setUp() throws Exception {
        stock = new StockClient(mvc, json, units, users);
        stocked = stock.product();
        unused = stock.product();
        kilogram = stock.unit(ShippedUnit.KILOGRAM);
        stock.entryOf(stocked, 500, 2);
    }

    private ResultActions put(JsonNode product, long unitId) throws Exception {
        Map<String, Object> request = body("name", product.get("name"), "stockUnitId", unitId, "kind", "FOOD",
                "active", true, "stockTracked", true, "checkStockInRecipes", true, "freezable", true,
                "openedCountsAsMissing", false, "moveOnOpen", false, "dueType", "BEST_BEFORE", "neverExpires", false,
                "chillMode", "NONE", "keyIds", List.of(), "version", product.get("version"));
        return mvc.perform(MockMvcRequestBuilders.put(PRODUCTS + "/" + id(product)).with(MASTER)
                .contentType("application/json").content(json.writeValueAsString(request)));
    }

    private void assertRefused(ResultActions result, String field) throws Exception {
        JsonNode problem = stock.assertProblem(result, 422, CODE);
        assertThat(problem.get("errors")).hasSize(1);
        assertThat(problem.at("/errors/0/field").asString()).isEqualTo(field);
        assertThat(problem.at("/errors/0/code").asString()).isEqualTo(CODE);
        assertThat(problem.at("/errors/0/message").asString()).contains("stock unit");
    }

    private void assertUnit(JsonNode product, long unitId) throws Exception {
        assertThat(stock.master(PRODUCTS + "/" + id(product)).at("/stockUnit/id").asLong()).isEqualTo(unitId);
    }

    @Test // FM-U-6
    void singleSave_keepsTheUnitOfAProductWithStock() throws Exception {
        long gram = stock.unit(ShippedUnit.GRAM);

        assertRefused(put(stocked, kilogram), "stockUnitId");
        assertUnit(stocked, gram);
        stock.expect(put(stocked, gram), 200);
        stock.expect(put(unused, kilogram), 200);
        assertUnit(unused, kilogram);
    }

    @Test // FM-U-6: a closed entry and its bookings are in the unit as well, and can be reversed
    void usedUpStock_keepsTheUnitToo() throws Exception {
        long purchase = id(stock.purchase("productId", id(unused), "amount", 1, "unit", "g").get("transaction"));
        stock.expect(stock.reverse(purchase), 200);

        assertRefused(put(unused, kilogram), "stockUnitId");
    }

    @Test // FM-U-6, FM-P-7: all or nothing, naming the product; 400 as soon as anything else is wrong
    void bulkChange_namesTheProduct() throws Exception {
        Map<String, Object> free = body("id", id(unused), "version", unused.get("version"), "stockUnitId", kilogram);
        Map<String, Object> bound = body("id", id(stocked), "version", stocked.get("version"), "stockUnitId",
                kilogram);

        assertRefused(stock.patchJson(PRODUCTS, body("products", List.of(free, bound)), MASTER),
                "products[1].stockUnitId");
        assertUnit(unused, stock.unit(ShippedUnit.GRAM));
        free.put("name", " ");
        stock.assertViolations(stock.patchJson(PRODUCTS, body("products", List.of(free, bound)), MASTER),
                "products[0].name:REQUIRED", "products[1].stockUnitId:" + CODE);
    }

    @Test // FM-U-6, W06.5: the preview names the row, the import refuses the file
    void csvImport_namesTheRow() throws Exception {
        String[] file = {"id,stockUnit", id(unused) + ",kg", id(stocked) + ",kg"};

        JsonNode rows = stock.expect(stock.importProducts(true, file), 200).get("rows");
        assertThat(rows.get(0).get("errors")).isEmpty();
        assertThat(rows.at("/1/errors/0/code").asString()).isEqualTo(CODE);
        assertRefused(stock.importProducts(false, file), "rows[1].stockUnit");
        assertUnit(unused, stock.unit(ShippedUnit.GRAM));
    }
}
