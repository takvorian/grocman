package de.tiktak.grocman.common.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.PatchProbeController;
import de.tiktak.grocman.testsupport.TestUsers;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** {@link Patch} in the OpenAPI description and in a real request (API-C-3, API-C-12). */
@IntegrationTest
@Import(PatchProbeController.class)
class PatchOpenApiIT {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JsonMapper json;

    @Test // API-C-3, API-C-12: shown as the value type, never required, nullable unless the value is @NotNull
    void patch_isDescribedAsItsValueType() throws Exception {
        JsonNode schemas = json.readTree(mvc.perform(get("/v3/api-docs").with(TestUsers.withPermissions()))
                .andReturn().getResponse().getContentAsString()).get("components").get("schemas");
        JsonNode request = schemas.get("PatchProbeRequest");
        JsonNode properties = request.get("properties");

        assertThat(request.get("required").valueStream().map(JsonNode::asString))
                .containsExactlyInAnyOrder("plain", "plainText", "plainNumber");
        assertThat(properties.get("required").get("type").toString()).isEqualTo("\"string\"");
        assertThat(properties.get("required").get("maxLength").asInt()).isEqualTo(10);
        assertThat(properties.get("optional").get("type").toString()).isEqualTo("[\"string\",\"null\"]");
        assertThat(properties.get("requiredOnComponent").get("type").toString()).isEqualTo("\"integer\"");
        assertThat(properties.get("line").get("anyOf").get(0).get("$ref").asString())
                .isEqualTo("#/components/schemas/ProbeLine");
        assertThat(properties.get("line").get("anyOf").get(1).get("type").asString()).isEqualTo("null");
        assertThat(schemas.toString()).doesNotContain("\"present\"");
        assertThat(schemas.has("ProbeLine")).isTrue();
    }

    @Test // API-C: a response property is never of type null, even when its annotation says so; it is not required
    void responseProperty_neverAdmitsNull() throws Exception {
        JsonNode response = json.readTree(mvc.perform(get("/v3/api-docs").with(TestUsers.withPermissions()))
                .andReturn().getResponse().getContentAsString()).get("components").get("schemas")
                .get("PatchProbeResponse");

        assertThat(response.get("properties").get("note").get("type").toString()).isEqualTo("\"string\"");
        assertThat(response.has("required")).isFalse();
    }

    @Test // API-C-3, API-C-12: the constraints on the value type appear exactly as on a plain component
    void patchValueConstraints_areDescribedLikePlainOnes() throws Exception {
        JsonNode properties = json.readTree(mvc.perform(get("/v3/api-docs").with(TestUsers.withPermissions()))
                .andReturn().getResponse().getContentAsString())
                .get("components").get("schemas").get("PatchProbeRequest").get("properties");

        assertThat(withoutType(properties.get("constrainedText"))).isEqualTo(withoutType(properties.get("plainText")));
        assertThat(withoutType(properties.get("constrainedNumber")))
                .isEqualTo(withoutType(properties.get("plainNumber")));
        assertThat(properties.get("constrainedText").get("maxLength").asInt()).isEqualTo(254);
        assertThat(properties.get("constrainedText").get("minLength").asInt()).isEqualTo(3);
        assertThat(properties.get("constrainedText").get("pattern").asString()).isEqualTo("[a-z@.]+");
        assertThat(properties.get("constrainedText").get("format").asString()).isEqualTo("email");
        assertThat(properties.get("constrainedNumber").get("minimum").asInt()).isEqualTo(1);
        assertThat(properties.get("constrainedNumber").get("maximum").asInt()).isEqualTo(9);
    }

    @Test // API-C-12: the size of a list is a limit of the list, not of the values in it
    void patchedList_doesNotLimitItsItems() throws Exception {
        JsonNode keys = json.readTree(mvc.perform(get("/v3/api-docs").with(TestUsers.withPermissions()))
                .andReturn().getResponse().getContentAsString())
                .get("components").get("schemas").get("ProductPatchRequest").get("properties").get("keyIds");

        assertThat(keys.get("maxItems").asInt()).isEqualTo(100);
        assertThat(keys.get("items").propertyNames()).containsExactlyInAnyOrder("type", "format");
    }

    /** The schema without its type, which differs only by the additional {@code null} of a patch. */
    private static String withoutType(JsonNode property) {
        tools.jackson.databind.node.ObjectNode copy = (tools.jackson.databind.node.ObjectNode) property.deepCopy();
        copy.remove("type");
        return copy.toString();
    }

    @Test // API-C-3: absent, null and value reach the controller as such; constraints apply to the value
    void patch_isReadAndValidated() throws Exception {
        String path = "/api/v1/test-patch";
        mvc.perform(patch(path).with(TestUsers.withPermissions()).contentType(MediaType.APPLICATION_JSON)
                .content("{}")).andExpect(status().isOk()).andExpect(content().string("absent"));
        mvc.perform(patch(path).with(TestUsers.withPermissions()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"optional\":\"set\"}")).andExpect(status().isOk()).andExpect(content().string("set"));
        mvc.perform(patch(path).with(TestUsers.withPermissions()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"required\":null,\"requiredOnComponent\":null,\"line\":null}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[*].field", org.hamcrest.Matchers.containsInAnyOrder(
                        "required", "requiredOnComponent")))
                .andExpect(jsonPath("$.errors[*].code", org.hamcrest.Matchers.everyItem(
                        org.hamcrest.Matchers.is("NOT_NULL"))));
        mvc.perform(patch(path).with(TestUsers.withPermissions()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"required\":\"far too long\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("required"))
                .andExpect(jsonPath("$.errors[0].code").value("SIZE"));
    }
}
