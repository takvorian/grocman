package de.tiktak.grocman.masterdata.api;

import static de.tiktak.grocman.masterdata.api.MasterDataClient.GROUP_ORDER;
import static de.tiktak.grocman.masterdata.api.MasterDataClient.OUTSIDER;
import static de.tiktak.grocman.masterdata.api.MasterDataClient.PRODUCT_GROUPS;
import static de.tiktak.grocman.masterdata.api.MasterDataClient.READER;
import static de.tiktak.grocman.masterdata.api.MasterDataClient.STOCK_READER;
import static de.tiktak.grocman.masterdata.api.MasterDataClient.STORES;
import static de.tiktak.grocman.masterdata.api.MasterDataClient.WRITER;
import static de.tiktak.grocman.masterdata.api.MasterDataClient.body;
import static de.tiktak.grocman.masterdata.api.MasterDataClient.unique;
import static de.tiktak.grocman.masterdata.api.MasterDataClient.withVersion;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.masterdata.domain.RecordUse;
import de.tiktak.grocman.masterdata.domain.TestRecordUses;
import de.tiktak.grocman.testsupport.IntegrationTest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Product groups and their order, default and per store, through the API (FM-L-3, W10.2, W10.3, Q-SEC-5). */
@IntegrationTest
@Import(TestRecordUses.class)
class ProductGroupsIT {

    private static final int PARALLEL_REQUESTS = 4;

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JsonMapper json;

    private MasterDataClient api;

    @BeforeEach
    void setUp() {
        api = new MasterDataClient(mvc, json);
    }

    private static Map<String, Object> group(String name, boolean active) {
        return body("name", name, "description", "Aisle 3", "active", active);
    }

    private JsonNode createGroup() throws Exception {
        return api.create(PRODUCT_GROUPS, group(unique("Group"), true));
    }

    private long createStore() throws Exception {
        return api.create(STORES, body("name", unique("Store"), "color", "#00AA00", "active", true)).get("id")
                .asLong();
    }

