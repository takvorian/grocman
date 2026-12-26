package de.tiktak.grocman.label.api;

import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.masterdata.domain.ShippedUnit;
import de.tiktak.grocman.masterdata.domain.UnitService;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.testsupport.TestUsers;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Calls of the label endpoints, and the products and formats the tests need. */
final class LabelTestClient {

    static final String FORMATS = "/api/v1/label-formats";
    static final String LABELS = "/api/v1/labels";
    static final String PRODUCTS = "/api/v1/products";
    static final RequestPostProcessor READER = TestUsers.withPermissions(Permission.MASTERDATA_READ);
    static final RequestPostProcessor WRITER = TestUsers.withPermissions(Permission.MASTERDATA_READ,
            Permission.MASTERDATA_WRITE);

    private final MockMvc mvc;
    private final JsonMapper json;
    private final UnitService units;

    LabelTestClient(MockMvc mvc, JsonMapper json, UnitService units) {
        this.mvc = mvc;
        this.json = json;
        this.units = units;
    }

    static String unique(String prefix) {
        return prefix + " " + UUID.randomUUID();
    }

    static Map<String, Object> body(Object... namesAndValues) {
        return with(Map.of(), namesAndValues);
    }

    /** {@code body} with further or other properties. */
    static Map<String, Object> with(Map<String, Object> body, Object... namesAndValues) {
        Map<String, Object> copy = new LinkedHashMap<>(body);
        for (int index = 0; index < namesAndValues.length; index += 2) {
            copy.put((String) namesAndValues[index], namesAndValues[index + 1]);
        }
        return copy;
    }

    MockHttpServletResponse get(String path, RequestPostProcessor user) throws Exception {
        return perform(MockMvcRequestBuilders.get(path), user);
    }

    MockHttpServletResponse post(String path, Object body, RequestPostProcessor user) throws Exception {
        return send(MockMvcRequestBuilders.post(path), body, user);
    }

    MockHttpServletResponse put(String path, Object body, RequestPostProcessor user) throws Exception {
        return send(MockMvcRequestBuilders.put(path), body, user);
    }

    MockHttpServletResponse delete(String path, RequestPostProcessor user) throws Exception {
        return perform(MockMvcRequestBuilders.delete(path), user);
    }

    private MockHttpServletResponse send(MockHttpServletRequestBuilder request, Object body,
            RequestPostProcessor user) throws Exception {
        return perform(request.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)), user);
    }

    private MockHttpServletResponse perform(MockHttpServletRequestBuilder request, RequestPostProcessor user)
            throws Exception {
        return mvc.perform(request.with(user)).andReturn().getResponse();
    }

    JsonNode expect(MockHttpServletResponse response, int status) throws Exception {
        String content = response.getContentAsString(StandardCharsets.UTF_8);
        assertThat(response.getStatus()).as(content).isEqualTo(status);
        return json.readTree(content);
    }

    /** Asserts an error answer with {@code code} and a text. */
    void expectProblem(MockHttpServletResponse response, int status, String code) throws Exception {
        JsonNode problem = expect(response, status);
        assertThat(problem.get("code").asString()).isEqualTo(code);
        assertThat(problem.get("detail").asString()).isNotBlank();
    }

    /** Asserts a 400 whose field errors are exactly {@code expected}, each {@code field:CODE}. */
    void expectViolations(MockHttpServletResponse response, String... expected) throws Exception {
        List<String> actual = new ArrayList<>();
        expect(response, 400).get("errors").forEach(error -> {
            assertThat(error.get("message").asString()).isNotBlank();
            actual.add(error.get("field").asString() + ":" + error.get("code").asString());
        });
        assertThat(actual).containsExactlyInAnyOrder(expected);
    }

    JsonNode product(Object... namesAndValues) throws Exception {
        long gram = units.findShipped(ShippedUnit.GRAM).orElseThrow().id();
        return expect(post(PRODUCTS, with(body("name", unique("Product"), "stockUnitId", gram), namesAndValues),
                WRITER), 201);
    }

    void deleteProduct(JsonNode product) throws Exception {
        assertThat(delete(PRODUCTS + "/" + id(product) + "?version=" + product.get("version").asLong(), WRITER)
                .getStatus()).isEqualTo(204);
    }

    /** 24 labels of 70 × 37 mm with two lines of text below the code. */
    static Map<String, Object> format() {
        return body("name", unique("Format"), "pageWidth", 210, "pageHeight", 297, "marginTop", 0.5, "marginLeft", 0,
                "columns", 3, "rows", 8, "labelWidth", 70, "labelHeight", 37, "gapHorizontal", 0, "gapVertical", 0,
                "qrSize", 20, "textLines", 2, "fontSize", 7, "layout", "TEXT_BELOW", "showBorder", false, "active",
                true);
    }

    JsonNode createFormat(Object... namesAndValues) throws Exception {
        return expect(post(FORMATS, with(format(), namesAndValues), WRITER), 201);
    }

    static Map<String, Object> item(JsonNode product, int copies) {
        return body("productId", id(product), "copies", copies);
    }

    static long id(JsonNode record) {
        return record.get("id").asLong();
    }

    /** A step of a race, which must not throw checked exceptions. */
    static void run(ThrowingCallable step) {
        try {
            step.call();
        } catch (RuntimeException | Error failed) {
            throw failed;
        } catch (Throwable failed) {
            throw new AssertionError(failed);
        }
    }
}
