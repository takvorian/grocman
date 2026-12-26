package de.tiktak.grocman.masterdata.api;

import static de.tiktak.grocman.masterdata.api.MasterDataClient.LOCATIONS;
import static de.tiktak.grocman.masterdata.api.MasterDataClient.OUTSIDER;
import static de.tiktak.grocman.masterdata.api.MasterDataClient.READER;
import static de.tiktak.grocman.masterdata.api.MasterDataClient.WRITER;
import static de.tiktak.grocman.masterdata.api.MasterDataClient.body;
import static de.tiktak.grocman.masterdata.api.MasterDataClient.entry;
import static de.tiktak.grocman.masterdata.api.MasterDataClient.unique;
import static de.tiktak.grocman.masterdata.api.MasterDataClient.withVersion;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.masterdata.domain.RecordUse;
import de.tiktak.grocman.masterdata.domain.TestRecordUses;
import de.tiktak.grocman.testsupport.IntegrationTest;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Storage locations through the API (FM-L-1, W08.1–W08.3, Q-SEC-5). */
@IntegrationTest
@Import(TestRecordUses.class)
class LocationsIT {

    private static final int PARALLEL_REQUESTS = 6;

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JsonMapper json;

    private MasterDataClient api;

    @BeforeEach
    void setUp() {
        api = new MasterDataClient(mvc, json);
    }

    private static Map<String, Object> location(String name, String type, boolean active) {
        return body("name", name, "description", "Kitchen", "type", type, "active", active);
    }

    @Test // FM-L-1, W08.1: a location has name, description, type as data, position and active flag
    void location_lifecycle() throws Exception {
        String name = unique("  Fridge");
        var created = api.postJson(LOCATIONS, location(name, "COOLING", true), WRITER)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value(name.strip()))
                .andExpect(jsonPath("$.description").value("Kitchen"))
                .andExpect(jsonPath("$.type").value("COOLING"))
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.version").value(0))
                .andExpect(jsonPath("$.usage.stockEntries").value(0))
                .andExpect(jsonPath("$.usage.consumeLocationForProducts").value(0))
                .andExpect(jsonPath("$.usage.defaultLocationForProducts").value(0))
                .andExpect(jsonPath("$.usage.total").value(0));
        JsonNode location = api.read(created);
        String path = LOCATIONS + "/" + location.get("id").asLong();
        created.andExpect(header().string(HttpHeaders.LOCATION, path));

        // W08.2: the type can be changed; a blank description is stored as none and then absent
        api.putJson(path, withVersion(body("name", "Freezer " + name, "description", "  ", "type", "FREEZER",
                        "active", false), 0), WRITER)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.type").value("FREEZER"))
                .andExpect(jsonPath("$.description").doesNotExist())
                .andExpect(jsonPath("$.active").value(false))
                .andExpect(jsonPath("$.sortOrder").value(location.get("sortOrder").asInt()))
                .andExpect(jsonPath("$.version").value(1));
        api.getAs(path, READER).andExpect(status().isOk()).andExpect(jsonPath("$.type").value("FREEZER"));

