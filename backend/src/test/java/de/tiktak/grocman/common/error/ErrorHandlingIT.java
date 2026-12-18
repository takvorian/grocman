package de.tiktak.grocman.common.error;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.TestItemController;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.json.JsonMapper;

/** API-C-5 (problem details, codes, texts by Accept-Language), API-C-6 and Q-NF-2 (409 on conflicts). */
@IntegrationTest
@Import(TestItemController.class)
class ErrorHandlingIT {

    private static final String ITEMS = "/api/v1/test-items";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JsonMapper json;

    @Test
    void beanValidationFailure_listsFieldErrorsInEnglish() throws Exception {
        postItem("{\"name\":\" \",\"amount\":-1}", "en")
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.type").value("about:blank"))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.instance").value(ITEMS))
                .andExpect(jsonPath("$.code").value(ErrorCodes.VALIDATION_FAILED))
                .andExpect(jsonPath("$.detail").value("The request contains invalid values."))
                .andExpect(jsonPath("$.errors[?(@.field == 'name')].code").value("NOT_BLANK"))
                .andExpect(jsonPath("$.errors[?(@.field == 'name')].message").value("A value is required."))
                .andExpect(jsonPath("$.errors[?(@.field == 'amount')].code").value("DECIMAL_MIN"))
                .andExpect(jsonPath("$.errors[?(@.field == 'amount')].message")
                        .value("The value must be at least 0."));
    }

    @Test
    void beanValidationFailure_isGermanForAcceptLanguageDe() throws Exception {
        postItem("{\"name\":\"" + "x".repeat(101) + "\"}", "de-DE,de;q=0.9")
                .andExpect(status().isBadRequest())
                .andExpect(header().string(HttpHeaders.CONTENT_LANGUAGE, "de-DE"))
                .andExpect(jsonPath("$.detail").value("Die Anfrage enthält ungültige Werte."))
                .andExpect(jsonPath("$.errors[0].code").value("SIZE"))
                .andExpect(jsonPath("$.errors[0].message").value("Die Länge muss zwischen 0 und 100 liegen."));
    }

    @Test
    void unsupportedLanguage_fallsBackToEnglish() throws Exception {
        mvc.perform(get("/api/v1/unknown-route").header(HttpHeaders.ACCEPT_LANGUAGE, "fr"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(ErrorCodes.NOT_FOUND))
                .andExpect(jsonPath("$.detail").value("The requested resource does not exist."));
    }

    @Test
    void unknownJsonProperty_isRejected() throws Exception { // API-C-1
        postItem("{\"name\":\"a\",\"colour\":\"red\"}", "en")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ErrorCodes.VALIDATION_FAILED))
                .andExpect(jsonPath("$.errors[0].field").value("colour"))
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_UNKNOWN_PROPERTY));
    }

    @Test
    void wrongJsonType_namesTheField() throws Exception {
        postItem("{\"name\":\"a\",\"bestBefore\":\"tomorrow\"}", "en")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("bestBefore"))
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_INVALID));
    }

    @Test
    void malformedJson_isMalformedRequest() throws Exception {
        postItem("{\"name\":", "en").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ErrorCodes.MALFORMED_REQUEST))
                .andExpect(jsonPath("$.errors").doesNotExist());
        postItem("[]", "en").andExpect(jsonPath("$.code").value(ErrorCodes.MALFORMED_REQUEST));
    }

    @Test
    void parameterErrors_areValidationFailures() throws Exception {
        mvc.perform(get(ITEMS + "/abc")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("id"))
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_INVALID));
        mvc.perform(get(ITEMS + "/check").header("X-Check", "x")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("count"))
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_REQUIRED));
        mvc.perform(get(ITEMS + "/check").param("count", "0").header("X-Check", "x"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("count"))
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_MIN))
                .andExpect(jsonPath("$.errors[0].message").value("The value must be at least 1."));
        mvc.perform(get(ITEMS + "/check").param("count", "1")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ErrorCodes.MALFORMED_REQUEST));
    }

    @Test
    void routingErrors_keepTheirStatus() throws Exception {
        mvc.perform(post("/api/v1/system/info")).andExpect(status().isMethodNotAllowed())
                .andExpect(header().string(HttpHeaders.ALLOW, "GET"))
                .andExpect(jsonPath("$.code").value(ErrorCodes.METHOD_NOT_ALLOWED));
        mvc.perform(post(ITEMS).contentType(MediaType.TEXT_PLAIN).content("x"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.code").value(ErrorCodes.MEDIA_TYPE_NOT_SUPPORTED));
    }

    @Test
    void notFoundException_is404() throws Exception {
        mvc.perform(get(ITEMS + "/" + Long.MAX_VALUE)).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(ErrorCodes.NOT_FOUND));
    }

    @Test
    void businessRuleException_is422WithArguments() throws Exception {
        mvc.perform(post(ITEMS + "/rule").header(HttpHeaders.ACCEPT_LANGUAGE, "de"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value(TestItemController.TEST_RULE))
                .andExpect(jsonPath("$.detail").value("Regel R1 verbietet das für test."));
    }

    @Test
    void unexpectedException_is500WithoutInternals() throws Exception {
        mvc.perform(post(ITEMS + "/crash")).andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value(ErrorCodes.INTERNAL_ERROR))
                .andExpect(content().string(not(containsString("secret"))))
                .andExpect(content().string(not(containsString("IllegalStateException"))));
    }

    @Test
    void duplicateUniqueValue_isConstraintViolation() throws Exception {
        String body = "{\"name\":\"" + uniqueName() + "\"}";
        postItem(body, "en").andExpect(status().isCreated())
                .andExpect(header().string(HttpHeaders.LOCATION, containsString(ITEMS + "/")));
        postItem(body, "en").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCodes.CONSTRAINT_VIOLATION));
    }

    @Test
    void staleVersion_isConcurrentModification() throws Exception { // API-C-6, Q-NF-2
        long id = createItem();
        rename(id, "{\"name\":\"" + uniqueName() + "\",\"version\":0}", null).andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(1));
        rename(id, "{\"name\":\"" + uniqueName() + "\",\"version\":0}", null).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCodes.CONCURRENT_MODIFICATION))
                .andExpect(jsonPath("$.detail").value(containsString("changed this record")));
    }

    @Test
    void versionFromIfMatchHeader_isAccepted() throws Exception { // API-C-6
        long id = createItem();
        rename(id, "{\"name\":\"" + uniqueName() + "\"}", "\"0\"").andExpect(status().isOk());
        rename(id, "{\"name\":\"" + uniqueName() + "\"}", "\"0\"").andExpect(status().isConflict());
    }

    @Test
    void missingOrInvalidVersion_isValidationFailure() throws Exception { // API-C-6
        long id = createItem();
        rename(id, "{\"name\":\"x\"}", null).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("version"))
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_REQUIRED));
        rename(id, "{\"name\":\"x\"}", "abc").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_INVALID));
        rename(id, "{\"name\":\"x\"}", "99999999999999999999").andExpect(status().isBadRequest()) // F1
                .andExpect(jsonPath("$.errors[0].field").value("version"))
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_INVALID));
    }

    private ResultActions postItem(String body, String language) throws Exception {
        return mvc.perform(post(ITEMS).contentType(MediaType.APPLICATION_JSON).content(body)
                .header(HttpHeaders.ACCEPT_LANGUAGE, language));
    }

    private ResultActions rename(long id, String body, String ifMatch) throws Exception {
        var request = put(ITEMS + "/" + id).contentType(MediaType.APPLICATION_JSON).content(body);
        if (ifMatch != null) {
            request.header(HttpHeaders.IF_MATCH, ifMatch);
        }
        return mvc.perform(request);
    }

    private long createItem() throws Exception {
        String response = postItem("{\"name\":\"" + uniqueName() + "\"}", "en")
                .andReturn().getResponse().getContentAsString();
        return json.readTree(response).get("id").asLong();
    }

    private static String uniqueName() {
        return "item-" + UUID.randomUUID();
    }
}