    @Test // W10.2: product groups are created, renamed and deactivated; deleted only without use
    void group_lifecycle() throws Exception {
        String name = unique("Fruit & Vegetables");
        JsonNode created = api.expect(api.postJson(PRODUCT_GROUPS, group(name, true), WRITER)
                .andExpect(jsonPath("$.name").value(name))
                .andExpect(jsonPath("$.description").value("Aisle 3"))
                .andExpect(jsonPath("$.usage.products").value(0)), 201);
        long id = created.get("id").asLong();
        String path = PRODUCT_GROUPS + "/" + id;

        api.putJson(path, withVersion(body("name", name + " fresh", "active", false), 0), WRITER)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value(name + " fresh"))
                .andExpect(jsonPath("$.description").doesNotExist())
                .andExpect(jsonPath("$.active").value(false));
        api.postJson(PRODUCT_GROUPS, group(name.toUpperCase() + " FRESH", true), WRITER)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCodes.NAME_NOT_UNIQUE))
                .andExpect(jsonPath("$.errors[0].field").value("name"))
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_NAME_NOT_UNIQUE));
        assertThat(api.list(PRODUCT_GROUPS + "?active=false&q=" + name.substring(name.length() - 8)))
                .singleElement().satisfies(node -> assertThat(node.get("id").asLong()).isEqualTo(id));

        TestRecordUses.use(RecordUse.PRODUCT_GROUP_PRODUCTS, id, 21);
        api.getAs(path, READER).andExpect(jsonPath("$.usage.products").value(21));
        api.deleteAs(path, 1, WRITER)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCodes.PRODUCT_GROUP_IN_USE));
        TestRecordUses.use(RecordUse.PRODUCT_GROUP_PRODUCTS, id, 0);
        api.deleteAs(path, 0, WRITER).andExpect(status().isConflict());
        api.deleteAs(path, 1, WRITER).andExpect(status().isNoContent());
        api.getAs(path, READER).andExpect(status().isNotFound());
    }

    @Test // FM-L-3: the default order is saved as complete list and applies to stores without own order
    void defaultOrder() throws Exception {
        createGroup();
        createGroup();
        long store = createStore();
        List<Long> before = groupIds(api.getJson(GROUP_ORDER));
        List<Map<String, Object>> reversed = entries(api.getJson(GROUP_ORDER)).reversed();

        JsonNode saved = api.expect(api.putJson(GROUP_ORDER, body("productGroups", reversed), WRITER), 200);

        assertThat(saved.get("own").asBoolean()).isFalse();
        assertThat(saved.get("store")).isNull();
        assertThat(groupIds(saved)).isEqualTo(before.reversed());
        assertThat(saved.get("productGroups").get(0).get("position").asInt()).isEqualTo(1);
        assertThat(saved.get("productGroups").get(0).get("productGroup").get("sortOrder").asInt()).isEqualTo(1);
        JsonNode forStore = api.getJson(GROUP_ORDER + "?storeId=" + store);
        assertThat(forStore.get("own").asBoolean()).isFalse();
        assertThat(forStore.get("store").get("id").asLong()).isEqualTo(store);
        assertThat(groupIds(forStore)).isEqualTo(before.reversed());
        assertThat(forStore.get("productGroups").get(0).get("version")).isNull();
        assertThat(api.list(PRODUCT_GROUPS + "?size=500").stream().map(node -> node.get("id").asLong()).toList())
                .isEqualTo(before.reversed());
    }

    @Test // FM-L-3, W10.3: a store's own order; new groups follow the placed ones; reset returns to the default
    void ownOrderOfAStore() throws Exception {
        createGroup();
        createGroup();
        long store = createStore();
        String path = GROUP_ORDER + "?storeId=" + store;
        List<Map<String, Object>> own = entries(api.getJson(path));
        Collections.rotate(own, 1);

        JsonNode saved = api.expect(api.putJson(path, body("productGroups", own), WRITER), 200);
        assertThat(saved.get("own").asBoolean()).isTrue();
        assertThat(groupIds(saved)).isEqualTo(own.stream().map(entry -> (Long) entry.get("id")).toList());
        assertThat(saved.get("productGroups").get(0).get("version").asLong()).isZero();
        List<Long> defaultOrder = groupIds(api.getJson(GROUP_ORDER));
        assertThat(defaultOrder).isNotEqualTo(groupIds(saved));

        JsonNode added = createGroup();
        JsonNode withNew = api.getJson(path);
        assertThat(groupIds(withNew).getLast()).isEqualTo(added.get("id").asLong());
        assertThat(withNew.get("productGroups").get(withNew.get("productGroups").size() - 1).get("version"))
                .isNull();

        // saving again with the new group (without version) places it
        List<Map<String, Object>> again = entries(withNew);
        Collections.swap(again, 0, again.size() - 1);
        JsonNode placed = api.expect(api.putJson(path, body("productGroups", again), WRITER), 200);
        assertThat(groupIds(placed).getFirst()).isEqualTo(added.get("id").asLong());

        mvc.perform(delete(GROUP_ORDER).param("storeId", Long.toString(store)).with(WRITER))
                .andExpect(status().isNoContent());
        JsonNode reset = api.getJson(path);
        assertThat(reset.get("own").asBoolean()).isFalse();
        assertThat(groupIds(reset)).isEqualTo(groupIds(api.getJson(GROUP_ORDER)));
    }

    @Test // FM-L-3: a deactivated group keeps its place; a deleted one leaves every order in the same transaction
    void deactivatedAndDeletedGroups() throws Exception {
        JsonNode group = createGroup();
        long groupId = group.get("id").asLong();
        long store = createStore();
        String path = GROUP_ORDER + "?storeId=" + store;
        List<Map<String, Object>> own = entries(api.getJson(path));
        Collections.reverse(own);
        api.expect(api.putJson(path, body("productGroups", own), WRITER), 200);
        int position = groupIds(api.getJson(path)).indexOf(groupId);

        api.expect(api.putJson(PRODUCT_GROUPS + "/" + groupId, withVersion(group(group.get("name").asString(),
                false), 0), WRITER), 200);
        JsonNode deactivated = api.getJson(path);
        assertThat(groupIds(deactivated).indexOf(groupId)).isEqualTo(position);
        assertThat(deactivated.get("productGroups").get(position).get("productGroup").get("active").asBoolean())
                .isFalse();

        api.deleteAs(PRODUCT_GROUPS + "/" + groupId, 1, WRITER).andExpect(status().isNoContent());
        assertThat(groupIds(api.getJson(path))).doesNotContain(groupId);
        assertThat(groupIds(api.getJson(GROUP_ORDER))).doesNotContain(groupId);
        assertThat(api.getJson(path).get("own").asBoolean()).isTrue();
    }

    @Test // FM-L-3: a list that no longer matches the groups is 409 ORDER_MISMATCH, a repeated group 400; nothing saved
    void invalidOrders_areRefused() throws Exception {
        createGroup();
        long store = createStore();
        for (String path : List.of(GROUP_ORDER, GROUP_ORDER + "?storeId=" + store)) {
            List<Map<String, Object>> entries = entries(api.getJson(path));
            api.putJson(path, body("productGroups", entries.subList(1, entries.size())), WRITER)
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value(ErrorCodes.ORDER_MISMATCH));
            List<Map<String, Object>> twice = new ArrayList<>(entries);
            twice.add(entries.getFirst());
            api.putJson(path, body("productGroups", twice), WRITER)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_DUPLICATE));
            List<Map<String, Object>> unknown = new ArrayList<>(entries);
            unknown.set(0, body("id", -3L, "version", 0L));
            api.putJson(path, body("productGroups", unknown), WRITER)
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value(ErrorCodes.ORDER_MISMATCH));
            api.putJson(path, body("productGroups", List.of(body("version", 1L))), WRITER)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors[0].field").value("productGroups[0].id"));
        }
        assertThat(api.getJson(GROUP_ORDER + "?storeId=" + store).get("own").asBoolean()).isFalse();
    }

    @Test // FM-L-3: a save based on an outdated read is refused instead of silently mixing two orders
    void staleOrders_areConflicts() throws Exception {
        createGroup();
        createGroup();
        long store = createStore();
        String path = GROUP_ORDER + "?storeId=" + store;
        List<Map<String, Object>> first = entries(api.getJson(path));
        List<Map<String, Object>> second = new ArrayList<>(first);
        Collections.reverse(second);

        api.expect(api.putJson(path, body("productGroups", first), WRITER), 200);
        api.putJson(path, body("productGroups", second), WRITER)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCodes.CONCURRENT_MODIFICATION));

        List<Map<String, Object>> current = entries(api.getJson(path));
        mvc.perform(delete(GROUP_ORDER).param("storeId", Long.toString(store)).with(WRITER))
                .andExpect(status().isNoContent());
        api.putJson(path, body("productGroups", current), WRITER)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCodes.CONCURRENT_MODIFICATION));

        List<Map<String, Object>> defaults = entries(api.getJson(GROUP_ORDER));
        api.expect(api.putJson(GROUP_ORDER, body("productGroups", defaults.reversed()), WRITER), 200);
        api.putJson(GROUP_ORDER, body("productGroups", defaults), WRITER)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCodes.CONCURRENT_MODIFICATION));
    }

    @Test // FM-L-3, API-C-6: in the default order every entry needs its version; a missing one is a field error
    void defaultOrderEntryWithoutVersion_isAFieldError() throws Exception {
        createGroup();
        createGroup();
        List<Map<String, Object>> entries = entries(api.getJson(GROUP_ORDER));
        entries.set(1, body("id", entries.get(1).get("id")));

        api.putJson(GROUP_ORDER, body("productGroups", entries), WRITER)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.length()").value(1))
                .andExpect(jsonPath("$.errors[0].field").value("productGroups[1].version"))
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_NOT_NULL));
    }

    @Test // FM-L-3: the default order's entry version is the group's: a rename between loading and saving conflicts
    void renameBetweenLoadingAndSavingTheDefaultOrder_isAConflict() throws Exception {
        JsonNode group = createGroup();
        createGroup();
        List<Map<String, Object>> loaded = entries(api.getJson(GROUP_ORDER));
        api.expect(api.putJson(PRODUCT_GROUPS + "/" + group.get("id").asLong(), withVersion(group(
                group.get("name").asString() + " renamed", true), group.get("version").asLong()), WRITER), 200);

        api.putJson(GROUP_ORDER, body("productGroups", loaded.reversed()), WRITER)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCodes.CONCURRENT_MODIFICATION));
        api.expect(api.putJson(GROUP_ORDER, body("productGroups", entries(api.getJson(GROUP_ORDER)).reversed()),
                WRITER), 200);
    }

    @Test // FM-L-3: parallel first saves of a store's order: one wins, the others get 409, the order stays whole
    void parallelSaves_leaveOneConsistentOrder() throws Exception {
        createGroup();
        createGroup();
        long store = createStore();
        String path = GROUP_ORDER + "?storeId=" + store;
        List<Map<String, Object>> entries = entries(api.getJson(path));
        Callable<Integer> save = () -> {
            List<Map<String, Object>> shuffled = new ArrayList<>(entries);
            Collections.shuffle(shuffled);
            return api.putJson(path, body("productGroups", shuffled), WRITER).andReturn().getResponse().getStatus();
        };

        List<Integer> statuses = MasterDataClient.parallel(PARALLEL_REQUESTS, save);

        assertThat(statuses).allMatch(status -> status == 200 || status == 409).containsOnlyOnce(200);
        JsonNode order = api.getJson(path);
        assertThat(order.get("own").asBoolean()).isTrue();
        assertThat(groupIds(order)).hasSize(entries.size()).doesNotHaveDuplicates();
        order.get("productGroups").forEach(position -> assertThat(position.get("version").asLong()).isZero());
    }

    @Test // Q-SEC-5, W10.3: reading needs MASTERDATA_READ, saving and resetting MASTERDATA_WRITE; unknown stores 404
    void permissionsAndUnknownStores() throws Exception {
        long store = createStore();
        String path = GROUP_ORDER + "?storeId=" + store;
        List<Map<String, Object>> entries = entries(api.getJson(path));

        api.getAs(GROUP_ORDER, STOCK_READER).andExpect(status().isForbidden());
        api.getAs(PRODUCT_GROUPS, OUTSIDER).andExpect(status().isForbidden());
        api.putJson(path, body("productGroups", entries), READER).andExpect(status().isForbidden());
        mvc.perform(delete(GROUP_ORDER).param("storeId", Long.toString(store)).with(READER))
                .andExpect(status().isForbidden());
        api.postJson(PRODUCT_GROUPS, group(unique("Reader"), true), READER).andExpect(status().isForbidden());

        api.getAs(GROUP_ORDER + "?storeId=-1", READER).andExpect(status().isNotFound());
        api.putJson(GROUP_ORDER + "?storeId=-1", body("productGroups", entries), WRITER)
                .andExpect(status().isNotFound());
        mvc.perform(delete(GROUP_ORDER).param("storeId", "-1").with(WRITER)).andExpect(status().isNotFound());
        mvc.perform(delete(GROUP_ORDER).with(WRITER)).andExpect(status().isBadRequest());
    }

    private static List<Long> groupIds(JsonNode order) {
        List<Long> ids = new ArrayList<>();
        order.get("productGroups").forEach(position -> ids.add(position.get("productGroup").get("id").asLong()));
        return ids;
    }

    /** The entries to send back for {@code order}: id and, where the order has one, version. */
    private static List<Map<String, Object>> entries(JsonNode order) {
        List<Map<String, Object>> entries = new ArrayList<>();
        order.get("productGroups").forEach(position -> entries.add(body("id",
                position.get("productGroup").get("id").asLong(), "version",
                position.has("version") ? position.get("version").asLong() : null)));
        return entries;
    }
}
