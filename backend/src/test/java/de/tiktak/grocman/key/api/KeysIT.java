package de.tiktak.grocman.key.api;

import static de.tiktak.grocman.key.api.KeyApi.READER;
import static de.tiktak.grocman.key.api.KeyApi.WRITER;
import static de.tiktak.grocman.key.api.KeyApi.key;
import static de.tiktak.grocman.key.api.KeyApi.keysOf;
import static de.tiktak.grocman.key.api.KeyApi.unique;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.key.domain.TestKeyUsageCounter;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.TestSession;
import de.tiktak.grocman.testsupport.TestUsers;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Keys of a key type through the API (W22.2, W22.4, FM-K-1, FM-K-3, D3). */
@IntegrationTest
@Import(TestKeyUsageCounter.class)
class KeysIT {

    private static final int PARALLEL_REQUESTS = 6;

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JsonMapper json;

    @Autowired
    private TestUsers users;

    @Autowired
    private TestKeyUsageCounter usageCounter;

    private KeyApi api;
    private long typeId;

    @BeforeEach
    void setUp() throws Exception {
        api = new KeyApi(mvc, json);
        typeId = api.createKeyType().get("id").asLong();
    }

    @Test // W22.2, FM-K-1: a key has name, colour (stored in upper case), position, default and active flag
    void key_lifecycle() throws Exception {
        String name = unique("Mould");
        var created = api.postJson(keysOf(typeId), key(name, "#6b8e23", false, true), WRITER)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value(name))
                .andExpect(jsonPath("$.color").value("#6B8E23"))
                .andExpect(jsonPath("$.sortOrder").value(1))
                .andExpect(jsonPath("$.isDefault").value(false))
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.usageCount").value(0))
                .andExpect(jsonPath("$.keyType.id").value(typeId))
                .andExpect(jsonPath("$.version").value(0));
        long id = api.read(created).get("id").asLong();
        String path = keysOf(typeId) + "/" + id;
        created.andExpect(header().string(HttpHeaders.LOCATION, path));

