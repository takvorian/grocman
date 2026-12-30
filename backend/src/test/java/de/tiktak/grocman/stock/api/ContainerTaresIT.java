package de.tiktak.grocman.stock.api;

import static de.tiktak.grocman.stock.api.StockClient.ENTRIES;
import static de.tiktak.grocman.stock.api.StockClient.TRANSACTIONS;
import static de.tiktak.grocman.stock.api.StockClient.body;
import static de.tiktak.grocman.stock.api.StockClient.decimal;
import static de.tiktak.grocman.stock.api.StockClient.id;
import static de.tiktak.grocman.stock.api.StockClient.newKey;
import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.masterdata.domain.UnitService;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.TestUsers;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** A changed tare of a container type and the stock entries that have it (W08.4, FM-CT-1, FM-CT-2). */
@IntegrationTest
class ContainerTaresIT {

    private static final String TYPES = "/api/v1/container-types/";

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
    private JsonNode tin;

    @BeforeEach
    void setUp() throws Exception {
        stock = new StockClient(mvc, json, units, users);
        product = stock.product();
        tin = stock.containerType(100);
    }

    /** An entry in the tin; {@code tare}: {@code null}: proposed. */
    private long entry(Object tare) throws Exception {
        Map<String, Object> line = body("productId", id(product), "amount", 500, "unit", "g", "containerTypeId",
                id(tin));
        if (tare != null) {
            line.put("tareWeight", tare);
        }
        return id(stock.purchaseLines(List.of(line)).at("/entries/0"));
    }

    private String tare(long entryId) throws Exception {
        JsonNode entry = stock.entry(entryId);
        return entry.has("tareWeight") ? decimal(entry.get("tareWeight")).stripTrailingZeros().toPlainString()
                : "none";
    }

    private Map<String, Object> withTare(Object tareWeight, Boolean follow) throws Exception {
        Map<String, Object> request = body("name", tin.get("name"), "tareWeight", tareWeight, "active", true,
                "version", stock.master(TYPES + id(tin)).get("version"));
        if (follow != null) {
            request.put("stockEntriesFollow", follow);
        }
        return request;
    }

    private ResultActions change(Map<String, Object> request, Permission... permissions) throws Exception {
        return stock.putAs(TYPES + id(tin), request, stock.userWith(permissions));
    }

    private void change(Object tareWeight, Boolean follow) throws Exception {
        stock.expect(change(withTare(tareWeight, follow), Permission.MASTERDATA_WRITE, Permission.STOCK_BOOK), 200);
    }

    private void assertUse(int following, int ownTare) throws Exception {
        JsonNode use = stock.master(TYPES + id(tin) + "/tare-use");
        assertThat(use.get("following").asInt()).isEqualTo(following);
        assertThat(use.get("ownTare").asInt()).isEqualTo(ownTare);
    }

    @Test // W08.4, FM-CT-1: as long as nobody asks for more, only new assignments get the new tare
    void changedTare_countsForNewAssignments() throws Exception {
        long before = entry(null);

        change(110, null);
        change(120, false);

        assertThat(tare(before)).isEqualTo("100");
        assertThat(tare(entry(null))).isEqualTo("120");
    }

    @Test // W08.4, FM-CT-2: only entries in stock of this type whose tare is that of the type; no booking
    void following_takesOnlyEntriesWithTheTareOfTheType() throws Exception {
        long proposed = entry(null);
        long typedAlike = entry(100);
        long typed = entry(101);
        long cleared = entry(null);
        stock.expect(stock.patchJson(ENTRIES + "/" + cleared, body("version", stock.entry(cleared).get("version"),
                "tareWeight", null), stock.user()), 200);
        JsonNode reversed = stock.purchase("productId", id(product), "amount", 1, "unit", "g", "containerTypeId",
                id(tin));
        long closed = id(reversed.at("/entries/0"));
        stock.expect(stock.reverse(id(reversed.get("transaction"))), 200);
        long ofOtherType = id(stock.purchase("productId", id(product), "amount", 1, "unit", "g", "containerTypeId",
                id(stock.containerType(100))).at("/entries/0"));
        String journal = TRANSACTIONS + "?productId=" + id(product);
        long rows = stock.expect(stock.getAs(journal, stock.user()), 200).get("totalElements").asLong();
        JsonNode before = stock.entry(proposed);
        assertUse(2, 2);

        change(125.5, true);

        assertThat(List.of(tare(proposed), tare(typedAlike), tare(typed), tare(cleared), tare(closed),
                tare(ofOtherType))).containsExactly("125.5", "125.5", "101", "none", "100", "100");
        assertThat(DivisionClient.differences(before, stock.entry(proposed))).containsExactly("tareWeight");
        assertThat(stock.expect(stock.getAs(journal, stock.user()), 200).get("totalElements").asLong())
                .isEqualTo(rows);
        assertUse(2, 2);
    }

