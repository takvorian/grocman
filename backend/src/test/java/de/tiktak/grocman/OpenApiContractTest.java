package de.tiktak.grocman;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.TestUsers;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * API-C-12: the committed contract {@code openapi/openapi.json} must match the description generated from the code.
 * {@code ./gradlew updateOpenApi} runs this test with {@value #UPDATE_PROPERTY}=true and rewrites the file.
 */
@IntegrationTest
class OpenApiContractTest {

    static final String UPDATE_PROPERTY = "grocman.openapi.update";
    private static final String REQUEST_SUFFIX = "Request";
    private static final Path CONTRACT = Path.of("openapi", "openapi.json");
    private static final JsonMapper PRINTER = JsonMapper.builder()
            .enable(SerializationFeature.INDENT_OUTPUT)
            .enable(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS)
            .build();

    @Autowired
    private MockMvc mvc;

    @Test
    void committedContract_matchesTheCode() throws Exception {
        String generated = normalize(mvc.perform(get("/v3/api-docs").with(TestUsers.withPermissions())).andReturn().getResponse()
                .getContentAsString(StandardCharsets.UTF_8));
        if (Boolean.getBoolean(UPDATE_PROPERTY)) {
            Files.writeString(CONTRACT, generated, StandardCharsets.UTF_8);
        }
        String committed = Files.exists(CONTRACT) ? Files.readString(CONTRACT, StandardCharsets.UTF_8) : "";
        assertThat(committed)
                .as("%s does not match the API generated from the code. Review the change and run "
                        + "'./gradlew updateOpenApi' to update the contract.", CONTRACT.toAbsolutePath())
                .isEqualTo(generated);
    }

    @Test // API-C: a response never contains null, so only request schemas may admit the type null
    void onlyRequestSchemas_admitNull() throws Exception {
        JsonNode schemas = PRINTER.readTree(mvc.perform(get("/v3/api-docs").with(TestUsers.withPermissions()))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8)).path("components").path("schemas");
        List<String> admittingNull = schemas.properties().stream()
                .filter(schema -> !schema.getKey().endsWith(REQUEST_SUFFIX) && admitsNull(schema.getValue()))
                .map(Map.Entry::getKey).toList();

        assertThat(admittingNull).isEmpty();
    }

    @Test // API-C-12: the documented success status is the one the controller answers with (pinned where they differed)
    void documentedSuccessStatus_matchesTheAnswer() throws Exception {
        JsonNode paths = PRINTER.readTree(mvc.perform(get("/v3/api-docs").with(TestUsers.withPermissions()))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8)).path("paths");
        Map<String, String> expected = Map.of(
                "/api/v1/me/views/{viewKey} delete", "204",
                "/api/v1/key-types post", "201",
                "/api/v1/key-types/{keyTypeId}/keys post", "201",
                "/api/v1/auth/pairing/redeem post", "201");

        expected.forEach((operation, status) -> {
            String[] pathAndMethod = operation.split(" ");
            JsonNode responses = paths.path(pathAndMethod[0]).path(pathAndMethod[1]).path("responses");
            assertThat(responses.properties().stream().map(Map.Entry::getKey).filter(code -> code.startsWith("2")))
                    .as(operation).containsExactly(status);
        });
        assertThat(paths.path("/api/v1/me/views/{viewKey}").path("delete").path("responses").path("204")
                .has("content")).as("204 has no content").isFalse();
    }

    private static boolean admitsNull(JsonNode schema) {
        JsonNode type = schema.path("type");
        boolean here = type.isArray() && type.values().stream().anyMatch(value -> value.asString().equals("null"));
        return here || schema.values().stream().anyMatch(OpenApiContractTest::admitsNull);
    }

    /** Sorted keys, two-space indentation, LF, trailing newline: identical on every platform. */
    private static String normalize(String json) {
        JsonNode tree = PRINTER.readTree(json);
        return PRINTER.writeValueAsString(PRINTER.treeToValue(tree, Object.class)).replace("\r\n", "\n") + "\n";
    }
}
