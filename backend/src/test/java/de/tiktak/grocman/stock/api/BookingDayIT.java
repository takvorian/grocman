package de.tiktak.grocman.stock.api;

import static de.tiktak.grocman.stock.api.StockClient.body;
import static de.tiktak.grocman.stock.api.StockClient.id;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.tiktak.grocman.masterdata.domain.UnitService;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.setting.domain.SettingsService;
import de.tiktak.grocman.setting.persistence.SettingRepository;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.TestUsers;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The day of a booking is that of the installation (Q-NF-5), here neither that of UTC nor that of the test JVM. */
@IntegrationTest
class BookingDayIT {

    /** 20:00 on 10 March in Los Angeles; in UTC and in Berlin it is 11 March. */
    private static final String EVENING = "2026-03-11T03:00:00Z";
    private static final String DAY = "2026-03-10";
    private static final String IN_FIVE_DAYS = "2026-03-15";

    @Autowired
    private MockMvc mvc;
    @Autowired
    private JsonMapper json;
    @Autowired
    private UnitService units;
    @Autowired
    private TestUsers users;
    @Autowired
    private SettingRepository settingRows;
    @Autowired
    private SettingsService settings;

    private DivisionClient client;
    private StockClient stock;
    private JsonNode product;
    private long freezer;

    @BeforeEach
    void liveInLosAngeles() throws Exception {
        client = new DivisionClient(mvc, json, units, users);
        stock = client.stock();
        product = stock.product("defaultDueDays", 5, "dueDaysAfterOpen", 5, "dueDaysAfterFreezing", 5);
        freezer = id(client.location("FREEZER"));
        mvc.perform(put("/api/v1/settings").with(TestUsers.withPermissions(Permission.SETTINGS_ADMIN))
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body("settings",
                        List.of(body("key", "general.timeZone", "value", "America/Los_Angeles"))))))
                .andExpect(status().isOk());
    }

    @AfterEach
    void resetTheTimeZone() {
        settingRows.deleteAll(settingRows.findAll().stream().filter(row -> row.getOwnerId() == 0L).toList());
        settings.loadAtStart();
    }

    private JsonNode booked(String path, Object... request) throws Exception {
        Map<String, Object> body = body(request);
        body.put("occurredAt", EVENING);
        return client.book(path, body).at("/entries/0");
    }

    @Test // FM-BK-10, FM-BK-12, FM-BK-13, Q-NF-5: opened, frozen and due by the day there
    void openedFrozenAndDue_byTheDayOfTheInstallation() throws Exception {
        JsonNode opened = booked(DivisionClient.OPENINGS, "stockEntryId", id(client.entry(product, "dueDate",
                "2026-06-01")));
        assertThat(opened.get("openedOn").asString()).isEqualTo(DAY);
        assertThat(opened.get("dueDate").asString()).isEqualTo(IN_FIVE_DAYS);

        JsonNode frozen = booked(DivisionClient.TRANSFERS, "lines", List.of(body("stockEntryId",
                id(client.entry(product)), "locationId", freezer)));
        assertThat(frozen.get("frozenOn").asString()).isEqualTo(DAY);
        assertThat(frozen.get("dueDate").asString()).isEqualTo(IN_FIVE_DAYS);

        JsonNode rest = booked(DivisionClient.SPLITS, "stockEntryId", id(client.entry(product)), "rest",
                body("opened", true, "locationId", freezer), "parts", List.of(body("amount", 1, "unit", "g")));
        assertThat(rest.get("openedOn").asString()).isEqualTo(DAY);
        assertThat(rest.get("frozenOn").asString()).isEqualTo(DAY);
    }

    @Test // FM-BK-7, Q-NF-5: a purchase as well
    void purchase_byTheDayOfTheInstallation() throws Exception {
        JsonNode bought = booked(StockClient.PURCHASES, "lines", List.of(body("productId", id(product), "amount", 1,
                "unit", "g", "opened", true)));

        assertThat(bought.get("purchasedOn").asString()).isEqualTo(DAY);
        assertThat(bought.get("openedOn").asString()).isEqualTo(DAY);
        assertThat(bought.get("dueDate").asString()).isEqualTo(IN_FIVE_DAYS);
    }

    @Test // FM-BK-14, FM-BK-15, FM-ST-1, Q-NF-5: neither does another state or a merge into the freezer count otherwise
    void stateChangeAndMerge_byTheDayOfTheInstallation() throws Exception {
        TransitionClient transitions = new TransitionClient(client);
        JsonNode entry = client.entry(product);
        JsonNode cooked = booked(TransitionClient.STATE_CHANGES, "lines", List.of(TransitionClient.line(entry,
                transitions.transition(product, "dueMode", "REPLACE", "dueDays", 5))));
        assertThat(cooked.get("dueDate").asString()).isEqualTo(IN_FIVE_DAYS);

        Map<String, Object> merge = TransitionClient.merge(client.entry(product), client.entry(product));
        JsonNode merged = booked(TransitionClient.MERGES, "entries", merge.get("entries"), "locationId", freezer);
        assertThat(merged.get("frozenOn").asString()).isEqualTo(DAY);
        assertThat(merged.get("dueDate").asString()).isEqualTo(IN_FIVE_DAYS);
    }
}
