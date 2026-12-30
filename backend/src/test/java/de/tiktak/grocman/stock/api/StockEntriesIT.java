package de.tiktak.grocman.stock.api;

import static de.tiktak.grocman.stock.api.StockClient.ENTRIES;
import static de.tiktak.grocman.stock.api.StockClient.TRANSACTIONS;
import static de.tiktak.grocman.stock.api.StockClient.body;
import static de.tiktak.grocman.stock.api.StockClient.decimal;
import static de.tiktak.grocman.stock.api.StockClient.id;
import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.masterdata.domain.UnitService;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.TestUsers;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Reading stock entries, and what changes without a booking (FM-S-1, FM-S-2, FM-CT-2). */
@IntegrationTest
class StockEntriesIT {

    @Autowired
    private MockMvc mvc;
    @Autowired
    private JsonMapper json;
    @Autowired
    private UnitService units;
    @Autowired
    private TestUsers users;

    private StockClient stock;

    @BeforeEach
    void setUp() {
        stock = new StockClient(mvc, json, units, users);
    }

    private List<Long> listed(String query) throws Exception {
        List<Long> ids = new ArrayList<>();
        stock.expect(stock.getAs(ENTRIES + "?" + query, stock.user()), 200).get("content")
                .forEach(entry -> ids.add(id(entry)));
        return ids;
    }

    private long bought(JsonNode product, JsonNode location, String dueDate) throws Exception {
        return id(stock.purchase("productId", id(product), "amount", 10, "unit", "g", "locationId", id(location),
                "dueDate", dueDate).get("entries").get(0));
    }

    @Test // API-STOCK, FM-S-2: filters, sort order, closed entries only on request
    void list_filtersAndSorts() throws Exception {
        JsonNode product = stock.product();
        JsonNode cellar = stock.location();
        JsonNode kitchen = stock.location();
        long never = bought(product, cellar, null);
        long late = bought(product, cellar, "2031-01-01");
        long early = bought(product, kitchen, "2030-01-01");
        JsonNode reversed = stock.purchase("productId", id(product), "amount", 1, "unit", "g");
        long closed = id(reversed.get("entries").get(0));
        stock.expect(stock.reverse(id(reversed.get("transaction"))), 200);
        String ofProduct = "productId=" + id(product);

        assertThat(listed(ofProduct)).containsExactly(early, late, never);
        assertThat(listed(ofProduct + "&sort=dueDate,desc")).containsExactly(late, early, never);
        assertThat(listed(ofProduct + "&locationId=" + id(cellar) + "&sort=id")).containsExactly(never, late);
        assertThat(listed(ofProduct + "&open=false")).containsExactly(closed);
        assertThat(listed(ofProduct + "&stateId=" + id(stock.state()))).isEmpty();
        for (String field : List.of("product", "location", "state", "amount", "chillFrom", "purchasedOn",
                "createdAt", "closedAt", "containerType", "tareWeight", "opened")) {
            assertThat(listed(ofProduct + "&sort=" + field)).as(field).hasSize(3);
        }
        stock.expect(stock.getAs(ENTRIES + "?sort=note", stock.user()), 400);
    }

    @Test // W06.6: what the table of entries is filtered by, and the period of due dates with both days
    void list_filtersByContainerOpenedAndDueDate() throws Exception {
        JsonNode product = stock.product();
        JsonNode place = stock.location();
        JsonNode tin = stock.containerType(120);
        long never = bought(product, place, null);
        long first = bought(product, place, "2030-01-01");
        long last = bought(product, place, "2030-01-31");
        long opened = id(stock.purchase("productId", id(product), "amount", 1, "unit", "g", "opened", true,
                "containerTypeId", id(tin)).at("/entries/0"));
        String ofProduct = "sort=id&productId=" + id(product);

        assertThat(listed(ofProduct + "&containerTypeId=" + id(tin))).containsExactly(opened);
        assertThat(listed(ofProduct + "&opened=true")).containsExactly(opened);
        assertThat(listed(ofProduct + "&opened=false")).containsExactly(never, first, last);
        assertThat(listed(ofProduct + "&dueFrom=2030-01-01&dueTo=2030-01-31")).containsExactly(first, last);
        assertThat(listed(ofProduct + "&dueFrom=2030-01-02")).containsExactly(last);
        assertThat(listed(ofProduct + "&dueTo=2030-01-30")).containsExactly(first);
        assertThat(listed("sort=containerType&productId=" + id(product))).startsWith(opened);
        stock.assertViolations(stock.getAs(ENTRIES + "?dueFrom=2030-01-02&dueTo=2030-01-01", stock.user()),
                "dueTo:PERIOD_REVERSED");
        stock.assertViolations(stock.getAs(ENTRIES + "?dueFrom=1800-01-01", stock.user()), "dueFrom:INVALID");
    }

    private long packed(JsonNode product, JsonNode tin, Integer tareWeight, boolean opened) throws Exception {
        return id(stock.purchase("productId", id(product), "amount", 1, "unit", "g", "opened", opened,
                "containerTypeId", tin == null ? null : id(tin), "tareWeight", tareWeight).at("/entries/0"));
    }

    private JsonNode tin(String prefix) throws Exception {
        return stock.createMaster("/api/v1/container-types", "name", StockClient.unique(prefix), "tareWeight", 1,
                "active", true);
    }

