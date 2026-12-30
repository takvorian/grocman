package de.tiktak.grocman.stock.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;

import de.tiktak.grocman.masterdata.domain.ShippedUnit;
import de.tiktak.grocman.masterdata.domain.UnitService;
import de.tiktak.grocman.security.domain.AuthenticatedUser;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.testsupport.TestUsers;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Calls of the stock API, and the master data stock needs, for integration tests. */
public final class StockClient {

    public static final String PURCHASES = "/api/v1/stock/purchases";
    public static final String ENTRIES = "/api/v1/stock-entries";
    public static final String TRANSACTIONS = "/api/v1/stock-transactions";
    public static final String PRODUCTS = "/api/v1/products";
    public static final RequestPostProcessor MASTER = TestUsers.withPermissions(Permission.MASTERDATA_READ,
            Permission.MASTERDATA_WRITE, Permission.KEYS_WRITE);
    private static final String KEY_HEADER = "Idempotency-Key";
    private static final JsonMapper WITH_NULLS = JsonMapper.builder().build();

    private final MockMvc mvc;
    private final JsonMapper json;
    private final UnitService units;
    private final AuthenticatedUser user;

    public StockClient(MockMvc mvc, JsonMapper json, UnitService units, TestUsers users) {
        this.mvc = mvc;
        this.json = json;
        this.units = units;
        this.user = users.existing(Permission.STOCK_READ, Permission.STOCK_BOOK, Permission.STOCK_REVERSE);
    }

    /** The user of this client; it exists, because the answers of bookings are stored with their user (FM-BK-6). */
    public RequestPostProcessor user() {
        return TestUsers.as(user);
    }

    public long userId() {
        return user.id();
    }

    /** The same user with other permissions. */
    public RequestPostProcessor userWith(Permission... permissions) {
        return TestUsers.as(new AuthenticatedUser(user.id(), user.username(), Set.of(permissions), false));
    }

    public static String unique(String prefix) {
        return prefix + " " + UUID.randomUUID().toString().substring(0, 8);
    }

    public static String newKey() {
        return UUID.randomUUID().toString();
    }

    /** A JSON object from alternating names and values. */
    public static Map<String, Object> body(Object... namesAndValues) {
        Map<String, Object> body = new LinkedHashMap<>();
        for (int index = 0; index < namesAndValues.length; index += 2) {
            body.put((String) namesAndValues[index], namesAndValues[index + 1]);
        }
        return body;
    }

    public static long id(JsonNode record) {
        return record.get("id").asLong();
    }

    public static BigDecimal decimal(JsonNode node) {
        return node.decimalValue();
    }

    // --- requests ----------------------------------------------------------------------------------------------

    private ResultActions send(MockHttpServletRequestBuilder request, Object body, RequestPostProcessor user)
            throws Exception {
        return mvc.perform(request.with(user).contentType(MediaType.APPLICATION_JSON)
                .content(WITH_NULLS.writeValueAsString(body)));
    }

    public ResultActions post(String path, Object body, String key, RequestPostProcessor user) throws Exception {
        MockHttpServletRequestBuilder request = MockMvcRequestBuilders.post(path);
        return send(key == null ? request : request.header(KEY_HEADER, key), body, user);
    }

    public ResultActions patchJson(String path, Object body, RequestPostProcessor user) throws Exception {
        return send(patch(path), body, user);
    }

    /** {@code PATCH} with an {@code Idempotency-Key}, {@code null}: without. */
    public ResultActions patchWithKey(String path, Object body, String key, RequestPostProcessor user)
            throws Exception {
        return send(key == null ? patch(path) : patch(path).header(KEY_HEADER, key), body, user);
    }

    public ResultActions putAs(String path, Object body, RequestPostProcessor user) throws Exception {
        return send(MockMvcRequestBuilders.put(path), body, user);
    }

    public ResultActions getAs(String path, RequestPostProcessor user) throws Exception {
        return mvc.perform(get(path).with(user));
    }

    public ResultActions deleteMaster(String path, JsonNode record) throws Exception {
        return mvc.perform(delete(path + "/" + id(record)).param("version", record.get("version").asString())
                .with(MASTER));
    }

    /** The answer, which must have {@code status}. */
    public JsonNode expect(ResultActions result, int status) throws Exception {
        String content = result.andReturn().getResponse().getContentAsString();
        assertThat(result.andReturn().getResponse().getStatus()).as(content).isEqualTo(status);
        return content.isEmpty() ? json.getNodeFactory().nullNode() : json.readTree(content);
    }

    /** Asserts a 400 whose field errors are exactly {@code expected}, each {@code field:CODE}. */
    public void assertViolations(ResultActions result, String... expected) throws Exception {
        List<String> actual = new ArrayList<>();
        expect(result, 400).get("errors").forEach(error -> {
            actual.add(error.get("field").asString() + ":" + error.get("code").asString());
            assertThat(error.get("message").asString()).isNotBlank();
        });
        assertThat(actual).containsExactlyInAnyOrder(expected);
    }

