package de.tiktak.grocman.common.error;

import static de.tiktak.grocman.testsupport.JsonAssertions.absent;
import static org.assertj.core.api.Assertions.assertThat;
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
import de.tiktak.grocman.testsupport.TestUsers;
import jakarta.servlet.RequestDispatcher;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.json.JsonMapper;

/** API-C-5 (problem details, codes, texts by Accept-Language), API-C-6 and Q-NF-2 (409 on conflicts). */
@IntegrationTest
@Import(TestItemController.class)
@ExtendWith(OutputCaptureExtension.class)
class ErrorHandlingIT {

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
    private JsonMapper json;

    @org.junit.jupiter.params.ParameterizedTest // Q-NF-2: every kind of concurrency failure is 409, never 500
    @org.junit.jupiter.params.provider.ValueSource(strings = {"optimistic", "pessimistic", "lock-acquisition",
            "jpa-optimistic", "serialization", "deadlock", "snapshot-isolation"})
    void concurrencyFailures_areConflicts(String kind) throws Exception {
        mvc.perform(post(ITEMS + "/concurrency-failure/" + kind))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCodes.CONCURRENT_MODIFICATION));
    }

    @Test // Q-NF-2: anything else stays an unexpected error
    void otherFailure_isInternalError() throws Exception {
        mvc.perform(post(ITEMS + "/concurrency-failure/other"))
                .andExpect(status().isInternalServerError());
    }

    @Test // H-a: an optimistic conflict is routine (DEBUG); a lock wait or deadlock is 409 too, but visible (WARN)
    void lockFailures_areLoggedAtWarnWithoutMessage(CapturedOutput output) throws Exception {
        int start = output.getOut().length();
        mvc.perform(post(ITEMS + "/concurrency-failure/optimistic")).andExpect(status().isConflict());
        assertThat(output.getOut().substring(start)).doesNotContain("WARN");

        mvc.perform(post(ITEMS + "/concurrency-failure/deadlock")).andExpect(status().isConflict());
        mvc.perform(post(ITEMS + "/concurrency-failure/lock-acquisition")).andExpect(status().isConflict());

        String logged = output.getOut().substring(start);
        assertThat(logged.lines().filter(line -> line.contains("WARN"))).hasSize(2)
                .anySatisfy(line -> assertThat(line).contains("deadlock", "SQLState 40P01",
                        "POST /api/v1/test-items/concurrency-failure/{kind}"))
                .allSatisfy(line -> assertThat(line).doesNotContain("deadlock detected", "lock wait timeout"));
    }

    @Test // M1-B0 (9): a lock failure answered with the fields concerned is just as visible in the log
    void lockFailureWithFields_isLoggedAtWarnToo(CapturedOutput output) throws Exception {
        int start = output.getOut().length();
        mvc.perform(post(ITEMS + "/concurrency-failure/deadlock-with-fields"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCodes.CONCURRENT_MODIFICATION))
                .andExpect(jsonPath("$.errors[0].field").value("entries[0].version"));

        assertThat(output.getOut().substring(start).lines().filter(line -> line.contains("WARN"))).singleElement()
                .asString().contains("Lock failure answered with 409: deadlock (SQLState 40001, vendor code 1213)")
                .doesNotContain("deadlock found");
    }

    @Test // H-a: 40003 (connection lost during commit, outcome unknown) is not a conflict
    void commitOutcomeUnknown_isInternalError(CapturedOutput output) throws Exception {
        int start = output.getOut().length();
        mvc.perform(post(ITEMS + "/concurrency-failure/commit-unknown"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value(ErrorCodes.INTERNAL_ERROR));
        assertThat(output.getOut().substring(start)).contains("ERROR");
    }

    @Test // H-b: NUL is never stored (PostgreSQL cannot): 400 with a field code on every database
    void nulInText_isFieldError() throws Exception {
        postItem("{\"name\":\"a\\u0000b\",\"amount\":1}", "en")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("name"))
                .andExpect(jsonPath("$.errors[0].code").value("STORABLE_TEXT"));
        postItem("{\"name\":\"a\\ud800b\",\"amount\":1}", "en")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].code").value("STORABLE_TEXT"));
    }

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
                .andExpect(header().string(HttpHeaders.CONTENT_LANGUAGE, "de"))
                .andExpect(jsonPath("$.detail").value("Die Anfrage enthält ungültige Werte."))
                .andExpect(jsonPath("$.errors[0].code").value("SIZE"))
                .andExpect(jsonPath("$.errors[0].message").value("Die Länge muss zwischen 0 und 100 liegen."));
    }

    @Test
    void unsupportedLanguage_fallsBackToEnglish() throws Exception {
        for (String header : new String[] {"fr", "fr-CA, it;q=0.5", "@@@;q=x", ""}) {
            mvc.perform(get("/api/v1/unknown-route").header(HttpHeaders.ACCEPT_LANGUAGE, header))
                    .andExpect(status().isNotFound())
                    .andExpect(header().string(HttpHeaders.CONTENT_LANGUAGE, "en"))
                    .andExpect(jsonPath("$.code").value(ErrorCodes.NOT_FOUND))
                    .andExpect(jsonPath("$.detail").value("The requested resource does not exist."));
        }
    }

    @Test // F5: best supported language by q-value; Content-Language names the language used
    void language_isNegotiatedByQualityAmongSupportedLanguages() throws Exception {
        mvc.perform(get("/api/v1/unknown-route").header(HttpHeaders.ACCEPT_LANGUAGE, "fr;q=1, de;q=0.5, en;q=0.1"))
                .andExpect(header().string(HttpHeaders.CONTENT_LANGUAGE, "de"))
                .andExpect(jsonPath("$.detail").value("Das Angeforderte gibt es nicht."));
        mvc.perform(get("/api/v1/unknown-route").header(HttpHeaders.ACCEPT_LANGUAGE, "de;q=0.4, en-GB;q=0.8"))
                .andExpect(header().string(HttpHeaders.CONTENT_LANGUAGE, "en"));
        for (String header : new String[] {"de,,en", " , de ;q=0.9 ,", ",de"}) { // N6a: empty elements are legal
            mvc.perform(get("/api/v1/unknown-route").header(HttpHeaders.ACCEPT_LANGUAGE, header))
                    .andExpect(header().string(HttpHeaders.CONTENT_LANGUAGE, "de"));
        }
    }

    @Test // H2/H3: errors outside Spring MVC are problem details too, with a code per status
    void errorPage_rendersProblemDetails() throws Exception {
        errorPage(403).andExpect(status().isForbidden())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value(ErrorCodes.FORBIDDEN))
                .andExpect(jsonPath("$.instance").value("/api/v1/original"));
        errorPage(401).andExpect(status().isUnauthorized()) // API-C-5
                .andExpect(jsonPath("$.code").value(ErrorCodes.UNAUTHENTICATED));
        errorPage(414).andExpect(jsonPath("$.code").value(ErrorCodes.REQUEST_REJECTED));
        errorPage(413).andExpect(jsonPath("$.code").value(ErrorCodes.PAYLOAD_TOO_LARGE));
        errorPage(400).andExpect(jsonPath("$.code").value(ErrorCodes.MALFORMED_REQUEST));
        errorPage(431).andExpect(status().is(431)).andExpect(jsonPath("$.code").value(ErrorCodes.REQUEST_REJECTED));
        errorPage(503).andExpect(status().isServiceUnavailable()) // N5: container status kept
                .andExpect(jsonPath("$.code").value(ErrorCodes.INTERNAL_ERROR));
        mvc.perform(get("/error")).andExpect(status().isNotFound()) // N5: direct call
                .andExpect(jsonPath("$.code").value(ErrorCodes.NOT_FOUND))
                .andExpect(jsonPath("$.instance").value("/error"));
    }

    @Test // F7: column limits are validated with the shared decimal constraints, never rounded
    void tooManyDigits_isFieldError() throws Exception {
        postItem("{\"name\":\"a\",\"amount\":1E+20}", "en").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("amount"))
                .andExpect(jsonPath("$.errors[0].code").value("AMOUNT"));
        postItem("{\"name\":\"a\",\"amount\":0.00001}", "de").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].code").value("AMOUNT"))
                .andExpect(jsonPath("$.errors[0].message")
                        .value("Eine Menge darf höchstens 11 Stellen vor und 4 nach dem Komma haben."));
    }

    @Test // F7: uniqueness and foreign keys are conflicts (409) on every database
    void uniqueAndForeignKeyViolations_areConflicts() throws Exception {
        String name = uniqueName();
        unchecked("{\"name\":\"" + name + "\"}").andExpect(status().isOk());
        unchecked("{\"name\":\"" + name + "\"}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCodes.CONSTRAINT_VIOLATION));
        unchecked("{\"name\":\"" + uniqueName() + "\",\"parentId\":-1}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCodes.CONSTRAINT_VIOLATION));
    }

    @Test // F7: values the database rejects are a validation gap: 400 without field
    void valuesRejectedByTheDatabase_areValidationFailures() throws Exception {
        for (String body : new String[] {"{}", "{\"name\":\"" + "x".repeat(101) + "\"}",
            "{\"name\":\"" + uniqueName() + "\",\"amount\":1E+20}"}) {
            unchecked(body).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(ErrorCodes.VALIDATION_FAILED))
                    .andExpect(jsonPath("$.errors").isEmpty());
        }
    }

    @Test // N4: a validation gap is logged at ERROR with context, never with the rejected values
    void validationGap_isLoggedWithContextButWithoutValues(CapturedOutput output) throws Exception {
        String marker = "98765.4321";
        unchecked("{\"amount\":" + marker + "}").andExpect(status().isBadRequest());

        String line = output.getOut().lines().filter(text -> text.contains("Validation gap")).reduce((a, b) -> b)
                .orElseThrow();
        assertThat(line).contains("ERROR", "POST /api/v1/test-items/unchecked", "SQLState 23", "constraint");
        assertThat(line).containsPattern("\\(\\w+(\\.\\w+)+Exception, ");
        assertThat(output.getAll()).doesNotContain(marker);
    }

    @Test // H7: elements of a list body are reported with their full path
    void listBodyElements_haveFullPath() throws Exception {
        mvc.perform(post(ITEMS + "/batch").contentType(MediaType.APPLICATION_JSON)
                        .content("[{\"name\":\"a\"},{\"name\":\" \",\"amount\":-1}]"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[?(@.field == 'items[1].name')].code").value("NOT_BLANK"))
                .andExpect(jsonPath("$.errors[?(@.field == 'items[1].amount')].code").value("DECIMAL_MIN"));
    }

    @Test // L-A: the decimal constraints work on type arguments (List<@Amount BigDecimal>)
    void constraintOnTypeArgument_isValidatedPerElement() throws Exception {
        mvc.perform(post(ITEMS + "/amounts").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amounts\":[1.5,0.00001,2]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.length()").value(1))
                .andExpect(jsonPath("$.errors[0].field").value("amounts[1]"))
                .andExpect(jsonPath("$.errors[0].code").value("AMOUNT"));
        mvc.perform(post(ITEMS + "/amounts").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amounts\":[1.5,2]}"))
                .andExpect(status().isOk());
    }

    @Test // L9: a constraint without its own text gets the generic invalid-value text, never the key
    void constraintWithoutText_usesGenericText() throws Exception {
        mvc.perform(get(ITEMS + "/check").param("count", "1").param("delta", "5").header("X-Check", "x"))
                .andExpect(jsonPath("$.errors[0].code").value("NEGATIVE"))
                .andExpect(jsonPath("$.errors[0].message").value("The value is invalid."));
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
                .andExpect(absent("$", "errors"));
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

    private ResultActions errorPage(int status) throws Exception {
        return mvc.perform(get("/error").requestAttr(RequestDispatcher.ERROR_STATUS_CODE, status)
                .requestAttr(RequestDispatcher.ERROR_REQUEST_URI, "/api/v1/original")
                .requestAttr(RequestDispatcher.ERROR_EXCEPTION, new IllegalStateException("outside MVC")));
    }

    private ResultActions unchecked(String body) throws Exception {
        return mvc.perform(post(ITEMS + "/unchecked").contentType(MediaType.APPLICATION_JSON).content(body));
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