        String renamed = unique("Mold");
        api.putJson(path, withVersion(key(renamed, "#a1b2c3", true, true), 0), WRITER)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value(renamed))
                .andExpect(jsonPath("$.color").value("#A1B2C3"))
                .andExpect(jsonPath("$.isDefault").value(true))
                .andExpect(jsonPath("$.version").value(1));
        api.getAs(path, READER).andExpect(status().isOk()).andExpect(jsonPath("$.name").value(renamed));

        api.deleteAs(path, 1, WRITER).andExpect(status().isNoContent());
        api.getAs(path, READER).andExpect(status().isNotFound());
    }

    @Test // W22.2: colours are #RRGGBB only: no names, no short form, no alpha
    void invalidColors_areFieldErrors() throws Exception {
        for (String color : new String[] {"red", "#FFF", "#GGGGGG", "#11223344", "123456", "#12345", " #123456"}) {
            api.postJson(keysOf(typeId), key(unique("Color"), color, false, true), WRITER)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors[0].field").value("color"))
                    .andExpect(jsonPath("$.errors[0].code").value("PATTERN"));
        }
        Map<String, Object> withoutColor = key(unique("Color"), "#123456", false, true);
        withoutColor.remove("color");
        api.postJson(keysOf(typeId), withoutColor, WRITER).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("color"));
    }

    @Test // D11, W22.2: key names are unique within the key type ignoring case and accents
    void nameVariants_areConflictsWithinTheKeyType() throws Exception {
        String suffix = unique("");
        api.createKey(typeId, key("Schwund" + suffix, "#000000", false, true));
        long other = api.createKey(typeId, key("Fund" + suffix, "#000000", false, true)).get("id").asLong();

        for (String variant : new String[] {"schwund" + suffix, " SCHWÜND" + suffix.toUpperCase() + " "}) {
            api.postJson(keysOf(typeId), key(variant, "#000000", false, true), WRITER)
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value(ErrorCodes.NAME_NOT_UNIQUE))
                    .andExpect(jsonPath("$.errors[0].field").value("name")) // M1-B0 (4)
                    .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_NAME_NOT_UNIQUE));
        }
        api.putJson(keysOf(typeId) + "/" + other, withVersion(key("SCHWUND" + suffix, "#000000", false, true), 0),
                        WRITER)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCodes.NAME_NOT_UNIQUE))
                .andExpect(jsonPath("$.errors[0].field").value("name")) // M1-B0 (4)
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_NAME_NOT_UNIQUE));
        long otherType = api.createKeyType().get("id").asLong();
        api.createKey(otherType, key("schwund" + suffix, "#000000", false, true));
        api.postJson(keysOf(typeId), key("\u200Bx", "#000000", false, true), WRITER)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_NAME_INVALID_CHARACTER));
    }

    @Test // FM-K-3: a new default replaces the previous one: at most one default per key type
    void newDefault_replacesThePreviousOne() throws Exception {
        long first = api.createKey(typeId, key(unique("First"), "#111111", true, true)).get("id").asLong();
        long second = api.createKey(typeId, key(unique("Second"), "#222222", true, true)).get("id").asLong();
        assertThat(defaults()).containsExactly(second);

        JsonNode firstKey = api.getJson(keysOf(typeId) + "/" + first);
        api.putJson(keysOf(typeId) + "/" + first, withVersion(key(firstKey.get("name").asString(), "#111111", true,
                        true), firstKey.get("version").asLong()), WRITER)
                .andExpect(status().isOk());
        assertThat(defaults()).containsExactly(first);
    }

    @Test // FM-K-3: parallel requests setting different defaults leave exactly one default
    void parallelDefaults_leaveExactlyOneDefault() throws Exception {
        List<JsonNode> created = new java.util.ArrayList<>();
        for (int index = 0; index < PARALLEL_REQUESTS; index++) {
            created.add(api.createKey(typeId, key(unique("Key"), "#333333", false, true)));
        }
        java.util.concurrent.atomic.AtomicInteger next = new java.util.concurrent.atomic.AtomicInteger();
        Callable<Integer> setDefault = () -> {
            JsonNode target = created.get(next.getAndIncrement());
            return api.putJson(keysOf(typeId) + "/" + target.get("id").asLong(), withVersion(
                    key(target.get("name").asString(), "#333333", true, true), target.get("version").asLong()),
                    WRITER).andReturn().getResponse().getStatus();
        };

        List<Integer> statuses = KeyApi.parallel(PARALLEL_REQUESTS, setDefault);

        assertThat(statuses).allMatch(status -> status == 200 || status == 409).contains(200);
        assertThat(defaults()).hasSize(1);
    }

    @Test // FM-K-3: parallel creations of default keys leave exactly one default
    void parallelDefaultCreations_leaveExactlyOneDefault() throws Exception {
        Callable<Integer> create = () -> api.postJson(keysOf(typeId), key(unique("Default"), "#444444", true, true),
                WRITER).andReturn().getResponse().getStatus();

        List<Integer> statuses = KeyApi.parallel(PARALLEL_REQUESTS, create);

        assertThat(statuses).allMatch(status -> status == 201 || status == 409).contains(201);
        assertThat(defaults()).hasSize(1);
    }

    @Test // FM-K-3: an inactive key cannot be the default; deactivating the default needs isDefault=false
    void inactiveKey_cannotBeTheDefault() throws Exception {
        api.postJson(keysOf(typeId), key(unique("Inactive"), "#555555", true, false), WRITER)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("isDefault"))
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_DEFAULT_KEY_INACTIVE));
        JsonNode standard = api.createKey(typeId, key(unique("Default"), "#555555", true, true));
        String path = keysOf(typeId) + "/" + standard.get("id").asLong();
        String name = standard.get("name").asString();

        api.putJson(path, withVersion(key(name, "#555555", true, false), 0), WRITER)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_DEFAULT_KEY_INACTIVE));
        api.putJson(path, withVersion(key(name, "#555555", false, false), 0), WRITER)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false))
                .andExpect(jsonPath("$.isDefault").value(false));
        assertThat(defaults()).isEmpty();
    }

    @Test // FM-K-3, W22.2: a key in use is only deactivated, never deleted; the list shows its use count
    void usedKey_isDeactivatedNotDeleted() throws Exception {
        JsonNode used = api.createKey(typeId, key(unique("Used"), "#666666", false, true));
        long id = used.get("id").asLong();
        String path = keysOf(typeId) + "/" + id;
        usageCounter.use(id, 14);

        api.getAs(keysOf(typeId), READER).andExpect(jsonPath("$.content[0].usageCount").value(14));
        api.deleteAs(path, 0, WRITER)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCodes.KEY_IN_USE));
        api.putJson(path, withVersion(key(used.get("name").asString(), "#666666", false, false), 0), WRITER)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false))
                .andExpect(jsonPath("$.usageCount").value(14));
        api.getAs(path, READER).andExpect(status().isOk());
    }

    @Test // H3, FM-BK-4: the last active key of a required key type can be neither deactivated nor deleted
    void lastActiveKeyOfRequiredType_staysActive() throws Exception {
        JsonNode first = api.createKey(typeId, key(unique("First"), "#010101", false, true));
        JsonNode second = api.createKey(typeId, key(unique("Second"), "#020202", false, true));
        JsonNode type = api.getJson(KeyApi.KEY_TYPES + "/" + typeId);
        api.putJson(KeyApi.KEY_TYPES + "/" + typeId, KeyApi.update(KeyApi.keyType(type.get("name").asString(),
                "BOOKING", true), type.get("version").asLong()), WRITER).andExpect(status().isOk());
        String firstPath = keysOf(typeId) + "/" + first.get("id").asLong();
        String secondPath = keysOf(typeId) + "/" + second.get("id").asLong();

        api.putJson(firstPath, withVersion(key(first.get("name").asString(), "#010101", false, false), 0), WRITER)
                .andExpect(status().isOk());
        api.putJson(secondPath, withVersion(key(second.get("name").asString(), "#020202", false, false), 0), WRITER)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value(ErrorCodes.LAST_ACTIVE_KEY_OF_REQUIRED_TYPE));
        api.deleteAs(secondPath, 0, WRITER)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value(ErrorCodes.LAST_ACTIVE_KEY_OF_REQUIRED_TYPE));
        api.deleteAs(firstPath, 1, WRITER).andExpect(status().isNoContent());
        assertThat(api.keys(typeId)).extracting(node -> node.get("active").asBoolean()).containsExactly(true);
    }

    @Test // W22.2: drag to reorder sets the order of all keys at once; the list follows it
    void reorder_setsTheOrderOfAllKeys() throws Exception {
        JsonNode a = api.createKey(typeId, key("A " + unique(""), "#000001", false, true));
        JsonNode b = api.createKey(typeId, key("B " + unique(""), "#000002", false, true));
        JsonNode c = api.createKey(typeId, key("C " + unique(""), "#000003", false, true));

        api.putJson(keysOf(typeId) + "/order", order(c, a, b), WRITER)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(c.get("id").asLong()))
                .andExpect(jsonPath("$.content[0].sortOrder").value(1))
                .andExpect(jsonPath("$.content[2].id").value(b.get("id").asLong()))
                .andExpect(jsonPath("$.totalElements").value(3));

        assertThat(api.keys(typeId)).extracting(node -> node.get("id").asLong())
                .containsExactly(c.get("id").asLong(), a.get("id").asLong(), b.get("id").asLong());
        assertThat(ids(api.getJson(keysOf(typeId) + "?sort=name"))).containsExactly(a.get("id").asLong(),
                b.get("id").asLong(), c.get("id").asLong());
        JsonNode d = api.createKey(typeId, key("D " + unique(""), "#000004", false, true));
        assertThat(d.get("sortOrder").asInt()).isEqualTo(4);
    }

    @Test // W22.2: a list that does not name exactly the current keys is refused, so is a stale version
    void reorder_refusesMismatchesAndStaleVersions() throws Exception {
        JsonNode a = api.createKey(typeId, key(unique("A"), "#000001", false, true));
        JsonNode b = api.createKey(typeId, key(unique("B"), "#000002", false, true));
        JsonNode foreign = api.createKey(api.createKeyType().get("id").asLong(), key(unique("F"), "#000003", false,
                true));
        String path = keysOf(typeId) + "/order";

        for (Map<String, Object> mismatch : List.of(order(a), order(a, b, foreign))) {
            api.putJson(path, mismatch, WRITER)
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value(ErrorCodes.KEY_ORDER_MISMATCH));
        }
        for (Map<String, Object> duplicate : List.of(order(a, a), order(a, a, b))) { // H4: like bookingTypes
            api.putJson(path, duplicate, WRITER)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors[0].field").value("keys"))
                    .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_DUPLICATE));
        }
        Map<String, Object> stale = order(a, b);
        api.putJson(path, order(b, a), WRITER).andExpect(status().isOk());
        api.putJson(path, stale, WRITER)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCodes.CONCURRENT_MODIFICATION));
        api.putJson(path, Map.of("keys", List.of(Map.of("id", a.get("id").asLong()))), WRITER)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("keys[0].version"));
        assertThat(api.keys(typeId)).extracting(node -> node.get("id").asLong())
                .containsExactly(b.get("id").asLong(), a.get("id").asLong());
    }

    @Test // Q-NF-2, API-C-6: stale versions are refused
    void optimisticLocking() throws Exception {
        JsonNode created = api.createKey(typeId, key(unique("Key"), "#777777", false, true));
        String path = keysOf(typeId) + "/" + created.get("id").asLong();
        Map<String, Object> body = key(created.get("name").asString(), "#787878", false, true);

        api.putJson(path, withVersion(body, 0), WRITER).andExpect(status().isOk());
        api.putJson(path, withVersion(body, 0), WRITER)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCodes.CONCURRENT_MODIFICATION));
        api.deleteAs(path, 0, WRITER).andExpect(status().isConflict());
    }

    @Test // W22.2: a key is only reachable through its own key type; unknown ids are 404
    void keyOfAnotherKeyType_isNotFound() throws Exception {
        long otherType = api.createKeyType().get("id").asLong();
        JsonNode created = api.createKey(typeId, key(unique("Key"), "#888888", false, true));
        String wrongPath = keysOf(otherType) + "/" + created.get("id").asLong();

        api.getAs(wrongPath, READER).andExpect(status().isNotFound());
        api.putJson(wrongPath, withVersion(key(unique("Key"), "#888888", false, true), 0), WRITER)
                .andExpect(status().isNotFound());
        api.deleteAs(wrongPath, 0, WRITER).andExpect(status().isNotFound());
        api.getAs(keysOf(Long.MAX_VALUE), READER).andExpect(status().isNotFound());
        api.postJson(keysOf(Long.MAX_VALUE), key(unique("Key"), "#888888", false, true), WRITER)
                .andExpect(status().isNotFound());
        api.putJson(keysOf(Long.MAX_VALUE) + "/order", Map.of("keys", List.of()), WRITER)
                .andExpect(status().isNotFound());
    }

    @Test // D3, Q-SEC-5: every signed-in user reads keys, only KEYS_WRITE changes them
    void permissions() throws Exception {
        TestSession plainUser = users.loginWithPermissions();
        JsonNode created = api.createKey(typeId, key(unique("Key"), "#999999", false, true));
        String path = keysOf(typeId) + "/" + created.get("id").asLong();
        var otherPermissions = TestUsers.withPermissions(Permission.MASTERDATA_WRITE);

        mvc.perform(get(keysOf(typeId)).with(plainUser)).andExpect(status().isOk());
        mvc.perform(get(path).with(plainUser)).andExpect(status().isOk());
        mvc.perform(get(path).with(users.anonymous())).andExpect(status().isUnauthorized());
        api.postJson(keysOf(typeId), key(unique("Denied"), "#999999", false, true), plainUser)
                .andExpect(status().isForbidden());
        api.putJson(path, withVersion(key(unique("Denied"), "#999999", false, true), 0), otherPermissions)
                .andExpect(status().isForbidden());
        api.putJson(keysOf(typeId) + "/order", order(created), otherPermissions).andExpect(status().isForbidden());
        api.deleteAs(path, 0, otherPermissions).andExpect(status().isForbidden());
        api.getAs(path, READER).andExpect(jsonPath("$.version").value(0));
    }

    private List<Long> defaults() throws Exception {
        return api.keys(typeId).stream().filter(node -> node.get("isDefault").asBoolean())
                .map(node -> node.get("id").asLong()).toList();
    }

    private static Map<String, Object> withVersion(Map<String, Object> body, long version) {
        Map<String, Object> result = new java.util.LinkedHashMap<>(body);
        result.put("version", version);
        return result;
    }

    /** The order request for these keys with the versions they had when read. */
    private Map<String, Object> order(JsonNode... keys) throws Exception {
        List<Map<String, Object>> entries = new java.util.ArrayList<>();
        for (JsonNode key : keys) {
            long id = key.get("id").asLong();
            JsonNode current = api.getJson(keysOf(key.get("keyType").get("id").asLong()) + "/" + id);
            entries.add(Map.of("id", id, "version", current.get("version").asLong()));
        }
        return Map.of("keys", entries);
    }

    private static List<Long> ids(JsonNode page) {
        List<Long> ids = new java.util.ArrayList<>();
        page.get("content").forEach(node -> ids.add(node.get("id").asLong()));
        return ids;
    }
}
