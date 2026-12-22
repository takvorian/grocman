package de.tiktak.grocman.i18n.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.TestSession;
import de.tiktak.grocman.testsupport.TestUsers;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Q-I18N-3, Q-SEC-1, W25.5, API-BASE {@code GET /i18n/{locale}?scope=}: delivery of the texts to web and app. */
@IntegrationTest
@Import(TextFixtures.class)
class TextDeliveryIT {

    private static final String I18N = "/api/v1/i18n/";
    private static final RequestPostProcessor ADMIN = TestUsers.withPermissions(Permission.SETTINGS_ADMIN);
    private static final RequestPostProcessor SIGNED_IN = TestUsers.withPermissions();
    private static final String TEST_LANGUAGE = "xg";

    @Autowired
    private MockMvc mvc;
    @Autowired
    private TestUsers users;
    @Autowired
    private TextFixtures fixtures;
    @Autowired
    private JsonMapper json;

    @AfterEach
    void restore() {
        fixtures.restore(TEST_LANGUAGE);
    }

    @Test // Q-I18N-3, D2: the scope plus common., never server. or the other scope
    void signedIn_getsTheScopeAndCommon() throws Exception {
        JsonNode web = texts("de", "web", SIGNED_IN);
        assertThat(web.get("web.i18nTest.chill").asString()).isEqualTo("Kühlen ab");
        assertThat(web.get("web.login.testTitle").asString()).isEqualTo("Test-Anmeldung");
        assertThat(web.get("common.i18nTest.shared").asString()).isEqualTo("Gemeinsame Bezeichnung");
        assertThat(web.get("common.enum.Permission.STOCK_READ").asString()).isEqualTo("Bestand ansehen");
        assertThat(web.propertyNames()).allMatch(key -> key.startsWith("web.") || key.startsWith("common."));

        JsonNode android = texts("en", "android", SIGNED_IN);
        assertThat(android.get("android.i18nTest.label").asString()).isEqualTo("App label");
        assertThat(android.propertyNames()).allMatch(key -> key.startsWith("android.") || key.startsWith("common."))
                .contains("common.app.testName");
    }

    @Test // Q-SEC-1: without sign-in only the texts of the sign-in page
    void anonymous_getsOnlyTheSignInPage() throws Exception {
        JsonNode web = texts("de", "web", request -> request);
        assertThat(web.propertyNames()).isNotEmpty()
                .allMatch(key -> key.startsWith("web.login.") || key.startsWith("common.app."))
                .contains("web.login.testTitle", "common.app.testName");
        JsonNode android = texts("de", "android", request -> request);
        assertThat(android.propertyNames()).isNotEmpty()
                .allMatch(key -> key.startsWith("android.login.") || key.startsWith("common.app."))
                .contains("android.login.testTitle", "common.app.testName");
    }

