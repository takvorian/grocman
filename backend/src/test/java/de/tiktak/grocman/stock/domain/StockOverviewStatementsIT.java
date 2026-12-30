package de.tiktak.grocman.stock.domain;

import static de.tiktak.grocman.stock.api.StockClient.id;
import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.masterdata.domain.UnitService;
import de.tiktak.grocman.stock.api.StockClient;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.TestUsers;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Q-NF-1: the overview and its lists load nothing per product, entry, state or tag, whatever the page holds. */
@IntegrationTest
class StockOverviewStatementsIT {

    private static final int FEW = 2;
    private static final int MANY = 12;

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JsonMapper json;

    @Autowired
    private UnitService units;

    @Autowired
    private TestUsers users;

    @Autowired
    private StockLedger ledger;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    /** Products in units of their own under parents of their own, with a barcode, an action, a state, two entries. */
    private OverviewClient household(StockClient stock, int products) throws Exception {
        OverviewClient client = new OverviewClient(stock);
        LedgerActions actions = new LedgerActions(ledger, entityManager, transactionManager);
        for (int index = 0; index < products; index++) {
            long pack = id(stock.packageUnit());
            JsonNode parent = client.product("stockUnitId", pack, "minStockAmount", 1);
            JsonNode product = client.product("purchaseUnitId", pack, "parentProductId", id(parent));
            JsonNode barcode = stock.barcode(product, 100);
            JsonNode fridge = client.location("COOLING");
            stock.createMaster(StockClient.PRODUCTS + "/" + id(product) + "/prices", "date", "2026-01-01",
                    "packPrice", 1, "packAmount", 3, "packUnitId", product.at("/stockUnit/id").asLong());
            JsonNode state = stock.state();
            transition(stock, product, state);
            long entry = id(client.buy(product, 50, "productBarcodeId", id(barcode), "locationId", id(fridge),
                    "dueDate", "2020-01-01"));
            client.buy(product, 50, "storeId", id(stock.store()), "price", 2);
            actions.splitOff(entry, "10", id(state));
        }
        return client;
    }

    private static void transition(StockClient stock, JsonNode product, JsonNode state) throws Exception {
        JsonNode action = stock.createMaster("/api/v1/actions", "name", StockClient.unique("Action"), "icon", "COOK",
                "active", true);
        stock.expect(stock.post("/api/v1/product-transitions", StockClient.body("productId", id(product), "actionId",
                id(action), "toStateId", id(state), "dueMode", "KEEP"), null, StockClient.MASTER), 201);
    }

    private interface Request {

        void send() throws Exception;
    }

    private long statementsOf(Request request) throws Exception {
        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.setStatisticsEnabled(true);
        try {
            statistics.clear();
            request.send();
            return statistics.getPrepareStatementCount();
        } finally {
            statistics.setStatisticsEnabled(false);
        }
    }

    private Map<String, Long> statements(int products) throws Exception {
        StockClient stock = new StockClient(mvc, json, units, users);
        OverviewClient client = household(stock, products);
        Map<String, Long> statements = new TreeMap<>();
        for (String parameters : List.of("grouped=true", "grouped=false", "size=1", "q=product",
                "status=BELOW_MIN&status=EXPIRED")) {
            statements.put(parameters, statementsOf(() -> assertThat(client.overview(parameters).get("content"))
                    .isNotEmpty()));
        }
        assertThat(client.overview("").at("/totals/entries").asInt()).isEqualTo(3 * products);
        for (String list : List.of(OverviewClient.EXPIRING, OverviewClient.LEFTOVERS, OverviewClient.SUMMARY)) {
            statements.put(list, statementsOf(() -> stock.expect(stock.getAs(list, stock.user()), 200)));
        }
        return statements;
    }

    @Test // Q-NF-1, FM-S-5, FM-S-6, W02.1
    void overviewAndLists_loadNothingPerRecord() throws Exception {
        assertThat(statements(MANY)).isEqualTo(statements(FEW));
    }
}
