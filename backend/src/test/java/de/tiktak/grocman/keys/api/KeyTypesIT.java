package de.tiktak.grocman.keys.api;

import static de.tiktak.grocman.keys.api.KeyApi.KEY_TYPES;
import static de.tiktak.grocman.keys.api.KeyApi.READER;
import static de.tiktak.grocman.keys.api.KeyApi.WRITER;
import static de.tiktak.grocman.keys.api.KeyApi.key;
import static de.tiktak.grocman.keys.api.KeyApi.keyType;
import static de.tiktak.grocman.keys.api.KeyApi.unique;
import static de.tiktak.grocman.keys.api.KeyApi.update;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.keys.domain.KeyType;
import de.tiktak.grocman.keys.domain.ShippedKeyType;
import de.tiktak.grocman.keys.domain.TestKeyUsageCounter;
import de.tiktak.grocman.keys.persistence.BookingKeyRepository;
import de.tiktak.grocman.keys.persistence.KeyTypeRepository;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.TestSession;
import de.tiktak.grocman.testsupport.TestUsers;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Key types through the API (W22.1, W22.3, FM-K-1, FM-K-2, FM-K-4, FM-BK-4, D3). */
@IntegrationTest
@Import(TestKeyUsageCounter.class)
class KeyTypesIT {

    private static final int PARALLEL_REQUESTS = 4;

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JsonMapper json;

    @Autowired
    private TestUsers users;

    @Autowired
    private TestKeyUsageCounter usageCounter;

    @Autowired
    private KeyTypeRepository keyTypes;

    @Autowired
    private BookingKeyRepository keys;

    private KeyApi api;

    @BeforeEach
    void setUp() {
        api = new KeyApi(mvc, json);
    }

    @Test // W22.1, W22.3, FM-K-1: create, read, replace and delete a key type
    void keyType_lifecycle() throws Exception {
        String name = unique("Reason");
        var created = api.postJson(KEY_TYPES, keyType(name, "BOOKING", true), WRITER)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value(name))
                .andExpect(jsonPath("$.usage").value("BOOKING"))
                .andExpect(jsonPath("$.system").value(false))
                .andExpect(jsonPath("$.required").value(true))
                .andExpect(jsonPath("$.bookingTypes").isEmpty())
                .andExpect(jsonPath("$.keyCount").value(0))
                .andExpect(jsonPath("$.version").value(0));
        long id = api.read(created).get("id").asLong();
        created.andExpect(header().string(HttpHeaders.LOCATION, KEY_TYPES + "/" + id));
        api.createKey(id, key(unique("Key"), "#112233", false, true));

