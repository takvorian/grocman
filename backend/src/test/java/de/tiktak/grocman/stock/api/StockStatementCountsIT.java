package de.tiktak.grocman.stock.api;

import static de.tiktak.grocman.stock.api.StockClient.ENTRIES;
import static de.tiktak.grocman.stock.api.StockClient.PURCHASES;
import static de.tiktak.grocman.stock.api.StockClient.STOCK_USER;
import static de.tiktak.grocman.stock.api.StockClient.body;
import static de.tiktak.grocman.stock.api.StockClient.id;
import static de.tiktak.grocman.stock.api.StockClient.newKey;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import de.tiktak.grocman.masterdata.domain.UnitService;
import de.tiktak.grocman.testsupport.IntegrationTest;
import jakarta.persistence.EntityManagerFactory;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Q-NF-1: stock loads nothing per row, however many different records the rows name. */
@IntegrationTest
class StockStatementCountsIT {

    private static final int FEW = 2;
    private static final int MANY = 12;
    /** A line of a purchase writes its entry and its booking row. */
    private static final int WRITES_PER_LINE = 2;

    @Autowired
    private MockMvc mvc;
    @Autowired
    private JsonMapper json;
    @Autowired
    private UnitService units;
    @Autowired
    private EntityManagerFactory entityManagerFactory;

    private StockClient stock;
    private JsonNode pack;

    @BeforeEach
    void setUp() throws Exception {
        stock = new StockClient(mvc, json, units);
        pack = stock.packageUnit();
    }

    /** Lines whose products, barcodes, locations, stores and container types are all different. */
    private List<Map<String, Object>> lines(int count, long location) throws Exception {
        List<Map<String, Object>> lines = new ArrayList<>();
        for (int index = 0; index < count; index++) {
            JsonNode product = stock.product("purchaseUnitId", id(pack), "parentProductId", id(stock.product()),
                    "defaultContainerTypeId", id(stock.containerType(50)));
            Map<String, Object> line = body("productId", id(product), "productBarcodeId",
                    id(stock.barcode(product, 100)), "amount", 1, "unit", Long.toString(id(pack)), "price", 2,
                    "storeId", id(stock.store()));
            if (location != 0) {
                line.put("locationId", location);
            }
            lines.add(line);
        }
        return lines;
    }

    private long statementsOf(ThrowingCallable request) {
        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.setStatisticsEnabled(true);
        try {
            statistics.clear();
            assertThatCode(request).doesNotThrowAnyException();
            return statistics.getPrepareStatementCount();
        } finally {
            statistics.setStatisticsEnabled(false);
        }
    }

    private long statementsOfPurchase(int count, boolean preview) throws Exception {
        Map<String, Object> request = body("lines", lines(count, 0));
        return statementsOf(() -> stock.expect(stock.post(PURCHASES + "?preview=" + preview, request, newKey(),
                STOCK_USER), 200));
    }

    @Test // Q-NF-1, FM-BK-7
    void purchase_loadsNothingPerLine() throws Exception {
        statementsOfPurchase(1, false); // the sequences are drawn in blocks: start with some left
        long few = statementsOfPurchase(FEW, false);
        long many = statementsOfPurchase(MANY, false);

        // At most one new block for each of the two sequences whose number of ids depends on the lines.
        assertThat(many - few).isBetween((long) (MANY - FEW) * WRITES_PER_LINE - 2,
                (long) (MANY - FEW) * WRITES_PER_LINE + 2);
        assertThat(statementsOfPurchase(MANY, true)).isEqualTo(statementsOfPurchase(FEW, true));
    }

    @Test // Q-NF-1, FM-U-8: products, second units and conversions of a page are read together
    void list_loadsNothingPerEntry() throws Exception {
        JsonNode location = stock.location();
        for (Map<String, Object> line : lines(MANY + 1, id(location))) {
            stock.purchaseLines(List.of(line));
        }
        String list = ENTRIES + "?locationId=" + id(location) + "&size=";

        assertThat(statementsOfList(list, MANY)).isEqualTo(statementsOfList(list, FEW));
    }

    private long statementsOfList(String list, int size) {
        return statementsOf(() -> {
            JsonNode page = stock.expect(stock.getAs(list + size, STOCK_USER), 200).get("content");
            assertThat(page).hasSize(size);
            page.forEach(entry -> assertThat(entry.get("stockAmount").has("second")).isTrue());
        });
    }
}
