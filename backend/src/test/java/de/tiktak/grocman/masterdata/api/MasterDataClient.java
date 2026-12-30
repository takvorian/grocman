package de.tiktak.grocman.masterdata.api;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.testsupport.TestUsers;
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
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Calls of the master data API for integration tests (Q-SEC-5: MASTERDATA_READ / MASTERDATA_WRITE). */
final class MasterDataClient {

    static final String LOCATIONS = "/api/v1/locations";
    static final String STORES = "/api/v1/stores";
    static final String PRODUCT_GROUPS = "/api/v1/product-groups";
    static final String GROUP_ORDER = PRODUCT_GROUPS + "/order";
    static final String STATES = "/api/v1/states";
    static final String ACTIONS = "/api/v1/actions";
    static final RequestPostProcessor WRITER = TestUsers.withPermissions(Permission.MASTERDATA_READ,
            Permission.MASTERDATA_WRITE);
    static final RequestPostProcessor READER = TestUsers.withPermissions(Permission.MASTERDATA_READ);
    /** Reads the reference lists (D63) and no other master data. */
    static final RequestPostProcessor STOCK_READER = TestUsers.withPermissions(Permission.STOCK_READ);
    /** Signed in, but without a permission that opens any master data. */
    static final RequestPostProcessor OUTSIDER = TestUsers.withPermissions(Permission.STOCK_BOOK);

    private static final JsonMapper WITH_NULLS = JsonMapper.builder().build();

    private final MockMvc mvc;
    private final JsonMapper json;

    MasterDataClient(MockMvc mvc, JsonMapper json) {
        this.mvc = mvc;
        this.json = json;
    }

    static String unique(String prefix) {
        return prefix + " " + UUID.randomUUID().toString().substring(0, 8);
    }

    /** A JSON object from alternating names and values; {@code null} values are left out. */
    static Map<String, Object> body(Object... namesAndValues) {
        Map<String, Object> body = new LinkedHashMap<>();
        for (int index = 0; index < namesAndValues.length; index += 2) {
            if (namesAndValues[index + 1] != null) {
                body.put((String) namesAndValues[index], namesAndValues[index + 1]);
            }
        }
        return body;
    }

    /** {@code body} with {@code version}. */
    static Map<String, Object> withVersion(Map<String, Object> body, long version) {
        Map<String, Object> copy = new LinkedHashMap<>(body);
        copy.put("version", version);
        return copy;
    }

    static Map<String, Object> entry(JsonNode record) {
        return body("id", record.get("id").asLong(), "version", record.get("version").asLong());
    }

    ResultActions postJson(String path, Object body, RequestPostProcessor user) throws Exception {
        return mvc.perform(post(path).with(user).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(body)));
    }

    ResultActions putJson(String path, Object body, RequestPostProcessor user) throws Exception {
        return mvc.perform(put(path).with(user).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(body)));
    }

    /** Unlike the mapper of the API, which leaves them out, this sends {@code null} values: they clear a field. */
    ResultActions patchJson(String path, Object body, RequestPostProcessor user) throws Exception {
        return mvc.perform(patch(path).with(user).contentType(MediaType.APPLICATION_JSON)
                .content(WITH_NULLS.writeValueAsString(body)));
    }

    ResultActions getAs(String path, RequestPostProcessor user) throws Exception {
        return mvc.perform(get(path).with(user));
    }

    ResultActions deleteAs(String path, long version, RequestPostProcessor user) throws Exception {
        return mvc.perform(delete(path).param("version", Long.toString(version)).with(user));
    }

    JsonNode read(ResultActions result) throws Exception {
        String content = result.andReturn().getResponse().getContentAsString();
        return content.isEmpty() ? json.getNodeFactory().nullNode() : json.readTree(content);
    }

    /** Creates a record and returns it; fails unless 201. */
    JsonNode create(String path, Map<String, Object> body) throws Exception {
        return expect(postJson(path, body, WRITER), 201);
    }

    JsonNode getJson(String path) throws Exception {
        return expect(getAs(path, READER), 200);
    }

    /** The response, which must have {@code status}. */
    JsonNode expect(ResultActions result, int status) throws Exception {
        int actual = result.andReturn().getResponse().getStatus();
        if (actual != status) {
            throw new IllegalStateException("Expected " + status + " but got " + actual + ": "
                    + result.andReturn().getResponse().getContentAsString());
        }
        return read(result);
    }

    /** Every element of {@code content} of a list. */
    List<JsonNode> list(String path) throws Exception {
        List<JsonNode> result = new ArrayList<>();
        getJson(path).get("content").forEach(result::add);
        return result;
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
}
