package de.tiktak.grocman.masterdata.api;

import static de.tiktak.grocman.masterdata.api.UnitApi.CONTAINER_TYPES;
import static de.tiktak.grocman.masterdata.api.UnitApi.READER;
import static de.tiktak.grocman.masterdata.api.UnitApi.WRITER;
import static de.tiktak.grocman.masterdata.api.UnitApi.containerType;
import static de.tiktak.grocman.masterdata.api.UnitApi.ids;
import static de.tiktak.grocman.masterdata.api.UnitApi.unique;
import static de.tiktak.grocman.masterdata.api.UnitApi.withVersion;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.masterdata.domain.ContainerType;
import de.tiktak.grocman.masterdata.domain.MasterDataUsageCounters;
import de.tiktak.grocman.masterdata.domain.TestContainerTypeUsageCounter;
import de.tiktak.grocman.masterdata.persistence.ContainerTypeRepository;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.TestUsers;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Container types through the API (FM-CT-1, W08.4). */
@IntegrationTest
@MasterDataUsageCounters
class ContainerTypesIT {

    private static final int PARALLEL_ROUNDS = 5;
    @Autowired
    private MockMvc mvc;

    @Autowired
    private JsonMapper json;

    @Autowired
    private TestContainerTypeUsageCounter usageCounter;

    @Autowired
    private ContainerTypeRepository containerTypeRepository;

    @Autowired
    private TransactionTemplate transactions;

    private UnitApi api;

    @BeforeEach
    void setUp() {
        api = new UnitApi(mvc, json);
    }

    @Test // FM-CT-1, W08.4: name, tare weight in grams, optional capacity, note, position, active flag
    void containerType_lifecycle() throws Exception {
        JsonNode litre = api.createUnit();
        String name = unique("Swing-top jar 1 l ");
        Map<String, Object> body = containerType(name, "345");
        body.put("capacityAmount", 1);
        body.put("capacityUnitId", litre.get("id").asLong());
        body.put("note", "with rubber ring");
        var created = api.postJson(CONTAINER_TYPES, body, WRITER)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value(name.strip()))
                .andExpect(jsonPath("$.capacityUnit.id").value(litre.get("id").asLong()))
                .andExpect(jsonPath("$.capacityUnit.abbreviation").value(litre.get("abbreviation").asString()))
                .andExpect(jsonPath("$.note").value("with rubber ring"))
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.usageCount").value(0))
                .andExpect(jsonPath("$.version").value(0));
        JsonNode response = api.read(created);
        assertThat(response.get("tareWeight").decimalValue()).isEqualTo(new BigDecimal("345.0000"));
        assertThat(response.get("capacityAmount").decimalValue()).isEqualTo(new BigDecimal("1.0000"));
        String path = CONTAINER_TYPES + "/" + response.get("id").asLong();
        created.andExpect(header().string(HttpHeaders.LOCATION, path));

        Map<String, Object> withoutCapacity = containerType(name, "262.5");
        withoutCapacity.put("active", false);
        JsonNode changed = api.read(api.putJson(path, withVersion(withoutCapacity, 0), WRITER)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.capacityAmount").doesNotExist())
                .andExpect(jsonPath("$.capacityUnit").doesNotExist())
                .andExpect(jsonPath("$.note").doesNotExist())
                .andExpect(jsonPath("$.active").value(false))
                .andExpect(jsonPath("$.sortOrder").value(response.get("sortOrder").asInt())));
        assertThat(changed.get("tareWeight").decimalValue()).isEqualTo(new BigDecimal("262.5000"));

