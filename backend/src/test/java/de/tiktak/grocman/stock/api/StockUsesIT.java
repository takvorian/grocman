package de.tiktak.grocman.stock.api;

import static de.tiktak.grocman.stock.api.StockClient.body;
import static de.tiktak.grocman.stock.api.StockClient.id;
import static de.tiktak.grocman.stock.api.StockClient.newKey;
import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.key.domain.BookingKeyService;
import de.tiktak.grocman.key.domain.ShippedKey;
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

/** Master records with stock or bookings are not deleted (FM-P-8, FM-K-3, W08). */
@IntegrationTest
class StockUsesIT {

    @Autowired
    private MockMvc mvc;
    @Autowired
    private JsonMapper json;
    @Autowired
    private UnitService units;
    @Autowired
    private TestUsers users;
    @Autowired
    private BookingKeyService keys;

    private StockClient stock;

    @BeforeEach
    void setUp() {
        stock = new StockClient(mvc, json, units, users);
    }

    @Test // FM-P-8, W08.1, W08.4: refused as in use, also once the entry is closed
    void recordsOfAnEntry_cannotBeDeleted() throws Exception {
        JsonNode pack = stock.packageUnit();
        JsonNode product = stock.product("purchaseUnitId", id(pack), "defaultLocationId", null);
        JsonNode barcode = stock.barcode(product, 100);
        JsonNode location = stock.location();
        JsonNode store = stock.store();
        JsonNode tin = stock.containerType(100);
        JsonNode booked = stock.purchase("productId", id(product), "productBarcodeId", id(barcode), "amount", 2,
                "unit", pack.get("abbreviation"), "locationId", id(location), "storeId", id(store),
                "containerTypeId", id(tin));

        assertThat(stock.master("/api/v1/locations/" + id(location)).at("/usage/stockEntries").asInt()).isEqualTo(1);
        assertThat(stock.master("/api/v1/container-types/" + id(tin)).get("usageCount").asInt()).isEqualTo(1);
        assertRefused(product, location, store, tin, pack);
        stock.expect(stock.reverse(id(booked.get("transaction"))), 200);
        assertThat(stock.master("/api/v1/locations/" + id(location)).at("/usage/stockEntries").asInt()).isZero();
        assertRefused(product, location, store, tin, pack);
    }

    private void assertRefused(JsonNode product, JsonNode location, JsonNode store, JsonNode tin, JsonNode pack)
            throws Exception {
        Map<String, JsonNode> used = Map.of("/api/v1/products", product, "/api/v1/locations", location,
                "/api/v1/stores", store, "/api/v1/container-types", tin, "/api/v1/units", pack);
        Map<String, String> codes = Map.of("/api/v1/products", "PRODUCT_IN_USE", "/api/v1/locations",
                "LOCATION_IN_USE", "/api/v1/stores", "STORE_IN_USE", "/api/v1/container-types",
                "CONTAINER_TYPE_IN_USE", "/api/v1/units", "UNIT_IN_USE");
        for (Map.Entry<String, JsonNode> record : used.entrySet()) {
            stock.assertProblem(stock.deleteMaster(record.getKey(), record.getValue()), 409,
                    codes.get(record.getKey()));
        }
    }

    @Test // FM-K-3, FM-BK-4: the key of a booking counts as used
    void keyOfABooking_isCounted() throws Exception {
        long key = keys.findShipped(ShippedKey.PURCHASE_KIND_SINGLE_PURCHASE).orElseThrow().id();
        long before = uses(key);

        stock.expect(stock.post(StockClient.PURCHASES, body("keyId", key, "lines", List.of(body("productId",
                id(stock.product()), "amount", 1, "unit", "g"))), newKey(), stock.user()), 200);

        assertThat(uses(key)).isEqualTo(before + 1);
    }

    private long uses(long key) {
        return keys.findShipped(ShippedKey.PURCHASE_KIND_SINGLE_PURCHASE).filter(found -> found.id() == key)
                .orElseThrow().usageCount();
    }

    @Test // FM-BK-14: entries count once; a store its entry has given up counts by the rows that still name it
    void storeOfAMergedEntry_isCountedByItsRows() throws Exception {
        JsonNode store = stock.store();
        JsonNode product = stock.product();
        JsonNode bought = stock.purchase("productId", id(product), "amount", 500, "unit", "g", "storeId", id(store));
        JsonNode elsewhere = stock.purchase("productId", id(product), "amount", 1, "unit", "g");
        assertThat(usesOfStore(store)).isEqualTo(1); // the entry

        JsonNode merged = stock.expect(stock.post(TransitionClient.MERGES, TransitionClient.merge(
                bought.at("/entries/0"), elsewhere.at("/entries/0")), newKey(), stock.user()), 200);
        assertThat(merged.at("/entries/0").has("store")).isFalse();
        assertThat(usesOfStore(store)).isEqualTo(2); // the rows of the purchase and of the merge

        stock.expect(stock.reverse(id(merged.get("transaction"))), 200);
        assertThat(usesOfStore(store)).isEqualTo(1); // the entry has it again, whatever its three rows say
    }

    private int usesOfStore(JsonNode store) throws Exception {
        return stock.master("/api/v1/stores/" + id(store)).at("/usage/total").asInt();
    }
}