    public JsonNode assertProblem(ResultActions result, int status, String code) throws Exception {
        JsonNode problem = expect(result, status);
        assertThat(problem.get("code").asString()).isEqualTo(code);
        assertThat(problem.get("detail").asString()).isNotBlank().isNotEqualTo("server.error." + code);
        return problem;
    }

    // --- stock -------------------------------------------------------------------------------------------------

    /** Books one line and returns the answer. */
    public JsonNode purchase(Object... line) throws Exception {
        return purchaseLines(List.of(body(line)));
    }

    public JsonNode purchaseLines(List<Map<String, Object>> lines) throws Exception {
        return expect(post(PURCHASES, body("lines", lines), newKey(), user()), 200);
    }

    /** The entry a purchase of {@code amount} g creates. */
    public JsonNode entryOf(JsonNode product, Object amount, Object price) throws Exception {
        return purchase("productId", id(product), "amount", amount, "unit", "g", "price", price).get("entries")
                .get(0);
    }

    public JsonNode preview(Map<String, Object> request) throws Exception {
        return expect(post(PURCHASES + "?preview=true", request, null, user()), 200);
    }

    public ResultActions reverse(long transactionId) throws Exception {
        return post(TRANSACTIONS + "/" + transactionId + "/reversal", body(), newKey(), user());
    }

    public JsonNode entry(long id) throws Exception {
        return expect(getAs(ENTRIES + "/" + id, user()), 200);
    }

    public JsonNode transaction(long id) throws Exception {
        return expect(getAs(TRANSACTIONS + "/" + id, user()), 200);
    }

    // --- master data ---------------------------------------------------------------------------------------------

    public JsonNode createMaster(String path, Object... namesAndValues) throws Exception {
        return expect(post(path, body(namesAndValues), null, MASTER), 201);
    }

    public JsonNode master(String path) throws Exception {
        return expect(getAs(path, MASTER), 200);
    }

    public JsonNode patchMaster(String path, Map<String, Object> request) throws Exception {
        return expect(patchJson(path, request, MASTER), 200);
    }

    /** Replaces a master record by itself with other values. */
    public JsonNode putMaster(String path, Map<String, Object> request) throws Exception {
        return expect(send(MockMvcRequestBuilders.put(path), request,
                MASTER), 200);
    }

    public long unit(ShippedUnit shipped) {
        return units.findShipped(shipped).orElseThrow().id();
    }

    public JsonNode location() throws Exception {
        return createMaster("/api/v1/locations", "name", unique("Location"), "type", "NORMAL", "active", true);
    }

    public JsonNode store() throws Exception {
        return createMaster("/api/v1/stores", "name", unique("Store"), "color", "#336699", "active", true);
    }

    public JsonNode containerType(int tareWeight) throws Exception {
        return createMaster("/api/v1/container-types", "name", unique("Tin"), "tareWeight", tareWeight, "active",
                true);
    }

    public JsonNode state() throws Exception {
        return createMaster("/api/v1/states", "name", unique("State"), "color", "#AA3300", "active", true);
    }

    /** A product in grams with a default location of its own; {@code null} values are left out. */
    public JsonNode product(Object... namesAndValues) throws Exception {
        Map<String, Object> product = body("name", unique("Product"), "stockUnitId", unit(ShippedUnit.GRAM));
        product.putAll(body(namesAndValues));
        if (!product.containsKey("defaultLocationId")) {
            product.put("defaultLocationId", id(location()));
        }
        product.values().removeIf(Objects::isNull);
        return expect(post(PRODUCTS, product, null, MASTER), 201);
    }

    /** A barcode whose package of one {@code purchase unit} holds {@code grams}. */
    public JsonNode barcode(JsonNode product, int grams) throws Exception {
        return createMaster(PRODUCTS + "/" + id(product) + "/barcodes", "barcode", "S-" + UUID.randomUUID(),
                "amount", grams, "unitId", unit(ShippedUnit.GRAM));
    }

    /** A unit of kind PACKAGE without any conversion. */
    public JsonNode packageUnit() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        return createMaster("/api/v1/units", "name", "Pack " + suffix, "namePlural", "Packs " + suffix,
                "abbreviation", "p" + suffix, "kind", "PACKAGE", "decimals", 2, "active", true);
    }

    /** Imports a CSV file of products. */
    public ResultActions importProducts(boolean dryRun, String... lines) throws Exception {
        return mvc.perform(MockMvcRequestBuilders.multipart(PRODUCTS + "/import").file(new MockMultipartFile("file",
                        "products.csv", "text/csv", String.join("\r\n", lines).getBytes(StandardCharsets.UTF_8)))
                .param("dryRun", Boolean.toString(dryRun)).with(MASTER));
    }
}
