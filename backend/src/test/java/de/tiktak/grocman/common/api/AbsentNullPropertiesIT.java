package de.tiktak.grocman.common.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.TestItemController;
import de.tiktak.grocman.testsupport.TestUsers;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.json.JsonMapper;

/** API-C, contract truth: a response never contains a {@code null} property; an optional property is absent. */
@IntegrationTest
@Import(TestItemController.class)
class AbsentNullPropertiesIT {

    private static final String ITEMS = "/api/v1/test-items";

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private JsonMapper jsonMapper;

    private MockMvc mvc;

    record Line(String name, @Nullable String note) {
    }

    record Outer(String name, @Nullable String note, Line line, List<Line> lines, Map<String, String> labels) {
    }

    @BeforeEach
    void actAsSignedInUser() {
        mvc = TestUsers.mockMvc(context, TestUsers.withPermissions());
    }

    @Test // API-C: plain record over HTTP
    void plainRecord_omitsNullProperties() throws Exception {
        mvc.perform(post(ITEMS).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"" + UUID.randomUUID() + "\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").exists())
                .andExpect(jsonPath("$.amount").doesNotExist())
                .andExpect(jsonPath("$.bestBefore").doesNotExist())
                .andExpect(jsonPath("$.happenedAt").doesNotExist());
    }

    @Test // API-C: nested records, list elements and map values
    void nestedRecordsListElementsAndMaps_omitNullProperties() {
        Map<String, String> labels = new HashMap<>();
        labels.put("kept", "x");
        labels.put("dropped", null);
        Outer outer = new Outer("o", null, new Line("a", null), Arrays.asList(new Line("b", null), new Line("c", "n")),
                labels);

        assertThat(jsonMapper.writeValueAsString(outer)).isEqualTo(
                "{\"name\":\"o\",\"line\":{\"name\":\"a\"},\"lines\":[{\"name\":\"b\"},{\"name\":\"c\",\"note\":\"n\"}],"
                        + "\"labels\":{\"kept\":\"x\"}}");
    }

    @Test // API-C-5: list elements of a page over HTTP
    void pageElements_omitNullProperties() throws Exception {
        String name = "absent-" + UUID.randomUUID();
        String amount = String.valueOf(Math.abs(name.hashCode()));
        mvc.perform(post(ITEMS).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"" + name + "\",\"amount\":" + amount + "}"))
                .andExpect(status().isCreated());

        mvc.perform(get(ITEMS).param("amount", amount).param("sort", "id,desc").param("size", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].name").value(name))
                .andExpect(jsonPath("$.content[0].bestBefore").doesNotExist());
    }

    @Test // API-C-5: problem details without errors, and errors entries without null members
    void problemDetails_omitNullProperties() throws Exception {
        mvc.perform(get(ITEMS + "/" + Long.MAX_VALUE))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(ErrorCodes.NOT_FOUND))
                .andExpect(jsonPath("$.detail").isString())
                .andExpect(jsonPath("$.errors").doesNotExist());
        mvc.perform(post(ITEMS).contentType(MediaType.APPLICATION_JSON).content("{\"name\":\" \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ErrorCodes.VALIDATION_FAILED))
                .andExpect(jsonPath("$.errors[0].field").value("name"))
                .andExpect(jsonPath("$.errors[0].message").isString());
    }
}
