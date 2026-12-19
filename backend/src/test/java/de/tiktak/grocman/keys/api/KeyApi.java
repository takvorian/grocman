package de.tiktak.grocman.keys.api;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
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
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Calls of the keys API for integration tests, by default as a user with {@code KEYS_WRITE}. */
final class KeyApi {

    static final String KEY_TYPES = "/api/v1/key-types";
    static final String BOOKING_TYPES = "/api/v1/booking-types";
    static final RequestPostProcessor WRITER = TestUsers.withPermissions(Permission.KEYS_WRITE);
    static final RequestPostProcessor READER = TestUsers.withPermissions();

    private final MockMvc mvc;
    private final JsonMapper json;

    KeyApi(MockMvc mvc, JsonMapper json) {
        this.mvc = mvc;
        this.json = json;
    }

    static String unique(String prefix) {
        return prefix + " " + UUID.randomUUID().toString().substring(0, 8);
    }

    static String keysOf(long keyTypeId) {
        return KEY_TYPES + "/" + keyTypeId + "/keys";
    }

    static Map<String, Object> keyType(String name, String usage, boolean required, String... bookingTypes) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("name", name);
        body.put("usage", usage);
        body.put("required", required);
        body.put("bookingTypes", List.of(bookingTypes));
        return body;
    }

    static Map<String, Object> key(String name, String color, boolean isDefault, boolean active) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("name", name);
        body.put("color", color);
        body.put("isDefault", isDefault);
        body.put("active", active);
        return body;
    }

    /** {@code body} without {@code usage}, with {@code version}: the body of an update. */
    static Map<String, Object> update(Map<String, Object> body, long version) {
        Map<String, Object> update = new LinkedHashMap<>(body);
        update.remove("usage");
        update.put("version", version);
        return update;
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

    JsonNode read(ResultActions result) throws Exception {
        return json.readTree(result.andReturn().getResponse().getContentAsString());
    }

    /** Creates a key type and returns the response; fails unless 201. */
    JsonNode createKeyType(Map<String, Object> body) throws Exception {
        return expect(postJson(KEY_TYPES, body, WRITER), HttpStatus.CREATED);
    }

    /** Creates a key type for bookings without booking types (none is free in the shared database). */
    JsonNode createKeyType() throws Exception {
        return createKeyType(keyType(unique("Type"), "BOOKING", false));
    }

    JsonNode createKey(long keyTypeId, Map<String, Object> body) throws Exception {
        return expect(postJson(keysOf(keyTypeId), body, WRITER), HttpStatus.CREATED);
    }

    JsonNode getJson(String path) throws Exception {
        return expect(getAs(path, READER), HttpStatus.OK);
    }

    /** Deletes the key type with its current version; fails unless 204. */
    void deleteKeyType(long id) throws Exception {
        long version = getJson(KEY_TYPES + "/" + id).get("version").asLong();
        expect(deleteAs(KEY_TYPES + "/" + id, version, WRITER), HttpStatus.NO_CONTENT);
    }

    /** All keys of the key type in their order. */
    List<JsonNode> keys(long keyTypeId) throws Exception {
        List<JsonNode> result = new ArrayList<>();
        getJson(keysOf(keyTypeId)).get("content").forEach(result::add);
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

    private JsonNode expect(ResultActions result, HttpStatus status) throws Exception {
        int actual = result.andReturn().getResponse().getStatus();
        if (actual != status.value()) {
            throw new IllegalStateException("Expected " + status + " but got " + actual + ": "
                    + result.andReturn().getResponse().getContentAsString());
        }
        String content = result.andReturn().getResponse().getContentAsString();
        return content.isEmpty() ? json.getNodeFactory().nullNode() : json.readTree(content);
    }
}
