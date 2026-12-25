package de.tiktak.grocman.masterdata.api;

import static de.tiktak.grocman.masterdata.api.MasterDataClient.LOCATIONS;
import static de.tiktak.grocman.masterdata.api.MasterDataClient.PRODUCT_GROUPS;
import static de.tiktak.grocman.masterdata.api.MasterDataClient.STORES;
import static de.tiktak.grocman.masterdata.api.MasterDataClient.WRITER;
import static de.tiktak.grocman.masterdata.api.MasterDataClient.body;
import static de.tiktak.grocman.masterdata.api.MasterDataClient.unique;
import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.masterdata.domain.ShippedUnit;
import de.tiktak.grocman.masterdata.domain.UnitService;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.testsupport.TestUsers;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import tools.jackson.databind.JsonNode;

/** Products and the records they refer to, created through the API. */
final class ProductFixtures {

    static final String PRODUCTS = "/api/v1/products";
    static final String CONTAINER_TYPES = "/api/v1/container-types";
    static final String KEY_TYPES = "/api/v1/key-types";
    static final RequestPostProcessor KEY_WRITER = TestUsers.withPermissions(Permission.KEYS_WRITE);

    /** Properties of the answers that no request has. */
    private static final Set<String> READ_ONLY = Set.of("id", "sortOrder", "usageCount", "logoFileId");

    private final MasterDataClient api;
    private final UnitService units;

    ProductFixtures(MasterDataClient api, UnitService units) {
        this.api = api;
        this.units = units;
    }

    long unit(ShippedUnit shipped) {
        return units.findShipped(shipped).orElseThrow().id();
    }

    /** The smallest body of a creation. */
    Map<String, Object> product(String name) {
        return body("name", name, "stockUnitId", unit(ShippedUnit.GRAM));
    }

    /** {@code body} with further properties; {@code null} removes one. */
    static Map<String, Object> with(Map<String, Object> body, Object... namesAndValues) {
        Map<String, Object> copy = new LinkedHashMap<>(body);
        for (int index = 0; index < namesAndValues.length; index += 2) {
            if (namesAndValues[index + 1] == null) {
                copy.remove((String) namesAndValues[index]);
            } else {
                copy.put((String) namesAndValues[index], namesAndValues[index + 1]);
            }
        }
        return copy;
    }

    JsonNode createProduct(Object... namesAndValues) throws Exception {
        return api.create(PRODUCTS, with(product(unique("Product")), namesAndValues));
    }

    /** A complete body for {@code PUT}, with the defaults of a new product and the version. */
    Map<String, Object> update(JsonNode product, Object... namesAndValues) {
        Map<String, Object> body = with(product(product.get("name").asString()), "kind", "FOOD", "active", true,
                "stockTracked", true, "checkStockInRecipes", true, "freezable", true, "openedCountsAsMissing", false,
                "moveOnOpen", false, "dueType", "BEST_BEFORE", "neverExpires", false, "chillMode", "NONE", "keyIds",
                List.of(), "version", product.get("version").asLong());
        return with(body, namesAndValues);
    }

    JsonNode location() throws Exception {
        return api.create(LOCATIONS, body("name", unique("Location"), "type", "NORMAL", "active", true));
    }

    JsonNode store() throws Exception {
        return api.create(STORES, body("name", unique("Store"), "color", "#336699", "active", true));
    }

    JsonNode group() throws Exception {
        return api.create(PRODUCT_GROUPS, body("name", unique("Group"), "active", true));
    }

    JsonNode containerType() throws Exception {
        return api.create(CONTAINER_TYPES, body("name", unique("Tin"), "tareWeight", 250, "active", true));
    }

    void deactivate(String path) throws Exception {
        setActive(path, false);
    }

    /** (De)activates a record of this module, whatever its kind: what was read is sent back as a request. */
    void setActive(String path, boolean active) throws Exception {
        JsonNode record = api.getJson(path);
        Map<String, Object> request = record.has("stockUnit") ? update(record) : new LinkedHashMap<>();
        if (request.isEmpty()) {
            record.properties().stream().filter(property -> property.getValue().isValueNode())
                    .filter(property -> !READ_ONLY.contains(property.getKey()))
                    .forEach(property -> request.put(property.getKey(), property.getValue()));
        }
        request.put("active", active);
        api.expect(api.putJson(path, request, WRITER), 200);
    }

    long keyType(String usage) throws Exception {
        return id(api.expect(api.postJson(KEY_TYPES, body("name", unique("Tags"), "usage", usage, "required", false,
                "bookingTypes", List.of()), KEY_WRITER), 201));
    }

    JsonNode key(long keyTypeId, String name) throws Exception {
        return api.expect(api.postJson(KEY_TYPES + "/" + keyTypeId + "/keys", body("name", name, "color", "#11AA22",
                "isDefault", false, "active", true), KEY_WRITER), 201);
    }

    static long id(JsonNode record) {
        return record.get("id").asLong();
    }

    /** Asserts a 400 whose field errors are exactly {@code expected}, each {@code field:CODE}. */
    void assertViolations(ResultActions result, String... expected) throws Exception {
        assertFieldErrors(api.expect(result, 400), expected);
    }

    /** Asserts a 409 with {@code code} whose field errors are exactly {@code expected}, each {@code field:CODE}. */
    void assertConflict(ResultActions result, String code, String... expected) throws Exception {
        JsonNode problem = api.expect(result, 409);
        assertThat(problem.get("code").asString()).isEqualTo(code);
        assertFieldErrors(problem, expected);
    }

    private static void assertFieldErrors(JsonNode problem, String... expected) {
        List<String> actual = new ArrayList<>();
        problem.get("errors").forEach(error -> actual.add(error.get("field").asString() + ":"
                + error.get("code").asString()));
        assertThat(actual).containsExactlyInAnyOrder(expected);
        problem.get("errors").forEach(error -> assertThat(error.get("message").asString()).isNotBlank());
    }
}