        api.deleteAs(path, 1, WRITER).andExpect(status().isNoContent());
        api.getAs(path, READER).andExpect(status().isNotFound());
    }

    @Test // FM-CT-1: tare not negative, capacity greater than 0, amount and unit together, an existing unit
    void invalidValues_areFieldErrors() throws Exception {
        long unit = api.createUnitId();

        assertFieldError(containerType(unique("C"), "-1"), "tareWeight", "POSITIVE_OR_ZERO");
        assertFieldError(containerType(unique("C"), "0.00001"), "tareWeight", "AMOUNT");
        assertFieldError(withCapacity(0, unit), "capacityAmount", "POSITIVE");
        assertFieldError(withCapacity(1, null), "capacityUnitId", ErrorCodes.FIELD_CAPACITY_INCOMPLETE);
        assertFieldError(withCapacity(null, unit), "capacityAmount", ErrorCodes.FIELD_CAPACITY_INCOMPLETE);
        assertFieldError(withCapacity(1, Long.MAX_VALUE), "capacityUnitId", ErrorCodes.FIELD_UNIT_UNKNOWN);
        assertFieldError(containerType(" ", "1"), "name", ErrorCodes.FIELD_REQUIRED);
        Map<String, Object> longNote = containerType(unique("C"), "1");
        longNote.put("note", "n".repeat(501));
        assertFieldError(longNote, "note", "SIZE");
        api.postJson(CONTAINER_TYPES, containerType(unique("Bag "), "0"), WRITER).andExpect(status().isCreated());
    }

    @Test // D11, W08.4: names are unique ignoring case and accents
    void names_areUnique() throws Exception {
        String suffix = unique("");
        api.createContainerType(containerType("Schraubglas " + suffix, "240"));
        long other = api.createContainerType(containerType("Dose " + suffix, "188")).get("id").asLong();

        api.postJson(CONTAINER_TYPES, containerType("SCHRAUBGLÄS " + suffix.toUpperCase(), "1"), WRITER)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCodes.NAME_NOT_UNIQUE))
                .andExpect(jsonPath("$.errors[0].field").value("name"));
        api.putJson(CONTAINER_TYPES + "/" + other, withVersion(containerType("schraubglas " + suffix, "1"), 0), WRITER)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCodes.NAME_NOT_UNIQUE))
                .andExpect(jsonPath("$.errors[0].field").value("name"));
    }

    @Test // M1-B0 (4), D11: two creations of the same name at once: one wins, the other gets the answer of the check
    void parallelCreations_ofTheSameName_createOneContainerType() throws Exception {
        for (int round = 0; round < PARALLEL_ROUNDS; round++) {
            String name = unique("Race ");
            List<JsonNode> results = UnitApi.parallel(2,
                    () -> api.read(api.postJson(CONTAINER_TYPES, containerType(name, "1"), WRITER)));

            assertThat(results).filteredOn(node -> node.has("id")).hasSize(1);
            assertThat(results).filteredOn(node -> !node.has("id")).singleElement().satisfies(lost -> {
                assertThat(lost.path("code").asString()).isEqualTo(ErrorCodes.NAME_NOT_UNIQUE);
                assertThat(lost.at("/errors/0/field").asString()).isEqualTo("name");
            });
        }
    }

    @Test // W08.4: drag to reorder sets the order of all container types at once; new ones come last
    void reorder_setsTheOrderOfAll() throws Exception {
        JsonNode a = api.createContainerType(containerType(unique("A "), "1"));
        JsonNode b = api.createContainerType(containerType(unique("B "), "1"));
        List<JsonNode> all = all();
        List<JsonNode> reordered = new ArrayList<>();
        reordered.add(b);
        all.stream().filter(node -> node.get("id").asLong() != b.get("id").asLong()).forEach(reordered::add);

        JsonNode result = api.read(api.putJson(CONTAINER_TYPES + "/order", order(reordered), WRITER)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(b.get("id").asLong()))
                .andExpect(jsonPath("$.content[0].sortOrder").value(1)));

        List<Long> expected = reordered.stream().map(node -> node.get("id").asLong()).toList();
        assertThat(ids(result)).containsExactlyElementsOf(expected);
        assertThat(ids(api.getJson(CONTAINER_TYPES + "?size=500"))).containsExactlyElementsOf(expected)
                .contains(a.get("id").asLong());
        JsonNode last = api.createContainerType(containerType(unique("C "), "1"));
        assertThat(last.get("sortOrder").asInt()).isEqualTo(all.size() + 1);
    }

    @Test // W08.4: container types created at the same moment can share a position; the id orders them
    void equalPositions_areOrderedById() throws Exception {
        long first = api.createContainerType(containerType(unique("Twin "), "1")).get("id").asLong();
        long second = api.createContainerType(containerType(unique("Twin "), "1")).get("id").asLong();
        transactions.executeWithoutResult(status -> {
            ContainerType later = containerTypeRepository.findById(second).orElseThrow();
            later.setSortOrder(containerTypeRepository.findById(first).orElseThrow().getSortOrder());
        });

        List<Long> order = ids(api.getJson(CONTAINER_TYPES + "?size=500"));
        assertThat(order.indexOf(second)).isEqualTo(order.indexOf(first) + 1);
        assertThat(api.getJson(CONTAINER_TYPES + "/" + second).get("sortOrder").asInt())
                .isEqualTo(api.getJson(CONTAINER_TYPES + "/" + first).get("sortOrder").asInt());
    }

    @Test // W08.4: a list that does not name exactly the current container types is refused, so is a stale version
    void reorder_refusesMismatchesDuplicatesAndStaleVersions() throws Exception {
        api.createContainerType(containerType(unique("A "), "1"));
        List<JsonNode> all = all();
        String path = CONTAINER_TYPES + "/order";

        api.putJson(path, order(all.subList(1, all.size())), WRITER)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCodes.ORDER_MISMATCH));
        List<JsonNode> duplicated = new ArrayList<>(all);
        duplicated.add(all.getFirst());
        api.putJson(path, order(duplicated), WRITER)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("containerTypes"))
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_DUPLICATE));
        Map<String, Object> stale = order(all);
        api.putJson(path, order(all), WRITER).andExpect(status().isOk());
        JsonNode first = all.getFirst();
        // a weight no other test uses: a change that changes nothing would keep the version
        Map<String, Object> rename = containerType(first.get("name").asString(), "1.2345");
        api.putJson(CONTAINER_TYPES + "/" + first.get("id").asLong(), withVersion(rename,
                api.getJson(CONTAINER_TYPES + "/" + first.get("id").asLong()).get("version").asLong()), WRITER)
                .andExpect(status().isOk());
        api.putJson(path, stale, WRITER)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCodes.CONCURRENT_MODIFICATION));
    }

    @Test // FM-CT-1, W08.4: a container type in use is only deactivated; the list shows its use count; filter active
    void usedContainerType_isDeactivatedNotDeleted() throws Exception {
        JsonNode used = api.createContainerType(containerType(unique("Used "), "100"));
        long id = used.get("id").asLong();
        usageCounter.use(id, 12);

        api.getAs(CONTAINER_TYPES + "/" + id, READER).andExpect(jsonPath("$.usageCount").value(12));
        api.deleteAs(CONTAINER_TYPES + "/" + id, 0, WRITER)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCodes.CONTAINER_TYPE_IN_USE));
        Map<String, Object> deactivated = containerType(used.get("name").asString(), "100");
        deactivated.put("active", false);
        api.putJson(CONTAINER_TYPES + "/" + id, withVersion(deactivated, 0), WRITER).andExpect(status().isOk());

        assertThat(ids(api.getJson(CONTAINER_TYPES + "?active=false&size=500"))).contains(id);
        assertThat(ids(api.getJson(CONTAINER_TYPES + "?active=true&size=500"))).doesNotContain(id);
        JsonNode inList = api.getJson(CONTAINER_TYPES + "?active=false&size=500&sort=name");
        inList.get("content").forEach(node -> {
            if (node.get("id").asLong() == id) {
                assertThat(node.get("usageCount").asLong()).isEqualTo(12);
            }
        });
    }

    @Test // Q-NF-2, API-C-6, API-C-3: stale versions are refused, unknown ids are 404
    void optimisticLockingAndUnknownIds() throws Exception {
        JsonNode created = api.createContainerType(containerType(unique("Lock "), "1"));
        String path = CONTAINER_TYPES + "/" + created.get("id").asLong();
        Map<String, Object> body = containerType(created.get("name").asString(), "2");

        api.putJson(path, withVersion(body, 0), WRITER).andExpect(status().isOk());
        api.putJson(path, withVersion(body, 0), WRITER)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCodes.CONCURRENT_MODIFICATION));
        api.deleteAs(path, 0, WRITER).andExpect(status().isConflict());
        api.getAs(CONTAINER_TYPES + "/" + Long.MAX_VALUE, READER).andExpect(status().isNotFound());
        api.deleteAs(CONTAINER_TYPES + "/" + Long.MAX_VALUE, 0, WRITER).andExpect(status().isNotFound());
    }

    @Test // Q-SEC-5: MASTERDATA_READ reads, MASTERDATA_WRITE changes
    void permissions() throws Exception {
        JsonNode created = api.createContainerType(containerType(unique("Perm "), "1"));
        String path = CONTAINER_TYPES + "/" + created.get("id").asLong();
        var withoutRead = TestUsers.withPermissions(Permission.KEYS_WRITE);

        mvc.perform(get(CONTAINER_TYPES).with(withoutRead)).andExpect(status().isForbidden());
        api.getAs(path, READER).andExpect(status().isOk());
        api.postJson(CONTAINER_TYPES, containerType(unique("Perm "), "1"), READER).andExpect(status().isForbidden());
        api.putJson(path, withVersion(containerType(unique("Perm "), "1"), 0), READER)
                .andExpect(status().isForbidden());
        api.putJson(CONTAINER_TYPES + "/order", Map.of("containerTypes", List.of()), READER)
                .andExpect(status().isForbidden());
        api.deleteAs(path, 0, READER).andExpect(status().isForbidden());
    }

    private Map<String, Object> withCapacity(Integer amount, Long unitId) {
        Map<String, Object> body = containerType(unique("Cap "), "1");
        body.put("capacityAmount", amount);
        body.put("capacityUnitId", unitId);
        return body;
    }

    private void assertFieldError(Map<String, Object> body, String field, String code) throws Exception {
        api.postJson(CONTAINER_TYPES, body, WRITER)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value(field))
                .andExpect(jsonPath("$.errors[0].code").value(code));
    }

    /** All container types of the shared database in their order. */
    private List<JsonNode> all() throws Exception {
        List<JsonNode> all = new ArrayList<>();
        api.getJson(CONTAINER_TYPES + "?size=500").get("content").forEach(all::add);
        return all;
    }

    /** The order request for these container types with their current versions. */
    private Map<String, Object> order(List<JsonNode> containerTypes) throws Exception {
        List<Map<String, Object>> entries = new ArrayList<>();
        for (JsonNode node : containerTypes) {
            long id = node.get("id").asLong();
            entries.add(Map.of("id", id, "version",
                    api.getJson(CONTAINER_TYPES + "/" + id).get("version").asLong()));
        }
        return Map.of("containerTypes", entries);
    }
}