        api.deleteAs(path, 1, WRITER).andExpect(status().isNoContent());
        api.getAs(path, READER).andExpect(status().isNotFound());
    }

    @Test // FM-L-1: the type is one of NORMAL, COOLING, FREEZER; nothing else is accepted
    void unknownType_isFieldError() throws Exception {
        api.postJson(LOCATIONS, location(unique("Cellar"), "WARM", true), WRITER)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("type"));
        api.postJson(LOCATIONS, body("name", unique("Cellar"), "active", true), WRITER)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("type"));
    }

    @Test // W08.1: new locations come last; the list is in their order unless sorted otherwise
    void newLocations_comeLast() throws Exception {
        JsonNode first = api.create(LOCATIONS, location(unique("First"), "NORMAL", true));
        JsonNode second = api.create(LOCATIONS, location(unique("Second"), "NORMAL", true));

        assertThat(second.get("sortOrder").asInt()).isGreaterThan(first.get("sortOrder").asInt());
        List<Long> ids = api.list(LOCATIONS + "?size=500").stream().map(node -> node.get("id").asLong()).toList();
        assertThat(ids.indexOf(second.get("id").asLong())).isGreaterThan(ids.indexOf(first.get("id").asLong()));
    }

    @Test // Q-UX-2: search ignoring case and accents, filter by active flag and type, sort
    void list_searchesAndFilters() throws Exception {
        String marker = unique("Kühl").replace(" ", "");
        api.create(LOCATIONS, location(marker + " A", "COOLING", true));
        api.create(LOCATIONS, location(marker + " B", "NORMAL", true));
        api.create(LOCATIONS, location(marker + " C", "COOLING", false));
        String search = LOCATIONS + "?q=" + marker.toUpperCase().replace("Ü", "U");

        assertThat(api.getJson(search).get("totalElements").asInt()).isEqualTo(3);
        assertThat(names(search + "&type=COOLING")).containsExactly(marker + " A", marker + " C");
        assertThat(names(search + "&type=COOLING&active=true")).containsExactly(marker + " A");
        assertThat(names(search + "&sort=name,desc")).containsExactly(marker + " C", marker + " B", marker + " A");
        api.getAs(LOCATIONS + "?q=%25_", READER).andExpect(status().isOk());
        api.getAs(LOCATIONS + "?sort=description", READER)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_NOT_SORTABLE));
        api.getAs(LOCATIONS + "?q=" + "x".repeat(101), READER).andExpect(status().isBadRequest());
    }

    @Test // D11: sorting by name follows the comparison key, so it is the same on every database
    void list_sortsNamesIgnoringCaseAndAccents() throws Exception {
        String marker = unique("Sorted").replace(" ", "");
        for (String name : List.of("b", "Äa", "C", "ab")) {
            api.create(LOCATIONS, location(marker + " " + name, "NORMAL", true));
        }

        assertThat(names(LOCATIONS + "?q=" + marker + "&sort=name"))
                .containsExactly(marker + " Äa", marker + " ab", marker + " b", marker + " C");
    }

    @Test // D11: names are unique ignoring case and accents
    void nameVariants_areConflicts() throws Exception {
        String suffix = unique("").strip();
        api.create(LOCATIONS, location("Speisekammer " + suffix, "NORMAL", true));
        JsonNode other = api.create(LOCATIONS, location("Keller " + suffix, "NORMAL", true));

        api.postJson(LOCATIONS, location(" SPEISEKÄMMER  " + suffix.toUpperCase(), "NORMAL", true), WRITER)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCodes.NAME_NOT_UNIQUE))
                .andExpect(jsonPath("$.errors[0].field").value("name"))
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_NAME_NOT_UNIQUE));
        api.putJson(LOCATIONS + "/" + other.get("id").asLong(), withVersion(location("speisekammer " + suffix,
                        "NORMAL", true), 0), WRITER)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCodes.NAME_NOT_UNIQUE))
                .andExpect(jsonPath("$.errors[0].field").value("name"))
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_NAME_NOT_UNIQUE));
        api.postJson(LOCATIONS, location("\u200Bx", "NORMAL", true), WRITER)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("name"))
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_NAME_INVALID_CHARACTER));
        api.postJson(LOCATIONS, location(" ", "NORMAL", true), WRITER)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_REQUIRED));
        api.postJson(LOCATIONS, body("name", unique("Shelf"), "description", "x".repeat(501), "type", "NORMAL",
                        "active", true), WRITER)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("description"));
        api.postJson(LOCATIONS, body("name", unique("Shelf"), "description", "a\u0000b", "type", "NORMAL",
                        "active", true), WRITER)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_TEXT_NOT_STORABLE));
    }

    @Test // D11: the database enforces uniqueness: parallel creations of one name leave exactly one location
    void parallelCreations_leaveOneLocation() throws Exception {
        String name = unique("Pantry");
        Callable<Integer> create = () -> api.postJson(LOCATIONS, location(name, "NORMAL", true), WRITER)
                .andReturn().getResponse().getStatus();

        List<Integer> statuses = MasterDataClient.parallel(PARALLEL_REQUESTS, create);

        assertThat(statuses).allMatch(status -> status == 201 || status == 409).containsOnlyOnce(201);
        assertThat(api.getJson(LOCATIONS + "?q=" + name.substring(name.length() - 8)).get("totalElements").asInt())
                .isEqualTo(1);
    }

    @Test // API-C-6: changes and deletions need the version read; a stale one is a conflict
    void optimisticLocking() throws Exception {
        JsonNode created = api.create(LOCATIONS, location(unique("Box"), "NORMAL", true));
        String path = LOCATIONS + "/" + created.get("id").asLong();
        Map<String, Object> change = location(created.get("name").asString(), "FREEZER", true);

        api.putJson(path, change, WRITER)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("version"));
        api.putJson(path, withVersion(change, 7), WRITER)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCodes.CONCURRENT_MODIFICATION));
        mvc.perform(put(path).with(WRITER).header(HttpHeaders.IF_MATCH, "\"0\"")
                        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(change)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(1));
        api.deleteAs(path, 0, WRITER)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCodes.CONCURRENT_MODIFICATION));
        mvc.perform(delete(path).with(WRITER)).andExpect(status().isBadRequest());
        mvc.perform(delete(path).with(WRITER).header(HttpHeaders.IF_MATCH, "1")).andExpect(status().isNoContent());
        api.putJson(path, withVersion(change, 1), WRITER).andExpect(status().isNotFound());
        api.deleteAs(path, 1, WRITER).andExpect(status().isNotFound());
    }

    @Test // W08.1, W08.3: a location in use shows its uses and is deactivated, not deleted
    void usedLocation_isDeactivatedNotDeleted() throws Exception {
        JsonNode created = api.create(LOCATIONS, location(unique("Used"), "COOLING", true));
        long id = created.get("id").asLong();
        String path = LOCATIONS + "/" + id;
        TestRecordUses.use(RecordUse.LOCATION_STOCK_ENTRIES, id, 24);
        TestRecordUses.use(RecordUse.LOCATION_CONSUME_FOR_PRODUCTS, id, 31);
        TestRecordUses.use(RecordUse.LOCATION_OTHER, id, 2);

        api.getAs(path, READER)
                .andExpect(jsonPath("$.usage.stockEntries").value(24))
                .andExpect(jsonPath("$.usage.consumeLocationForProducts").value(31))
                .andExpect(jsonPath("$.usage.defaultLocationForProducts").value(0))
                .andExpect(jsonPath("$.usage.total").value(57));
        api.deleteAs(path, 0, WRITER)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCodes.LOCATION_IN_USE));
        api.putJson(path, withVersion(location(created.get("name").asString(), "COOLING", false), 0), WRITER)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));

        TestRecordUses.use(RecordUse.LOCATION_STOCK_ENTRIES, id, 0);
        TestRecordUses.use(RecordUse.LOCATION_CONSUME_FOR_PRODUCTS, id, 0);
        TestRecordUses.use(RecordUse.LOCATION_OTHER, id, 1);
        api.deleteAs(path, 1, WRITER).andExpect(jsonPath("$.code").value(ErrorCodes.LOCATION_IN_USE));
        TestRecordUses.use(RecordUse.LOCATION_OTHER, id, 0);
        api.deleteAs(path, 1, WRITER).andExpect(status().isNoContent());
    }

    @Test // W08.1: drag to reorder sets the order of all locations in one request
    void reorder_setsTheOrderOfAll() throws Exception {
        api.create(LOCATIONS, location(unique("Shelf"), "NORMAL", true));
        List<JsonNode> all = api.list(LOCATIONS + "?size=500");
        List<JsonNode> reversed = new ArrayList<>(all.reversed());

        var response = api.putJson(LOCATIONS + "/order", body("locations",
                reversed.stream().map(MasterDataClient::entry).toList()), WRITER).andExpect(status().isOk());

        JsonNode content = api.read(response).get("content");
        for (int index = 0; index < reversed.size(); index++) {
            assertThat(content.get(index).get("id").asLong()).isEqualTo(reversed.get(index).get("id").asLong());
            assertThat(content.get(index).get("sortOrder").asInt()).isEqualTo(index + 1);
        }
        assertThat(api.list(LOCATIONS + "?size=500").stream().map(node -> node.get("id").asLong()).toList())
                .isEqualTo(reversed.stream().map(node -> node.get("id").asLong()).toList());
    }

    @Test // W08.1: the new order names every location once, with the version read
    void reorder_refusesIncompleteDuplicateUnknownAndStaleLists() throws Exception {
        api.create(LOCATIONS, location(unique("Rack"), "NORMAL", true));
        List<JsonNode> all = api.list(LOCATIONS + "?size=500");
        List<Map<String, Object>> entries = new ArrayList<>(all.stream().map(MasterDataClient::entry).toList());

        // a location created meanwhile: only reloading helps (409 like the key order)
        api.putJson(LOCATIONS + "/order", body("locations", entries.subList(1, entries.size())), WRITER)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCodes.ORDER_MISMATCH));
        List<Map<String, Object>> duplicate = new ArrayList<>(entries);
        duplicate.add(entries.getFirst());
        api.putJson(LOCATIONS + "/order", body("locations", duplicate), WRITER)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("locations"))
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_DUPLICATE));
        List<Map<String, Object>> unknown = new ArrayList<>(entries);
        unknown.add(body("id", -5L, "version", 0L));
        api.putJson(LOCATIONS + "/order", body("locations", unknown), WRITER)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCodes.ORDER_MISMATCH));
        List<Map<String, Object>> stale = new ArrayList<>(entries);
        stale.set(0, withVersion(entries.getFirst(), 99));
        api.putJson(LOCATIONS + "/order", body("locations", stale), WRITER)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCodes.CONCURRENT_MODIFICATION));
        api.putJson(LOCATIONS + "/order", body("locations", List.of(body("id", 1L))), WRITER)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("locations[0].version"));
    }

    @Test // Q-SEC-5: reading needs MASTERDATA_READ, changing MASTERDATA_WRITE
    void permissions() throws Exception {
        JsonNode created = api.create(LOCATIONS, location(unique("Guarded"), "NORMAL", true));
        String path = LOCATIONS + "/" + created.get("id").asLong();

        api.getAs(LOCATIONS, OUTSIDER).andExpect(status().isForbidden());
        api.getAs(path, OUTSIDER).andExpect(status().isForbidden());
        api.postJson(LOCATIONS, location(unique("Reader"), "NORMAL", true), READER)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCodes.FORBIDDEN));
        api.putJson(path, withVersion(location(unique("Reader"), "NORMAL", true), 0), READER)
                .andExpect(status().isForbidden());
        api.putJson(LOCATIONS + "/order", body("locations", List.of(entry(created))), READER)
                .andExpect(status().isForbidden());
        api.deleteAs(path, 0, READER).andExpect(status().isForbidden());
        mvc.perform(get(path)).andExpect(status().isUnauthorized());
        api.getAs(path, READER).andExpect(status().isOk());
    }

    private List<String> names(String path) throws Exception {
        return api.list(path).stream().map(node -> node.get("name").asString()).toList();
    }
}
