package de.tiktak.grocman.barcode.api;

import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.masterdata.domain.ShippedUnit;
import de.tiktak.grocman.masterdata.domain.UnitService;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.testsupport.TestUsers;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Calls of the barcode lookup for integration tests. */
final class LookupClient {

    static final String PROVIDERS = "/api/v1/barcode-providers";
    static final String LOOKUP = "/api/v1/barcode-lookup/";
    static final String PRODUCTS = "/api/v1/products/";
    static final RequestPostProcessor ADMIN = TestUsers.withPermissions(Permission.SETTINGS_ADMIN);
    static final RequestPostProcessor WRITER = TestUsers.withPermissions(Permission.MASTERDATA_READ,
            Permission.MASTERDATA_WRITE);
    static final RequestPostProcessor READER = TestUsers.withPermissions(Permission.MASTERDATA_READ);

    /** Unlike the mapper of the API it writes {@code null}. */
    private static final JsonMapper WRITES_NULL = JsonMapper.builder().build();

    private final MockMvc mvc;
    private final JsonMapper json;
    private final UnitService units;

    LookupClient(MockMvc mvc, JsonMapper json, UnitService units) {
        this.mvc = mvc;
        this.json = json;
        this.units = units;
    }

    static String unique(String prefix) {
        return prefix + " " + UUID.randomUUID().toString().substring(0, 8);
    }

    /** An EAN-13 with the right check digit that no other test uses. */
    static String newBarcode() {
        String digits = Long.toString(ThreadLocalRandom.current().nextLong(400_000_000_000L, 500_000_000_000L));
        int sum = 0;
        for (int index = 0; index < digits.length(); index++) {
            sum += (digits.charAt(index) - '0') * (index % 2 == 0 ? 1 : 3);
        }
        return digits + (10 - sum % 10) % 10;
    }

    /** Alternating names and values; a {@code null} value is sent as JSON {@code null}. */
    static Map<String, Object> body(Object... namesAndValues) {
        Map<String, Object> body = new LinkedHashMap<>();
        for (int index = 0; index < namesAndValues.length; index += 2) {
            body.put((String) namesAndValues[index], namesAndValues[index + 1]);
        }
        return body;
    }

    static Map<String, Object> with(Map<String, Object> body, Object... namesAndValues) {
        Map<String, Object> copy = new LinkedHashMap<>(body);
        copy.putAll(body(namesAndValues));
        return copy;
    }

    JsonNode get(String path, RequestPostProcessor user, int status) throws Exception {
        return send(MockMvcRequestBuilders.get(path), null, user, status);
    }

    JsonNode post(String path, Object body, RequestPostProcessor user, int status) throws Exception {
        return send(MockMvcRequestBuilders.post(path), body, user,
                status);
    }

    JsonNode put(String path, Object body, RequestPostProcessor user, int status) throws Exception {
        return send(MockMvcRequestBuilders.put(path), body, user, status);
    }

    JsonNode delete(String path, RequestPostProcessor user, int status) throws Exception {
        return send(MockMvcRequestBuilders.delete(path), null, user,
                status);
    }

    private JsonNode send(MockHttpServletRequestBuilder request, Object body, RequestPostProcessor user, int status)
            throws Exception {
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(WRITES_NULL.writeValueAsString(body));
        }
        var response = mvc.perform(request.with(user)).andReturn().getResponse();
        assertThat(response.getStatus()).as(response.getContentAsString()).isEqualTo(status);
        return response.getContentAsString().isEmpty() ? json.missingNode()
                : json.readTree(response.getContentAsString());
    }

    JsonNode lookUp(String barcode) throws Exception {
        return get(LOOKUP + barcode, WRITER, 200);
    }

    /** A product in grams with this barcode. */
    JsonNode product(String name, String barcode) throws Exception {
        return post("/api/v1/products", body("name", name, "stockUnitId",
                units.findShipped(ShippedUnit.GRAM).orElseThrow().id(), "barcodes",
                List.of(body("barcode", barcode))), WRITER, 201);
    }

    /** Field errors as {@code field:CODE}. */
    static List<String> errors(JsonNode problem) {
        List<String> errors = new ArrayList<>();
        problem.path("errors").forEach(error -> {
            assertThat(error.get("message").asString()).isNotBlank().doesNotContain("server.validation");
            errors.add(error.get("field").asString() + ":" + error.get("code").asString());
        });
        return errors;
    }

    /** {@code service:RESULT} or {@code service:FAILURE}, with {@code *} when it came from the cache. */
    static List<String> attempts(JsonNode lookup) {
        List<String> attempts = new ArrayList<>();
        lookup.get("attempts").forEach(attempt -> attempts.add(attempt.get("service").asString() + ":"
                + (attempt.has("failure") ? attempt.get("failure") : attempt.get("result")).asString()
                + (attempt.get("cached").asBoolean() ? "*" : "")));
        return attempts;
    }
}
