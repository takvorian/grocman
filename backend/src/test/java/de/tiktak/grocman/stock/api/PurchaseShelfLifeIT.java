package de.tiktak.grocman.stock.api;

import static de.tiktak.grocman.stock.api.DivisionClient.DAY;
import static de.tiktak.grocman.stock.api.DivisionClient.at;
import static de.tiktak.grocman.stock.api.StockClient.PURCHASES;
import static de.tiktak.grocman.stock.api.StockClient.body;
import static de.tiktak.grocman.stock.api.StockClient.id;
import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.masterdata.domain.UnitService;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.TestUsers;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Purchases into a freezer and of opened packages (FM-BK-7, FM-BK-10, FM-BK-12). */
@IntegrationTest
class PurchaseShelfLifeIT {

    private static final String PURCHASED_ON = "2026-03-01";

    @Autowired
    private MockMvc mvc;
    @Autowired
    private JsonMapper json;
    @Autowired
    private UnitService units;
    @Autowired
    private TestUsers users;

    private DivisionClient client;
    private StockClient stock;

    @BeforeEach
    void setUp() {
        client = new DivisionClient(mvc, json, units, users);
        stock = client.stock();
    }

    /** The entry bought on 1 March and booked on {@link DivisionClient#DAY}; the preview promises the same. */
    private JsonNode bought(JsonNode product, Object... more) throws Exception {
        Map<String, Object> line = body("productId", id(product), "amount", 1, "unit", "g", "purchasedOn",
                PURCHASED_ON);
        line.putAll(body(more));
        Map<String, Object> request = at("lines", List.of(line));
        JsonNode shown = stock.preview(request).at("/preview/lines/0");
        JsonNode entry = client.book(PURCHASES, request).at("/entries/0");
        for (String property : List.of("dueDate", "chillFrom", "opened", "openedOn", "frozenOn")) {
            assertThat(shown.get(property)).as(property).isEqualTo(entry.get(property));
        }
        return entry;
    }

    @Test // FM-BK-7, FM-BK-12: frozen on the day of the booking, its due date counts from then
    void intoAFreezer_theFreezerRulesPropose() throws Exception {
        long freezer = id(client.location("FREEZER"));
        JsonNode product = stock.product("defaultDueDays", 4, "dueDaysAfterFreezing", 90, "defaultLocationId",
                freezer, "chillMode", "DAYS_BEFORE_DUE", "chillDays", 2);

        JsonNode entry = bought(product);
        assertThat(entry.get("dueDate").asString()).isEqualTo(DAY.plusDays(90).toString());
        assertThat(entry.get("chillFrom").asString()).isEqualTo(DAY.plusDays(88).toString());
        assertThat(entry.get("frozenOn").asString()).isEqualTo(DAY.toString());
        assertThat(bought(product, "dueDate", "2027-01-01").get("dueDate").asString()).isEqualTo("2027-01-01");
        assertThat(bought(product, "locationId", id(stock.location())).get("dueDate").asString())
                .isEqualTo("2026-03-05");

        assertThat(bought(stock.product("defaultDueDays", 4), "locationId", freezer).get("dueDate").asString())
                .isEqualTo("2026-03-05"); // no rule for freezing
        assertThat(bought(stock.product("defaultDueDays", 4, "dueDaysAfterOpen", 1), "locationId", freezer, "opened",
                true).get("dueDate").asString()).isEqualTo("2026-03-05"); // FM-BK-10: opening does not count there
        JsonNode endless = bought(stock.product("neverExpires", true), "locationId", freezer); // D35
        assertThat(endless.has("dueDate")).isFalse();
        assertThat(endless.get("frozenOn").asString()).isEqualTo(DAY.toString());
    }

    @Test // FM-BK-12
    void notFreezable_needsAConfirmation() throws Exception {
        Map<String, Object> line = body("productId", id(stock.product("freezable", false)), "amount", 1, "unit", "g",
                "locationId", id(client.location("FREEZER")));
        Map<String, Object> request = at("lines", List.of(line));

        assertThat(stock.preview(request).at("/preview/lines/0/notFreezable").asBoolean()).isTrue();
        stock.assertViolations(client.send(PURCHASES, request), "lines[0].confirmNotFreezable:NOT_FREEZABLE");
        line.put("confirmNotFreezable", true);
        client.book(PURCHASES, request);
    }

    @Test // FM-BK-7, FM-BK-10: opened on the purchase date, which shortens only the proposal
    void openedPackage_wasOpenedWhenItWasBought() throws Exception {
        JsonNode product = stock.product("defaultDueDays", 30, "dueDaysAfterOpen", 5);

        JsonNode entry = bought(product, "opened", true);
        assertThat(entry.get("openedOn").asString()).isEqualTo(PURCHASED_ON);
        assertThat(entry.get("dueDate").asString()).isEqualTo("2026-03-06");
        assertThat(bought(product, "opened", true, "dueDate", "2026-05-01").get("dueDate").asString())
                .isEqualTo("2026-05-01");
        assertThat(bought(product).get("dueDate").asString()).isEqualTo("2026-03-31");
        assertThat(bought(stock.product("defaultDueDays", 2, "dueDaysAfterOpen", 5), "opened", true).get("dueDate")
                .asString()).isEqualTo("2026-03-03");

        Map<String, Object> request = at("useDefaults", false, "lines", List.of(body("productId", id(product),
                "amount", 1, "unit", "g", "opened", true, "locationId", id(stock.location()))));
        JsonNode undated = client.book(PURCHASES, request).at("/entries/0");
        assertThat(undated.has("purchasedOn")).isFalse();
        assertThat(undated.get("openedOn").asString()).isEqualTo(DAY.toString());
    }
}
