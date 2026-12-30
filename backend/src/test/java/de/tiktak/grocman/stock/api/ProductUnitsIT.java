package de.tiktak.grocman.stock.api;

import static de.tiktak.grocman.stock.api.StockClient.PRODUCTS;
import static de.tiktak.grocman.stock.api.StockClient.PURCHASES;
import static de.tiktak.grocman.stock.api.StockClient.body;
import static de.tiktak.grocman.stock.api.StockClient.id;
import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.masterdata.domain.ShippedUnit;
import de.tiktak.grocman.masterdata.domain.UnitService;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.TestUsers;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** In which units an amount of a product can be entered (FM-U-4, FM-U-5), compared with what the bookings accept. */
@IntegrationTest
class ProductUnitsIT {

    @Autowired
    private MockMvc mvc;
    @Autowired
    private JsonMapper json;
    @Autowired
    private UnitService units;
    @Autowired
    private TestUsers users;

    private StockClient stock;
    private JsonNode pack;

    @BeforeEach
    void setUp() throws Exception {
        stock = new StockClient(mvc, json, units, users);
        pack = stock.packageUnit();
    }

    private static String path(JsonNode product, JsonNode barcode) {
        return PRODUCTS + "/" + id(product) + "/units" + (barcode == null ? "" : "?productBarcodeId=" + id(barcode));
    }

    private JsonNode units(JsonNode product, JsonNode barcode) throws Exception {
        return stock.expect(stock.getAs(path(product, barcode), stock.user()), 200);
    }

    private static List<Long> ids(JsonNode refs) {
        return refs.valueStream().map(StockClient::id).toList();
    }

    /** Whether a purchase accepts the unit; it may only be refused at the unit. */
    private boolean isAccepted(JsonNode product, JsonNode barcode, long unitId) throws Exception {
        Map<String, Object> line = body("productId", id(product), "amount", 1, "unit", Long.toString(unitId));
        if (barcode != null) {
            line.put("productBarcodeId", id(barcode));
        }
        MockHttpServletResponse answer = stock.post(PURCHASES + "?preview=true", body("lines", List.of(line)), null,
                stock.user()).andReturn().getResponse();
        if (answer.getStatus() != 200) {
            assertThat(json.readTree(answer.getContentAsString()).at("/errors/0/field").asString())
                    .isEqualTo("lines[0].unit");
        }
        return answer.getStatus() == 200;
    }

    /** Every shipped unit and {@code more} is offered exactly if a booking takes it. */
    private void assertOfferedAsAccepted(JsonNode product, JsonNode barcode, long... more) throws Exception {
        List<Long> offered = ids(units(product, barcode));
        List<Long> asked = new ArrayList<>(Arrays.stream(ShippedUnit.values()).map(stock::unit).toList());
        Arrays.stream(more).forEach(asked::add);
        for (long unit : asked) {
            assertThat(offered.contains(unit)).as("unit " + unit).isEqualTo(isAccepted(product, barcode, unit));
        }
        assertThat(offered).doesNotHaveDuplicates();
    }

    @Test // FM-U-3, FM-U-4: a purchase unit without conversion is not offered, with the barcode that has one it is
    void units_areThoseTheBookingAccepts() throws Exception {
        long gram = stock.unit(ShippedUnit.GRAM);
        long kilogram = stock.unit(ShippedUnit.KILOGRAM);
        JsonNode product = stock.product("purchaseUnitId", id(pack), "consumeUnitId", kilogram);
        JsonNode barcode = stock.barcode(product, 500);

        assertThat(ids(units(product, null))).startsWith(gram, kilogram).doesNotContain(id(pack),
                stock.unit(ShippedUnit.LITRE));
        assertThat(ids(units(product, barcode))).startsWith(gram, kilogram, id(pack));
        assertOfferedAsAccepted(product, null, id(pack));
        assertOfferedAsAccepted(product, barcode, id(pack));
    }

    @Test // FM-U-3, FM-P-2: conversions of the product and of its parent count, over several steps
    void units_areReachedOverSeveralSteps() throws Exception {
        long piece = stock.unit(ShippedUnit.PIECE);
        JsonNode parent = stock.product("stockUnitId", piece);
        JsonNode product = stock.product("stockUnitId", piece, "parentProductId", id(parent));
        stock.createMaster("/api/v1/unit-conversions", "productId", id(parent), "fromUnitId", piece, "toUnitId",
                stock.unit(ShippedUnit.GRAM), "factor", 60);
        stock.createMaster("/api/v1/unit-conversions", "productId", id(product), "fromUnitId", id(pack), "toUnitId",
                piece, "factor", 10);

        JsonNode offered = units(product, null);

        assertThat(ids(offered)).startsWith(piece).contains(id(pack), stock.unit(ShippedUnit.KILOGRAM));
        assertThat(offered.get(0)).isEqualTo(product.get("stockUnit"));
        assertThat(offered.get(0).get("kind").asString()).isEqualTo("COUNT");
        assertOfferedAsAccepted(product, null, id(pack));
    }

    @Test // FM-U-3: an inactive unit still converts, but only the product's own ones are offered for new input
    void inactiveUnits_areOfferedOnlyWhereTheProductUsesThem() throws Exception {
        JsonNode product = stock.product("purchaseUnitId", id(pack));
        JsonNode other = stock.product();
        for (JsonNode converted : List.of(product, other)) {
            stock.createMaster("/api/v1/unit-conversions", "productId", id(converted), "fromUnitId", id(pack),
                    "toUnitId", stock.unit(ShippedUnit.GRAM), "factor", 100);
        }
        assertThat(ids(units(other, null))).contains(id(pack));

        JsonNode unit = stock.master("/api/v1/units/" + id(pack));
        stock.putMaster("/api/v1/units/" + id(pack), body("name", unit.get("name"), "namePlural",
                unit.get("namePlural"), "abbreviation", unit.get("abbreviation"), "kind", "PACKAGE", "decimals", 2,
                "active", false, "version", unit.get("version")));

        assertThat(ids(units(product, null))).contains(id(pack));
        assertThat(ids(units(other, null))).doesNotContain(id(pack));
        assertOfferedAsAccepted(product, null, id(pack));
        assertOfferedAsAccepted(other, null, id(pack));
    }

    @Test // FM-U-3, API-C-5: a barcode of another product is refused at its parameter
    void barcodeOfAnotherProduct_isRefused() throws Exception {
        JsonNode product = stock.product();
        JsonNode foreign = stock.barcode(stock.product(), 100);

        stock.assertViolations(stock.getAs(path(product, foreign), stock.user()),
                "productBarcodeId:BARCODE_NOT_OF_PRODUCT");
        stock.assertViolations(stock.getAs(path(product, null) + "?productBarcodeId=" + Long.MAX_VALUE, stock.user()),
                "productBarcodeId:UNKNOWN_ID");
        stock.assertProblem(stock.getAs(PRODUCTS + "/" + Long.MAX_VALUE + "/units", stock.user()), 404, "NOT_FOUND");
    }
}
