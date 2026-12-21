package de.tiktak.grocman.masterdata.api;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.testsupport.TestUsers;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.IntStream;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Calls of the units, conversions and container types API for integration tests. */
final class UnitApi {

    static final String UNITS = "/api/v1/units";
    static final String CONVERSIONS = "/api/v1/unit-conversions";
    static final String RESOLVE = CONVERSIONS + "/resolve";
    static final String CONTAINER_TYPES = "/api/v1/container-types";
    static final RequestPostProcessor WRITER = TestUsers.withPermissions(Permission.MASTERDATA_READ,
            Permission.MASTERDATA_WRITE);
    static final RequestPostProcessor READER = TestUsers.withPermissions(Permission.MASTERDATA_READ);

    private final MockMvc mvc;
    private final JsonMapper json;

    UnitApi(MockMvc mvc, JsonMapper json) {
        this.mvc = mvc;
        // decimals as BigDecimal, so that tests see the scale the server sends
        this.json = json.rebuild().enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS).build();
    }

    /** A value no other test uses; short enough for an abbreviation (20 characters). */
    static String unique(String prefix) {
        return prefix + UUID.randomUUID().toString().substring(0, 8);
    }

    static Map<String, Object> unit(String name, String abbreviation) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("name", name);
        body.put("namePlural", name + "s");
        body.put("abbreviation", abbreviation);
        body.put("kind", "WEIGHT");
        body.put("decimals", 2);
        body.put("active", true);
        return body;
    }

    static Map<String, Object> conversion(long fromUnitId, long toUnitId, String factor) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("fromUnitId", fromUnitId);
        body.put("toUnitId", toUnitId);
        body.put("factor", new BigDecimal(factor));
        return body;
    }

    static Map<String, Object> containerType(String name, String tareWeight) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("name", name);
        body.put("tareWeight", new BigDecimal(tareWeight));
        body.put("active", true);
        return body;
    }

    static Map<String, Object> withVersion(Map<String, Object> body, long version) {
        Map<String, Object> result = new LinkedHashMap<>(body);
        result.put("version", version);
        return result;
    }

    ResultActions postJson(String path, Object body, RequestPostProcessor user) throws Exception {
        return mvc.perform(post(path).with(user).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(body)));
    }

    ResultActions putJson(String path, Object body, RequestPostProcessor user) throws Exception {
        return mvc.perform(put(path).with(user).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(body)));
    }

    ResultActions getAs(String path, RequestPostProcessor user) throws Exception {
        return mvc.perform(get(path).with(user));
    }

    ResultActions deleteAs(String path, long version, RequestPostProcessor user) throws Exception {
        return mvc.perform(delete(path).param("version", Long.toString(version)).with(user));
    }

    ResultActions resolve(String amount, long from, long to) throws Exception {
        return mvc.perform(get(RESOLVE).param("amount", amount).param("from", Long.toString(from))
                .param("to", Long.toString(to)).with(READER));
    }

    JsonNode read(ResultActions result) throws Exception {
        return json.readTree(result.andReturn().getResponse().getContentAsString());
    }

    /** Creates a unit with a unique name and abbreviation; returns the response. */
    JsonNode createUnit() throws Exception {
        String suffix = unique("");
        return createUnit(unit("Unit " + suffix, "u" + suffix));
    }

    JsonNode createUnit(Map<String, Object> body) throws Exception {
        return expect(postJson(UNITS, body, WRITER), HttpStatus.CREATED);
    }

    long createUnitId() throws Exception {
        return createUnit().get("id").asLong();
    }

    JsonNode createConversion(long from, long to, String factor) throws Exception {
        return expect(postJson(CONVERSIONS, conversion(from, to, factor), WRITER), HttpStatus.CREATED);
    }

    JsonNode createContainerType(Map<String, Object> body) throws Exception {
        return expect(postJson(CONTAINER_TYPES, body, WRITER), HttpStatus.CREATED);
    }

    JsonNode getJson(String path) throws Exception {
        return expect(getAs(path, READER), HttpStatus.OK);
    }

    /** The ids of a page's content, in order. */
    static List<Long> ids(JsonNode page) {
        List<Long> ids = new ArrayList<>();
        page.get("content").forEach(node -> ids.add(node.get("id").asLong()));
        return ids;
    }

    /** Runs {@code request} {@code count} times at once and returns the results in submission order. */
    static <T> List<T> parallel(int count, Callable<T> request) throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        List<T> results = new ArrayList<>();
        try (ExecutorService executor = Executors.newFixedThreadPool(count)) {
            List<Future<T>> futures = IntStream.range(0, count).mapToObj(index -> executor.submit(() -> {
                start.await();
                return request.call();
            })).toList();
            start.countDown();
            for (Future<T> future : futures) {
                results.add(future.get());
            }
        }
        return results;
    }

    private JsonNode expect(ResultActions result, HttpStatus status) throws Exception {
        int actual = result.andReturn().getResponse().getStatus();
        String content = result.andReturn().getResponse().getContentAsString();
        if (actual != status.value()) {
            throw new IllegalStateException("Expected " + status + " but got " + actual + ": " + content);
        }
        return content.isEmpty() ? json.getNodeFactory().nullNode() : json.readTree(content);
    }
}