        String renamed = unique("Renamed");
        api.putJson(KEY_TYPES + "/" + id, update(keyType(renamed, "BOOKING", false), 0), WRITER)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value(renamed))
                .andExpect(jsonPath("$.required").value(false))
                .andExpect(jsonPath("$.version").value(1));
        api.getAs(KEY_TYPES + "/" + id, READER).andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value(renamed))
                .andExpect(jsonPath("$.keyCount").value(1));

        api.deleteAs(KEY_TYPES + "/" + id, 1, WRITER).andExpect(status().isNoContent());
        api.getAs(KEY_TYPES + "/" + id, READER).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(ErrorCodes.NOT_FOUND));
        assertThat(keys.findByKeyTypeIdOrderBySortOrderAscIdAsc(id)).as("keys deleted with the key type").isEmpty();
    }

    @Test // FM-K-4: the list can be filtered by usage
    void list_filtersByUsage() throws Exception {
        long product = api.createKeyType(keyType(unique("Tags"), "PRODUCT", false)).get("id").asLong();
        long booking = api.createKeyType().get("id").asLong();

        List<Long> productIds = ids(api.getJson(KEY_TYPES + "?usage=PRODUCT&size=500"));
        List<Long> all = ids(api.getJson(KEY_TYPES + "?size=500&sort=name,desc"));

        assertThat(productIds).contains(product).doesNotContain(booking);
        assertThat(all).contains(product, booking);
        api.getAs(KEY_TYPES + "?usage=product", READER).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("usage"));
        api.getAs(KEY_TYPES + "?sort=usage", READER).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_NOT_SORTABLE));
    }

    @Test // FM-K-4: a key type for products has no booking types and is never required
    void productKeyType_refusesBookingTypesAndRequired() throws Exception {
        api.postJson(KEY_TYPES, keyType(unique("Tags"), "PRODUCT", true, "PRODUCE"), WRITER)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("bookingTypes"))
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_NOT_FOR_PRODUCT_KEYS))
                .andExpect(jsonPath("$.errors[1].field").value("required"))
                .andExpect(jsonPath("$.errors[1].code").value(ErrorCodes.FIELD_NOT_FOR_PRODUCT_KEYS));
        JsonNode tags = api.createKeyType(keyType(unique("Tags"), "PRODUCT", false));

        api.putJson(KEY_TYPES + "/" + tags.get("id").asLong(),
                        update(keyType(tags.get("name").asString(), "PRODUCT", true), 0), WRITER)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("required"));
    }

    @Test // W22.3: the usage is fixed after creation; an update naming it is refused
    void update_cannotChangeTheUsage() throws Exception {
        JsonNode type = api.createKeyType();
        Map<String, Object> body = update(keyType(type.get("name").asString(), "PRODUCT", false), 0);
        body.put("usage", "PRODUCT");

        api.putJson(KEY_TYPES + "/" + type.get("id").asLong(), body, WRITER)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("usage"))
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_UNKNOWN_PROPERTY));
    }

    @Test // FM-BK-4, W22.3: a booking type that belongs to another key type is refused on create and update
    void bookingTypeOfAnotherKeyType_isConflict() throws Exception {
        api.postJson(KEY_TYPES, keyType(unique("Spoilage"), "BOOKING", false, "SPOIL"), WRITER)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCodes.BOOKING_TYPE_ALREADY_ASSIGNED));
        JsonNode type = api.createKeyType();

        api.putJson(KEY_TYPES + "/" + type.get("id").asLong(),
                        update(keyType(type.get("name").asString(), "BOOKING", false, "CONSUME"), 0), WRITER)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCodes.BOOKING_TYPE_ALREADY_ASSIGNED));
    }

    @Test // FM-BK-4, W22.3: a free booking type can be assigned, kept and released again by its own key type
    void freeBookingType_canBeAssignedAndReleased() throws Exception {
        JsonNode type = api.createKeyType(keyType(unique("Cooking result"), "BOOKING", false, "PRODUCE"));
        long id = type.get("id").asLong();
        try {
            api.putJson(KEY_TYPES + "/" + id, update(keyType(type.get("name").asString(), "BOOKING", true,
                            "PRODUCE"), 0), WRITER)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.bookingTypes[0]").value("PRODUCE"));
            api.putJson(KEY_TYPES + "/" + id, update(keyType(type.get("name").asString(), "BOOKING", true), 1),
                            WRITER)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.bookingTypes").isEmpty());
            JsonNode other = api.createKeyType(keyType(unique("Other"), "BOOKING", false, "PRODUCE"));
            api.deleteKeyType(other.get("id").asLong());
        } finally {
            api.deleteKeyType(id);
        }
    }

    @Test // FM-BK-4: two requests racing for the same free booking type: exactly one wins, the others get 409
    void parallelAssignmentsOfOneBookingType_onlyOneWins() throws Exception {
        Callable<MockHttpServletResponse> create = () -> api.postJson(KEY_TYPES,
                keyType(unique("Race"), "BOOKING", false, "PRODUCE"), WRITER).andReturn().getResponse();

        List<MockHttpServletResponse> responses = KeyApi.parallel(PARALLEL_REQUESTS, create);

        List<MockHttpServletResponse> created = responses.stream().filter(response -> response.getStatus() == 201)
                .toList();
        try {
            assertThat(created).hasSize(1);
            assertThat(responses).filteredOn(response -> response.getStatus() == 409)
                    .hasSize(PARALLEL_REQUESTS - 1)
                    .allSatisfy(response -> assertThat(json.readTree(response.getContentAsString()).get("code")
                            .asString()).isEqualTo(ErrorCodes.BOOKING_TYPE_ALREADY_ASSIGNED));
        } finally {
            for (MockHttpServletResponse winner : created) {
                api.deleteKeyType(json.readTree(winner.getContentAsString()).get("id").asLong());
            }
        }
    }

    @Test // D11, W22.3: key type names are unique ignoring case and accents
    void nameVariants_areConflicts() throws Exception {
        String suffix = unique("");
        api.createKeyType(keyType("Gäste" + suffix, "BOOKING", false));

        String[] variants = {"gaste" + suffix, "  GÄSTE" + suffix.toUpperCase() + " ", "Gaste" + suffix};
        for (String variant : variants) {
            api.postJson(KEY_TYPES, keyType(variant, "PRODUCT", false), WRITER)
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value(ErrorCodes.NAME_NOT_UNIQUE));
        }
        JsonNode other = api.createKeyType(keyType("Gast" + suffix, "BOOKING", false));
        api.putJson(KEY_TYPES + "/" + other.get("id").asLong(),
                        update(keyType("GÄSTE" + suffix, "BOOKING", false), 0), WRITER)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCodes.NAME_NOT_UNIQUE));
        api.postJson(KEY_TYPES, keyType("  ", "BOOKING", false), WRITER)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("name"))
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_REQUIRED));
        api.postJson(KEY_TYPES, keyType("x".repeat(KeyType.NAME_MAX_LENGTH + 1), "BOOKING", false), WRITER)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_NAME_TOO_LONG));
    }

    @Test // FM-K-2, W22.3: shipped system key types can be renamed but not deleted
    void systemKeyType_cannotBeDeleted() throws Exception {
        KeyType spoilage = keyTypes.findAll().stream()
                .filter(type -> type.getShippedKey().orElse(null) == ShippedKeyType.SPOILAGE_REASON)
                .findFirst().orElseThrow();
        String path = KEY_TYPES + "/" + spoilage.getId();

        api.deleteAs(path, spoilage.getVersion(), WRITER)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value(ErrorCodes.SYSTEM_KEY_TYPE_NOT_DELETABLE));
        api.getAs(path, READER).andExpect(status().isOk()).andExpect(jsonPath("$.system").value(true));
    }

    @Test // FM-K-3: a key type with a used key cannot be deleted; without uses it can
    void keyTypeWithUsedKey_cannotBeDeleted() throws Exception {
        long id = api.createKeyType().get("id").asLong();
        long used = api.createKey(id, key(unique("Used"), "#AABBCC", false, true)).get("id").asLong();
        usageCounter.use(used, 2);

        api.deleteAs(KEY_TYPES + "/" + id, 0, WRITER)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCodes.KEY_TYPE_IN_USE));
        assertThat(keys.findById(used)).isPresent();

        usageCounter.use(used, 0);
        api.deleteKeyType(id);
        assertThat(keys.findById(used)).isEmpty();
    }

    @Test // Q-NF-2, API-C-6: a stale or missing version is refused; If-Match works as well
    void optimisticLocking() throws Exception {
        JsonNode type = api.createKeyType();
        long id = type.get("id").asLong();
        String path = KEY_TYPES + "/" + id;
        Map<String, Object> body = keyType(type.get("name").asString(), "BOOKING", true);

        api.putJson(path, update(body, 0), WRITER).andExpect(status().isOk());
        api.putJson(path, update(body, 0), WRITER)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCodes.CONCURRENT_MODIFICATION));
        Map<String, Object> withoutVersion = update(body, 0);
        withoutVersion.remove("version");
        api.putJson(path, withoutVersion, WRITER)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("version"));
        api.deleteAs(path, 0, WRITER).andExpect(status().isConflict());
        mvc.perform(delete(path).with(WRITER)).andExpect(status().isBadRequest());
        mvc.perform(delete(path).header(HttpHeaders.IF_MATCH, "\"1\"").with(WRITER))
                .andExpect(status().isNoContent());
    }

    @Test // D3, Q-SEC-5: reading needs only a sign-in, writing needs KEYS_WRITE, anonymous requests are 401
    void permissions() throws Exception {
        TestSession plainUser = users.loginWithPermissions();
        JsonNode type = api.createKeyType();
        String path = KEY_TYPES + "/" + type.get("id").asLong();

        mvc.perform(get(KEY_TYPES).with(plainUser)).andExpect(status().isOk());
        mvc.perform(get(path).with(plainUser)).andExpect(status().isOk());
        mvc.perform(get(KeyApi.BOOKING_TYPES).with(plainUser)).andExpect(status().isOk());
        mvc.perform(get(KEY_TYPES).with(users.anonymous())).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(ErrorCodes.UNAUTHENTICATED));

        var otherPermissions = TestUsers.withPermissions(Permission.MASTERDATA_WRITE, Permission.STOCK_BOOK);
        api.postJson(KEY_TYPES, keyType(unique("Denied"), "BOOKING", false), plainUser)
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value(ErrorCodes.FORBIDDEN));
        api.postJson(KEY_TYPES, keyType(unique("Denied"), "BOOKING", false), otherPermissions)
                .andExpect(status().isForbidden());
        api.putJson(path, update(keyType(unique("Denied"), "BOOKING", false), 0), otherPermissions)
                .andExpect(status().isForbidden());
        api.deleteAs(path, 0, otherPermissions).andExpect(status().isForbidden());
        api.getAs(path, READER).andExpect(jsonPath("$.version").value(0));
    }

    @Test // W22.3: unknown key types are 404
    void unknownKeyType_isNotFound() throws Exception {
        String path = KEY_TYPES + "/" + Long.MAX_VALUE;
        api.getAs(path, READER).andExpect(status().isNotFound());
        api.putJson(path, update(keyType(unique("None"), "BOOKING", false), 0), WRITER)
                .andExpect(status().isNotFound());
        api.deleteAs(path, 0, WRITER).andExpect(status().isNotFound());
    }

    private static List<Long> ids(JsonNode page) {
        List<Long> ids = new ArrayList<>();
        page.get("content").forEach(node -> ids.add(node.get("id").asLong()));
        return ids;
    }
}