    @Test // W06.6, API-C-5: each field has an order of its own, no value comes last both ways, equal ones go by id
    void list_sortsByContainerTareAndOpened() throws Exception {
        JsonNode product = stock.product();
        JsonNode second = tin("Tin B"); // created first: the order of the names is not that of the ids
        JsonNode first = tin("Tin A");
        long loose = packed(product, null, null, false);
        long inSecond = packed(product, second, 20, false);
        long inFirst = packed(product, first, 300, true);
        long alsoInFirst = packed(product, first, 300, true);
        String sorted = "productId=" + id(product) + "&sort=";

        assertThat(listed(sorted + "containerType")).containsExactly(inFirst, alsoInFirst, inSecond, loose);
        assertThat(listed(sorted + "containerType,desc")).containsExactly(inSecond, inFirst, alsoInFirst, loose);
        assertThat(listed(sorted + "tareWeight")).containsExactly(inSecond, inFirst, alsoInFirst, loose);
        assertThat(listed(sorted + "tareWeight,desc")).containsExactly(inFirst, alsoInFirst, inSecond, loose);
        assertThat(listed(sorted + "opened")).containsExactly(loose, inSecond, inFirst, alsoInFirst);
        assertThat(listed(sorted + "opened,desc")).containsExactly(inFirst, alsoInFirst, loose, inSecond);
    }

    @Test
    void unknownIds_areNotFound() throws Exception {
        long unknown = Long.MAX_VALUE;

        stock.assertProblem(stock.getAs(ENTRIES + "/" + unknown, stock.user()), 404, "NOT_FOUND");
        stock.assertProblem(stock.patchJson(ENTRIES + "/" + unknown, body("version", 0), stock.user()), 404,
                "NOT_FOUND");
        stock.assertProblem(stock.getAs(TRANSACTIONS + "/" + unknown, stock.user()), 404, "NOT_FOUND");
        stock.assertProblem(stock.reverse(unknown), 404, "NOT_FOUND");
    }

    private JsonNode patch(JsonNode entry, Object... changes) throws Exception {
        Map<String, Object> request = body(changes);
        request.put("version", entry.get("version"));
        return stock.expect(stock.patchJson(ENTRIES + "/" + id(entry), request, stock.user()), 200);
    }

    @Test // FM-S-2, FM-CT-2: a container type brings its tare, a tare sent along wins, null clears
    void patch_changesNoteContainerTypeAndTare() throws Exception {
        JsonNode entry = stock.entryOf(stock.product(), 500, 2);
        JsonNode tin = stock.containerType(120);

        entry = patch(entry, "note", " top shelf ", "containerTypeId", id(tin));
        assertThat(entry.get("note").asString()).isEqualTo("top shelf");
        assertThat(entry.at("/containerType/name")).isEqualTo(tin.get("name"));
        assertThat(decimal(entry.get("tareWeight"))).isEqualByComparingTo("120");
        entry = patch(entry, "containerTypeId", id(stock.containerType(300)), "tareWeight", 301);
        assertThat(decimal(entry.get("tareWeight"))).isEqualByComparingTo("301");
        entry = patch(entry, "containerTypeId", entry.at("/containerType/id"));
        assertThat(decimal(entry.get("tareWeight"))).as("the same type again").isEqualByComparingTo("301");
        entry = patch(entry, "containerTypeId", null, "note", " ");
        assertThat(entry.has("note")).isFalse();
        assertThat(entry.has("containerType")).isFalse();
        assertThat(decimal(entry.get("tareWeight"))).isEqualByComparingTo("301");
        entry = patch(entry, "tareWeight", null, "note", null);
        assertThat(entry.has("tareWeight")).isFalse();
        assertThat(entry.has("note")).isFalse();
        assertThat(decimal(entry.at("/stockAmount/amount"))).isEqualByComparingTo("500");
        assertThat(stock.entry(id(entry))).isEqualTo(entry);
    }

    @Test // FM-S-2, API-C-6
    void patch_refusesEverythingElse() throws Exception {
        JsonNode entry = stock.entryOf(stock.product(), 500, 2);
        String path = ENTRIES + "/" + id(entry);

        stock.assertViolations(stock.patchJson(path, body("version", 0, "amount", 1), stock.user()),
                "amount:UNKNOWN_PROPERTY");
        stock.assertViolations(stock.patchJson(path, body("note", "x"), stock.user()), "version:REQUIRED");
        stock.assertViolations(stock.patchJson(path, body("version", 0, "containerTypeId", Long.MAX_VALUE),
                stock.user()), "containerTypeId:UNKNOWN_ID");
        patch(entry, "note", "first");
        stock.assertProblem(stock.patchJson(path, body("version", 0, "note", "second"), stock.user()), 409,
                "CONCURRENT_MODIFICATION");
    }

    @Test // FM-P-4: the barcode of an entry can be deleted; the entry keeps everything else
    void deletedBarcode_leavesTheEntry() throws Exception {
        JsonNode product = stock.product("purchaseUnitId", id(stock.packageUnit()));
        JsonNode barcode = stock.barcode(product, 400);
        JsonNode entry = stock.purchase("productId", id(product), "productBarcodeId", id(barcode), "amount", 2,
                "price", 3).get("entries").get(0);

        String barcodes = StockClient.PRODUCTS + "/" + id(product) + "/barcodes";
        JsonNode withLastPrice = stock.master(barcodes).at("/content/0"); // a new version: the purchase set lastPrice

        stock.expect(stock.deleteMaster(barcodes, withLastPrice), 204);

        JsonNode kept = stock.entry(id(entry));
        assertThat(kept.has("productBarcodeId")).isFalse();
        assertThat(decimal(kept.at("/stockAmount/amount"))).isEqualByComparingTo("800");
        assertThat(decimal(kept.get("value"))).isEqualByComparingTo("3");
        patch(kept, "note", "still editable");
    }
}
