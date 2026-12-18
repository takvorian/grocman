package de.tiktak.grocman.common.api;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.TestItemController;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/** API-C-1 (JSON format) and API-C-4 (paging parameters and response) through HTTP. */
@IntegrationTest
@Import(TestItemController.class)
class JsonAndPagingIT {

    private static final String ITEMS = "/api/v1/test-items";

    @Autowired
    private MockMvc mvc;

    @Test
    void jsonFormat_datesInstantsAndPlainDecimals() throws Exception { // API-C-1
        String name = "json-" + UUID.randomUUID();
        mvc.perform(post(ITEMS).contentType(MediaType.APPLICATION_JSON).content("""
                        {"name":"%s","amount":1E+3,"bestBefore":"2026-12-24","happenedAt":"2026-12-18T10:15:30.123456Z"}
                        """.formatted(name)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.bestBefore").value("2026-12-24"))
                .andExpect(jsonPath("$.happenedAt").value("2026-12-18T10:15:30.123456Z"))
                .andExpect(content().string(containsString("\"amount\":1000,")));
    }

    @Test
    void list_hasPageEnvelopeAndDefaults() throws Exception { // API-C-4
        createItems("page-a-", 2);
        mvc.perform(get(ITEMS))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(Paging.DEFAULT_SIZE))
                .andExpect(jsonPath("$.totalElements").value(greaterThanOrEqualTo(2)))
                .andExpect(jsonPath("$.content").isArray());
    }

    @Test
    void list_sortsByWhitelistedFields() throws Exception { // API-C-4
        createItems("sort-", 1);
        mvc.perform(get(ITEMS).param("sort", "name,desc").param("size", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.size").value(1))
                .andExpect(jsonPath("$.content.length()").value(1));
        mvc.perform(get(ITEMS).param("sort", "name,desc").param("sort", "id"))
                .andExpect(status().isOk());
    }

    @Test
    void list_rejectsInvalidParameters() throws Exception { // API-C-4
        mvc.perform(get(ITEMS).param("size", "501")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ErrorCodes.VALIDATION_FAILED))
                .andExpect(jsonPath("$.errors[0].field").value("size"))
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_MAX))
                .andExpect(jsonPath("$.errors[0].message").value("The value must be at most 500."));
        mvc.perform(get(ITEMS).param("sort", "createdBy,asc")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_NOT_SORTABLE))
                .andExpect(jsonPath("$.errors[0].message").value("The list cannot be sorted by createdBy."));
        mvc.perform(get(ITEMS).param("page", "x")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("page"))
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_INVALID));
    }

    private void createItems(String prefix, int count) throws Exception {
        for (int i = 0; i < count; i++) {
            mvc.perform(post(ITEMS).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"name\":\"" + prefix + UUID.randomUUID() + "\"}"))
                    .andExpect(status().isCreated());
        }
    }
}
