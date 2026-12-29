package de.tiktak.grocman.stock.api;

import static de.tiktak.grocman.stock.api.StockClient.decimal;
import static de.tiktak.grocman.stock.api.StockClient.id;
import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.masterdata.domain.ShippedUnit;
import de.tiktak.grocman.masterdata.domain.UnitService;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.TestUsers;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** How much of the product is there, in the answer to a scanned code (FM-QR-2, API-MD, A01.4). */
@IntegrationTest
class ScannedStockIT {

    @Autowired
    private MockMvc mvc;
    @Autowired
    private JsonMapper json;
    @Autowired
    private UnitService units;
    @Autowired
    private TestUsers users;

    private StockClient stock;
    private JsonNode product;
    private String code;

    @BeforeEach
    void setUp() throws Exception {
        stock = new StockClient(mvc, json, units, users);
        product = stock.product("consumeUnitId", stock.unit(ShippedUnit.KILOGRAM));
        code = stock.barcode(product, 100).get("barcode").asString();
    }

    private List<String> paths() {
        return List.of("/api/v1/barcodes/" + code, "/api/v1/scan?code=" + code,
                "/api/v1/scan?code=grocman:p:" + id(product));
    }

    @Test // FM-QR-2, API-MD, FM-ST-5: the stock in all states as in the overview; what is used up does not count
    void scannedCode_saysWhatIsInStock() throws Exception {
        stock.entryOf(product, 1200, 1);
        stock.entryOf(product, 300, 1);
        JsonNode row = stock.expect(stock.getAs("/api/v1/stock?productId=" + id(product), stock.user()), 200)
                .at("/content/0");

        for (String path : paths()) {
            JsonNode found = stock.expect(stock.getAs(path, stock.userWith(Permission.STOCK_READ)), 200)
                    .at("/product/stock");
            assertThat(decimal(found.at("/stockAmount/amount"))).as(path).isEqualByComparingTo("1500");
            assertThat(decimal(found.at("/stockAmount/second/amount"))).isEqualByComparingTo("1.5");
            assertThat(found.get("stockAmount")).isEqualTo(row.get("totalAmount"));
            assertThat(found.get("amountsByState")).hasSize(1).isEqualTo(row.get("amountsByState"));
        }
    }

    @Test // FM-QR-2: nothing in stock is an answer of its own: 0
    void productWithoutStock_hasTheAmountZero() throws Exception {
        for (String path : paths()) {
            JsonNode found = stock.expect(stock.getAs(path, stock.user()), 200).at("/product/stock");
            assertThat(decimal(found.at("/stockAmount/amount"))).as(path).isZero();
            assertThat(found.get("amountsByState")).isEmpty();
        }
    }

    @Test // FM-QR-2, Q-SEC-5: without STOCK_READ the same answer without the stock, no refusal
    void withoutStockRead_theStockIsLeftOut() throws Exception {
        stock.entryOf(product, 1200, 1);

        for (String path : paths()) {
            JsonNode found = stock.expect(stock.getAs(path, stock.userWith(Permission.MASTERDATA_READ)), 200);
            assertThat(id(found.get("product"))).as(path).isEqualTo(id(product));
            assertThat(found.get("product").has("stock")).isFalse();
        }
    }
}
