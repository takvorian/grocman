package de.tiktak.grocman.stock.api;

import static de.tiktak.grocman.stock.api.StockClient.PRODUCTS;
import static de.tiktak.grocman.stock.api.StockClient.id;
import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.masterdata.domain.UnitService;
import de.tiktak.grocman.testsupport.TestDatabaseInitializer;
import de.tiktak.grocman.testsupport.TestUsers;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.Statement;
import javax.sql.DataSource;
import liquibase.integration.spring.SpringLiquibase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * FM-P-4, FM-BK-3: the last price of a barcode typed in with a version that did not record the prices of purchases yet
 * is still there after the upgrade. The database is taken back to the state of that version (the columns of
 * {@code masterdata-007-2} and the records of both changeSets are gone, the row of the barcode is left as that version
 * wrote it), then Liquibase runs as it does at the start of the new version. Runs on a database of its own, because it
 * changes the schema.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@ContextConfiguration(initializers = BarcodePriceUpgradeIT.UpgradeDatabase.class)
@Import(TestUsers.class)
class BarcodePriceUpgradeIT {

    /** The database of this test only. */
    public static class UpgradeDatabase extends TestDatabaseInitializer {

        public UpgradeDatabase() {
            super("grocman_barcode_price_upgrade");
        }
    }

    @Autowired
    private MockMvc mvc;
    @Autowired
    private JsonMapper json;
    @Autowired
    private UnitService units;
    @Autowired
    private TestUsers users;
    @Autowired
    private DataSource dataSource;
    @Autowired
    private SpringLiquibase liquibase;

    private StockClient stock;
    private JsonNode product;

    @BeforeEach
    void setUp() throws Exception {
        stock = new StockClient(mvc, json, units, users);
        product = stock.product("purchaseUnitId", id(stock.packageUnit()));
    }

    @Test
    void priceFromBeforeTheUpgrade_comesBackWhenThePurchaseIsReversed() throws Exception {
        JsonNode priced = barcodeWithLastPrice("1.11");
        JsonNode unpriced = stock.barcode(product, 300);
        backToTheVersionBefore();

        liquibase.afterPropertiesSet();

        assertThat(lastPrice(priced)).isEqualTo("1.11");
        assertThat(lastPrice(unpriced)).isEqualTo("-");

        JsonNode purchase = buy(priced, "2.5", "1900-01-01");
        assertThat(lastPrice(priced)).as("every purchase replaces it, however old").isEqualTo("2.5");
        stock.expect(stock.reverse(id(purchase.get("transaction"))), 200);
        assertThat(lastPrice(priced)).isEqualTo("1.11");

        JsonNode first = buy(unpriced, "3", "2026-03-10");
        assertThat(lastPrice(unpriced)).isEqualTo("3");
        stock.expect(stock.reverse(id(first.get("transaction"))), 200);
        assertThat(lastPrice(unpriced)).as("it never had one").isEqualTo("-");
    }

    private JsonNode barcodeWithLastPrice(String price) throws Exception {
        JsonNode barcode = stock.barcode(product, 400);
        execute("UPDATE product_barcode SET last_price = " + price + " WHERE id = " + id(barcode));
        return barcode;
    }

    private void backToTheVersionBefore() throws Exception {
        for (String column : new String[] {"typed_price", "typed_price_on", "typed_after_price_id"}) {
            execute("ALTER TABLE product_barcode DROP COLUMN " + column);
        }
        assertThat(execute("DELETE FROM DATABASECHANGELOG WHERE ID IN ('masterdata-007-2', 'masterdata-007-3')"))
                .isEqualTo(2);
    }

    private int execute(String sql) throws Exception {
        try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement()) {
            return statement.executeUpdate(sql);
        }
    }

    private JsonNode buy(JsonNode barcode, String price, String day) throws Exception {
        return stock.purchase("productId", id(product), "productBarcodeId", id(barcode), "amount", 1, "price",
                new BigDecimal(price), "purchasedOn", day);
    }

    /** The last price of a barcode, {@code -} without one. */
    private String lastPrice(JsonNode barcode) throws Exception {
        for (JsonNode found : stock.master(PRODUCTS + "/" + id(product) + "/barcodes").get("content")) {
            if (id(found) == id(barcode)) {
                return found.has("lastPrice")
                        ? found.get("lastPrice").decimalValue().stripTrailingZeros().toPlainString() : "-";
            }
        }
        throw new AssertionError("The barcode is gone");
    }
}
