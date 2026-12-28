package de.tiktak.grocman.common.api;

import static org.assertj.core.api.Assertions.assertThat;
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
import de.tiktak.grocman.testsupport.TestUsers;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** API-C-1 (JSON format) and API-C-4 (paging parameters and response) through HTTP. */
@IntegrationTest
@Import(TestItemController.class)
class JsonAndPagingIT {

    private static final String ITEMS = "/api/v1/test-items";

    @Autowired
    private WebApplicationContext context;

    /** Every request as a signed-in user with a valid CSRF token: these tests are about the API building blocks. */
    private MockMvc mvc;

    @BeforeEach
    void actAsSignedInUser() {
        mvc = TestUsers.mockMvc(context, TestUsers.withPermissions());
    }

    @Autowired
    private JsonMapper jsonMapper;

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

    /**
     * F6/N1 (API-C-1): every value must have its JSON type. One line per (field, JSON value); the field types are
     * those of TestItemRequest: name String, amount BigDecimal, bestBefore LocalDate, happenedAt Instant,
     * active Boolean, color enum, quantity Integer, parentId Long.
     */
    @ParameterizedTest(name = "{0} = {1}")
    @CsvSource(delimiter = '|', quoteCharacter = '\'', value = {
        // dates: only "YYYY-MM-DD"
        "bestBefore | 20261224",
        "bestBefore | [2026,12,24]",
        "bestBefore | []",
        "bestBefore | \"\"",
        "bestBefore | \"  \"",
        "bestBefore | \"2026-12-24T10:00:00\"",
        "bestBefore | \"2026-12-24T23:30:00Z\"",
        "bestBefore | \"2026-02-30\"",
        "bestBefore | \"24.12.2026\"",
        "bestBefore | {}",
        // instants: only ISO-8601 strings
        "happenedAt | 1766053800",
        "happenedAt | 1766053800.5",
        "happenedAt | \"yesterday\"",
        "happenedAt | \"\"",
        "happenedAt | [2026,12,18]",
        // texts
        "name       | 123",
        "name       | true",
        "name       | [\"a\"]",
        "name       | {}",
        // decimals
        "amount     | \"1.5\"",
        "amount     | \"\"",
        "amount     | true",
        "amount     | \"NaN\"",
        "amount     | \"Infinity\"",
        "amount     | [1.5]",
        "amount     | {}",
        // integers and ids
        "quantity   | 1.0",
        "quantity   | 1e0",
        "quantity   | \"1\"",
        "quantity   | \"\"",
        "quantity   | true",
        "quantity   | [1]",
        "parentId   | \"12\"",
        "parentId   | 12.5",
        "parentId   | {}",
        // booleans
        "active     | \"true\"",
        "active     | 1",
        "active     | \"\"",
        "active     | [true]",
        // enums: only the exact name
        "color      | 0",
        "color      | \"red\"",
        "color      | \"BLUE\"",
        "color      | \"\"",
        "color      | [\"RED\"]"})
    void valueOfWrongJsonType_isRejected(String field, String json) throws Exception {
        String body = field.equals("name") ? "{\"name\":" + json + "}"
                : "{\"name\":\"" + UUID.randomUUID() + "\",\"" + field + "\":" + json + "}";
        mvc.perform(post(ITEMS).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ErrorCodes.VALIDATION_FAILED))
                .andExpect(jsonPath("$.errors[0].field").value(field))
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_INVALID));
    }

    @Test // N1: the strict settings still accept every correctly typed value
    void correctlyTypedValues_areAccepted() throws Exception {
        mvc.perform(post(ITEMS).contentType(MediaType.APPLICATION_JSON).content("""
                        {"name":"%s","amount":1,"bestBefore":"2026-02-28","happenedAt":"2026-12-18T10:15:30+01:00",
                         "active":false,"color":"GREEN","quantity":3,"parentId":null}
                        """.formatted(UUID.randomUUID())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.bestBefore").value("2026-02-28"))
                .andExpect(jsonPath("$.happenedAt").value("2026-12-18T09:15:30Z"));
    }

    @Test // N1: a non-numeric number literal is not JSON at all
    void nonNumericNumberLiteral_isMalformed() throws Exception {
        mvc.perform(post(ITEMS).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"x\",\"amount\":NaN}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ErrorCodes.MALFORMED_REQUEST));
    }

    @Test // L3: client instants are truncated to microseconds, so the response equals the stored value
    void clientInstant_isStoredAndReturnedWithMicroseconds() throws Exception {
        String created = mvc.perform(post(ITEMS).contentType(MediaType.APPLICATION_JSON).content("""
                        {"name":"%s","happenedAt":"2026-12-18T10:15:30.123456789Z"}
                        """.formatted(UUID.randomUUID())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.happenedAt").value("2026-12-18T10:15:30.123456Z"))
                .andReturn().getResponse().getHeader("Location");
        mvc.perform(get(created)).andExpect(jsonPath("$.happenedAt").value("2026-12-18T10:15:30.123456Z"));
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

    @Test // L2: equal sort values keep a stable order (by id) across pages
    void equalSortValues_haveStableOrderAcrossPages() throws Exception {
        String amount = "4242." + (System.nanoTime() % 10000);
        List<Long> created = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            created.add(createItem("{\"name\":\"" + UUID.randomUUID() + "\",\"amount\":" + amount + "}"));
        }
        List<Long> listed = new ArrayList<>();
        for (int page = 0; page < 2; page++) {
            String json = mvc.perform(get(ITEMS).param("amount", amount).param("sort", "amount,desc")
                            .param("size", "2").param("page", String.valueOf(page)))
                    .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
            json(json).get("content").forEach(item -> listed.add(item.get("id").asLong()));
        }
        assertThat(listed).containsExactlyElementsOf(created.stream().sorted().toList());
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

    @Test // F2: the offset page * size must not overflow the database's int
    void hugePage_isRejected() throws Exception {
        mvc.perform(get(ITEMS).param("page", String.valueOf(Integer.MAX_VALUE)).param("size", "500"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("page"))
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_MAX));
    }

    @Test // H6: a repeated page or size is ambiguous
    void repeatedPagingParameter_isRejected() throws Exception {
        mvc.perform(get(ITEMS).param("size", "10", "20")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("size"))
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_INVALID));
        mvc.perform(get(ITEMS).param("page", "0", "1")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("page"));
    }

    @Test // API-C-5: a query object takes its values from the query, not from path variables of the same name
    void queryObject_isBoundFromTheQueryOnly() throws Exception {
        mvc.perform(get(ITEMS + "/7/bound")).andExpect(status().isOk()).andExpect(content().string("7 null null"));
        mvc.perform(get(ITEMS + "/7/bound").param("id", "8").param("parentId", "1,2")).andExpect(status().isOk())
                .andExpect(content().string("7 8 [1, 2]"));
        mvc.perform(get(ITEMS + "/0x7/bound")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("id"))
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_INVALID));
    }

    @Test // H4: client values echoed in field messages are cut
    void echoedClientValue_isCut() throws Exception {
        mvc.perform(get(ITEMS).param("sort", "x".repeat(300))).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].message")
                        .value("The list cannot be sorted by " + "x".repeat(50) + "…."));
    }

    private long createItem(String body) throws Exception {
        String response = mvc.perform(post(ITEMS).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return json(response).get("id").asLong();
    }

    private JsonNode json(String text) {
        return jsonMapper.readTree(text);
    }

    private void createItems(String prefix, int count) throws Exception {
        for (int i = 0; i < count; i++) {
            mvc.perform(post(ITEMS).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"name\":\"" + prefix + UUID.randomUUID() + "\"}"))
                    .andExpect(status().isCreated());
        }
    }
}