    @Test // Q-I18N-3: strong ETag, 304, revalidation and no shared caching; anonymous and signed-in tags differ
    void entityTag_conditionalRequest_andCacheHeaders() throws Exception {
        MockHttpServletResponse full = mvc.perform(get(I18N + "de").param("scope", "web").with(SIGNED_IN))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("no-cache")))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("private")))
                .andExpect(header().stringValues(HttpHeaders.VARY, org.hamcrest.Matchers.hasItems(
                        containsString(HttpHeaders.COOKIE), containsString(HttpHeaders.AUTHORIZATION))))
                .andExpect(header().string(HttpHeaders.CONTENT_LANGUAGE, "de"))
                .andReturn().getResponse();
        String fullTag = full.getHeader(HttpHeaders.ETAG);
        assertThat(fullTag).matches("^\"[0-9a-f]{64}\"$");

        mvc.perform(get(I18N + "de").param("scope", "web").with(SIGNED_IN).header(HttpHeaders.IF_NONE_MATCH, fullTag))
                .andExpect(status().isNotModified())
                .andExpect(header().string(HttpHeaders.ETAG, fullTag))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("no-cache")))
                .andExpect(content().string(""));

        String anonymousTag = mvc.perform(get(I18N + "de").param("scope", "web").header(HttpHeaders.IF_NONE_MATCH,
                        fullTag))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("private")))
                .andReturn().getResponse().getHeader(HttpHeaders.ETAG);
        assertThat(anonymousTag).isNotEqualTo(fullTag);
        mvc.perform(get(I18N + "de").param("scope", "web").with(SIGNED_IN).header(HttpHeaders.IF_NONE_MATCH,
                anonymousTag)).andExpect(status().isOk());
    }

    @Test // M1-B0 (16), Q-I18N-3: the contract shows If-None-Match, the 304 and the ETag of both answers
    void contract_showsTheConditionalRequest() throws Exception {
        JsonNode operation = json.readTree(mvc.perform(get("/v3/api-docs").with(SIGNED_IN))
                .andReturn().getResponse().getContentAsString()).at("/paths/~1api~1v1~1i18n~1{locale}/get");
        assertThat(operation.get("parameters").valueStream()
                .filter(parameter -> parameter.get("in").asString().equals("header"))
                .map(parameter -> parameter.get("name").asString())).containsExactly(HttpHeaders.IF_NONE_MATCH);
        for (String status : List.of("200", "304")) {
            assertThat(operation.at("/responses/" + status + "/headers").propertyNames())
                    .contains(HttpHeaders.ETAG, HttpHeaders.CONTENT_LANGUAGE);
        }
    }

    @Test // W25.5: an edited text is in the next load, with a new ETag
    void editedText_isVisibleOnTheNextLoad() throws Exception {
        MockHttpServletResponse before = mvc.perform(get(I18N + "de").param("scope", "web").with(SIGNED_IN))
                .andReturn().getResponse();
        String version = json.readTree(mvc.perform(get(TextMaintenanceIT.TEXTS).with(ADMIN)
                        .param("search", "web.i18nTest.chill").param("language", "de"))
                .andReturn().getResponse().getContentAsString()).get("content").get(0).get("texts").get(0)
                .get("version").asString();
        mvc.perform(patch(TextMaintenanceIT.TEXTS).with(ADMIN).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("texts", List.of(TextMaintenanceIT.entry(
                                "web.i18nTest.chill", "de", "Kühlen ab heute", version))))))
                .andExpect(status().isOk());

        mvc.perform(get(I18N + "de").param("scope", "web").with(SIGNED_IN)
                        .header(HttpHeaders.IF_NONE_MATCH, before.getHeader(HttpHeaders.ETAG)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$['web.i18nTest.chill']").value("Kühlen ab heute"));
    }

    @Test // Q-I18N-3, Q-I18N-5: a missing text is filled with English, so the client needs no fallback
    void missingTexts_areFilledFromEnglish() throws Exception {
        mvc.perform(post(LanguageIT.LANGUAGES).with(ADMIN).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("code", TEST_LANGUAGE, "name", "Xg", "active", true))))
                .andExpect(status().isCreated());
        mvc.perform(patch(TextMaintenanceIT.TEXTS).with(ADMIN).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("texts", List.of(TextMaintenanceIT.entry(
                                "web.i18nTest.plain", TEST_LANGUAGE, "Xg plain", null))))))
                .andExpect(status().isOk());

        JsonNode texts = texts(TEST_LANGUAGE, "web", SIGNED_IN);
        assertThat(texts.get("web.i18nTest.plain").asString()).isEqualTo("Xg plain");
        assertThat(texts.get("web.i18nTest.chill").asString()).isEqualTo("Chill from");
        assertThat(texts.propertyNames()).hasSameSizeAs(texts("en", "web", SIGNED_IN).propertyNames());
    }

    @Test // Q-I18N-3: a region falls back to its base language; unknown and inactive languages are 404
    void languageResolution() throws Exception {
        mvc.perform(get(I18N + "de-AT").param("scope", "web").with(SIGNED_IN))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_LANGUAGE, "de"))
                .andExpect(jsonPath("$['web.i18nTest.chill']").value("Kühlen ab"));
        mvc.perform(get(I18N + "ja").param("scope", "web"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(ErrorCodes.LANGUAGE_NOT_FOUND));
        mvc.perform(get(I18N + "not-a-language").param("scope", "web")).andExpect(status().isNotFound());

        mvc.perform(post(LanguageIT.LANGUAGES).with(ADMIN).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("code", TEST_LANGUAGE, "name", "Xg", "active", false))))
                .andExpect(status().isCreated());
        mvc.perform(get(I18N + TEST_LANGUAGE).param("scope", "web").with(SIGNED_IN))
                .andExpect(status().isNotFound());
    }

    @Test // Q-I18N-3: scope is required and only web or android; server texts are never delivered
    void scope_isRequired_andOnlyAClientScope() throws Exception {
        mvc.perform(get(I18N + "en"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("scope"))
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_REQUIRED));
        for (String scope : List.of("server", "common", "WEB")) {
            mvc.perform(get(I18N + "en").param("scope", scope).with(SIGNED_IN))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_INVALID));
        }
    }

    @Test // Q-SEC-1: a real session (cookie) gets everything, the same client before sign-in only the sign-in page
    void realSession_getsEverything() throws Exception {
        TestSession session = users.loginWithPermissions();
        assertThat(texts("de", "web", session).has("web.i18nTest.chill")).isTrue();
        assertThat(texts("de", "web", users.anonymous()).has("web.i18nTest.chill")).isFalse();
    }

    private JsonNode texts(String language, String scope, RequestPostProcessor user) throws Exception {
        String body = mvc.perform(get(I18N + language).param("scope", scope).with(user))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andReturn().getResponse().getContentAsString();
        return json.readTree(body);
    }
}