    @Test // W08.4: an entry left out of an earlier change has a tare of its own from then on
    void entryLeftOutOnce_keepsItsTare() throws Exception {
        long old = entry(null);
        change(110, false);
        long current = entry(null);
        assertUse(1, 1);

        change(120, true);

        assertThat(tare(old)).isEqualTo("100");
        assertThat(tare(current)).isEqualTo("120");
    }

    @Test // W08.4: another field changes, and nothing follows
    void sameTare_leavesTheStockAlone() throws Exception {
        long entry = entry(null);
        JsonNode before = stock.entry(entry);

        change(100, true);

        assertThat(stock.entry(entry)).isEqualTo(before);
    }

    @Test // W08.4, Q-SEC-5: stock changes only for who may change stock; without following the old permission is enough
    void following_needsThePermissionToBook() throws Exception {
        long entry = entry(null);

        stock.assertProblem(change(withTare(120, true), Permission.MASTERDATA_WRITE), 403, "FORBIDDEN");
        stock.assertProblem(change(withTare(120, true), Permission.STOCK_BOOK), 403, "FORBIDDEN");
        assertThat(decimal(stock.master(TYPES + id(tin)).get("tareWeight"))).isEqualByComparingTo("100");
        stock.expect(change(withTare(120, false), Permission.MASTERDATA_WRITE), 200);
        assertThat(tare(entry)).isEqualTo("100");
    }

    @Test // W08.4, API-C-6: type and entries together or not at all
    void refusedChange_leavesTheEntries() throws Exception {
        long entry = entry(null);
        Map<String, Object> stale = withTare(120, true);
        change(100, false);
        Map<String, Object> renamed = withTare(120, true);
        stale.put("version", Integer.MAX_VALUE);
        renamed.put("name", stock.containerType(1).get("name"));

        stock.assertProblem(change(stale, Permission.MASTERDATA_WRITE, Permission.STOCK_BOOK), 409,
                "CONCURRENT_MODIFICATION");
        stock.assertProblem(change(renamed, Permission.MASTERDATA_WRITE, Permission.STOCK_BOOK), 409,
                "NAME_NOT_UNIQUE");
        assertThat(tare(entry)).isEqualTo("100");
        stock.assertProblem(stock.getAs(TYPES + Long.MAX_VALUE + "/tare-use", StockClient.MASTER), 404, "NOT_FOUND");
    }

    @Test // W08.4, FM-BK-3: a booking that did not touch the container is undone without the old tare coming back
    void reversalOfAnOlderBooking_keepsTheNewTare() throws Exception {
        long entry = entry(null);
        JsonNode moved = stock.expect(stock.post(DivisionClient.TRANSFERS, body("lines", List.of(body("stockEntryId",
                entry, "locationId", id(stock.location())))), newKey(), stock.user()), 200);
        change(120, true);

        stock.expect(stock.reverse(id(moved.get("transaction"))), 200);

        assertThat(tare(entry)).isEqualTo("120");
        assertThat(stock.entry(entry).at("/location/id")).isEqualTo(product.at("/defaultLocation/id"));
    }

    @Test // W08.4, FM-S-2, FM-BK-3: a used-up entry does not follow, so it comes back with the tare it had
    void entryUsedUpMeanwhile_comesBackWithItsTare() throws Exception {
        long entry = entry(null);
        JsonNode consumed = stock.expect(stock.post(WithdrawalClient.CONSUMPTIONS, body("lines", List.of(
                body("stockEntryId", entry))), newKey(), stock.user()), 200);
        change(120, true);

        stock.expect(stock.reverse(id(consumed.get("transaction"))), 200);

        assertThat(tare(entry)).isEqualTo("100");
        assertUse(0, 1);
    }
}
