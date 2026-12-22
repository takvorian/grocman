package de.tiktak.grocman.i18n.api;

import static de.tiktak.grocman.testsupport.JsonAssertions.absent;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.text.MessageResolver;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.TestSession;
import de.tiktak.grocman.testsupport.TestUsers;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** W25.3, Q-I18N-5, API-BASE {@code /i18n/languages}: languages, default language, progress, permissions. */
@IntegrationTest
@Import(TextFixtures.class)
class LanguageIT {

    static final String LANGUAGES = "/api/v1/i18n/languages";
    private static final RequestPostProcessor ADMIN = TestUsers.withPermissions(Permission.SETTINGS_ADMIN);
    /** Language codes created by these tests; removed after each. */
    private static final String[] TEST_LANGUAGES = {"xa", "xb-BB", "xc", "xd", "xe"};

    @Autowired
    private MockMvc mvc;
    @Autowired
    private TestUsers users;
    @Autowired
    private TextFixtures fixtures;
    @Autowired
    private MessageResolver messages;
    @Autowired
    private JsonMapper json;

    @AfterEach
    void restore() {
        fixtures.restore(TEST_LANGUAGES);
    }

    @Test // API-BASE: public, the sign-in page needs it; English is the default of the test installation
    void languages_arePublic() throws Exception {
        mvc.perform(get(LANGUAGES).param("size", "500").param("sort", "code"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[?(@.code == 'en')].defaultLanguage").value(true))
                .andExpect(jsonPath("$.content[?(@.code == 'en')].name").value("English"))
                .andExpect(jsonPath("$.content[?(@.code == 'de')].name").value("Deutsch"))
                .andExpect(jsonPath("$.content[?(@.code == 'de')].active").value(true))
                .andExpect(jsonPath("$.content[?(@.code == 'de')].shipped").value(true)); // M1-B0 (15)
    }

    @Test // W25.3: add with code in any case, stored canonically, never default
    void add_storesTheCanonicalCode() throws Exception {
        mvc.perform(post(LANGUAGES).with(ADMIN).contentType(MediaType.APPLICATION_JSON)
                        .content(body(Map.of("code", "XB-bb", "name", "  Testisch ", "active", false))))
                .andExpect(status().isCreated())
                .andExpect(header().string(HttpHeaders.LOCATION, LANGUAGES + "/xb-BB"))
                .andExpect(jsonPath("$.code").value("xb-BB"))
                .andExpect(jsonPath("$.name").value("Testisch"))
                .andExpect(jsonPath("$.active").value(false))
                .andExpect(jsonPath("$.defaultLanguage").value(false))
                .andExpect(jsonPath("$.shipped").value(false))
                .andExpect(jsonPath("$.version").value(0));
    }

    @Test // W25.3, API-BASE (review H3, N4): the Location of a new language is its maintenance read
    void createdLanguage_canBeRead() throws Exception {
        create("xc", false);
        mvc.perform(get(LANGUAGES + "/XC").with(ADMIN)).andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("xc"))
                .andExpect(jsonPath("$.name").value("Test xc"))
                .andExpect(jsonPath("$.active").value(false))
                .andExpect(jsonPath("$.version").value(0));
        mvc.perform(get(LANGUAGES + "/zz").with(ADMIN)).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(ErrorCodes.LANGUAGE_NOT_FOUND));
        mvc.perform(get(LANGUAGES + "/de").with(users.anonymous())).andExpect(status().isUnauthorized());
        mvc.perform(get(LANGUAGES + "/de").with(TestUsers.withPermissions())).andExpect(status().isForbidden());
    }

    @Test // API-BASE, Q-SEC-1 (review H7): the public list has the active languages without versions
    void publicList_hasActiveLanguagesOnly_maintenanceListAll() throws Exception {
        create("xc", false);
        mvc.perform(get(LANGUAGES).param("size", "500"))
                .andExpect(jsonPath("$.content[*].code", not(hasItem("xc"))))
                .andExpect(absent("$.content[0]", "version"));
        mvc.perform(get(LANGUAGES + "/maintenance").with(ADMIN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[?(@.code == 'xc')].active").value(false))
                .andExpect(jsonPath("$.content[?(@.code == 'xc')].version").value(0));
        mvc.perform(get(LANGUAGES + "/maintenance").with(TestUsers.withPermissions()))
                .andExpect(status().isForbidden());
    }

    @Test // W25.3
    void add_existingCode_isAConflict() throws Exception {
        mvc.perform(post(LANGUAGES).with(ADMIN).contentType(MediaType.APPLICATION_JSON)
                        .content(body(Map.of("code", "DE", "name", "Deutsch", "active", true))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCodes.LANGUAGE_EXISTS))
                .andExpect(jsonPath("$.errors[0].field").value("code")) // M1-B0 (4)
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_LANGUAGE_EXISTS));
    }

    @Test // W25.3, API-C-5
    void add_invalidValues_areFieldErrors() throws Exception {
        mvc.perform(post(LANGUAGES).with(ADMIN).contentType(MediaType.APPLICATION_JSON)
                        .content(body(Map.of("code", "zh-Hant", "name", "x", "active", true))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("code"))
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_LANGUAGE_CODE_INVALID));
        mvc.perform(post(LANGUAGES).with(ADMIN).contentType(MediaType.APPLICATION_JSON)
                        .content(body(Map.of("code", "xa", "name", " ", "active", true))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("name"))
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_REQUIRED));
        mvc.perform(post(LANGUAGES).with(ADMIN).contentType(MediaType.APPLICATION_JSON)
                        .content(body(Map.of("code", "xa", "name", "x"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("active"))
                .andExpect(jsonPath("$.errors[0].code").value("NOT_NULL"));
    }

    @Test // Q-I18N-5, API-C-5: an active language is negotiated at once, a deactivated one no longer
    void activeFlag_controlsNegotiation() throws Exception {
        create("xe", true);
        assertThat(messages.supportedLocales()).contains(Locale.forLanguageTag("xe"));
        mvc.perform(get("/api/v1/i18n/zz").param("scope", "web").header(HttpHeaders.ACCEPT_LANGUAGE, "xe"))
                .andExpect(status().isNotFound())
                .andExpect(header().string(HttpHeaders.CONTENT_LANGUAGE, "xe"));

        update("xe", Map.of("name", "Xe", "active", false, "defaultLanguage", false))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false))
                .andExpect(jsonPath("$.version").value(1));
        assertThat(messages.supportedLocales()).doesNotContain(Locale.forLanguageTag("xe"));
        mvc.perform(get("/api/v1/i18n/zz").param("scope", "web").header(HttpHeaders.ACCEPT_LANGUAGE, "xe"))
                .andExpect(header().string(HttpHeaders.CONTENT_LANGUAGE, "en"));
    }

    @Test // W25.3: one default language, active, moved rather than removed
    void defaultLanguage_canBeMoved_butNotRemoved() throws Exception {
        create("xc", true);
        update("xc", Map.of("name", "Xc", "active", true, "defaultLanguage", true))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.defaultLanguage").value(true));
        assertThat(language("en").get("defaultLanguage").asBoolean()).isFalse();

        update("xc", Map.of("name", "Xc", "active", true, "defaultLanguage", false))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value(ErrorCodes.LANGUAGE_DEFAULT_REQUIRED));
        update("xc", Map.of("name", "Xc", "active", false, "defaultLanguage", true))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value(ErrorCodes.LANGUAGE_DEFAULT_REQUIRED));
        mvc.perform(delete(LANGUAGES + "/xc").with(ADMIN).header(HttpHeaders.IF_MATCH, version("xc")))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value(ErrorCodes.LANGUAGE_DEFAULT_REQUIRED));

        update("en", Map.of("name", "English", "active", true, "defaultLanguage", true))
                .andExpect(status().isOk());
        assertThat(language("xc").get("defaultLanguage").asBoolean()).isFalse();
        assertThat(language("en").get("defaultLanguage").asBoolean()).isTrue();
    }

    @Test // W25.3: an inactive language cannot become default
    void inactiveLanguage_cannotBecomeDefault() throws Exception {
        create("xc", false);
        update("xc", Map.of("name", "Xc", "active", false, "defaultLanguage", true))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value(ErrorCodes.LANGUAGE_DEFAULT_REQUIRED));
    }

    @Test // Q-I18N-5: English is the fallback
    void english_canNeitherBeDeactivatedNorDeleted() throws Exception {
        update("en", Map.of("name", "English", "active", false, "defaultLanguage", true))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value(ErrorCodes.LANGUAGE_FALLBACK_REQUIRED));
        mvc.perform(delete(LANGUAGES + "/en").with(ADMIN).header(HttpHeaders.IF_MATCH, version("en")))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value(ErrorCodes.LANGUAGE_FALLBACK_REQUIRED));
    }

    @Test // W25.3: a shipped language would come back at the next start; M1-B0 (15): the answers say which are shipped
    void shippedLanguage_cannotBeDeleted() throws Exception {
        create("xc", true);
        mvc.perform(get(LANGUAGES + "/maintenance").with(ADMIN).param("size", "500"))
                .andExpect(jsonPath("$.content[?(@.code == 'de')].shipped").value(true))
                .andExpect(jsonPath("$.content[?(@.code == 'en')].shipped").value(true))
                .andExpect(jsonPath("$.content[?(@.code == 'xc')].shipped").value(false));
        mvc.perform(get(LANGUAGES + "/de").with(ADMIN)).andExpect(jsonPath("$.shipped").value(true));
        mvc.perform(delete(LANGUAGES + "/de").with(ADMIN).header(HttpHeaders.IF_MATCH, version("de")))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value(ErrorCodes.LANGUAGE_SHIPPED));
    }

    @Test // W25.3, API-C-6: delete with If-Match, texts included
    void delete_removesTheLanguageAndItsTexts() throws Exception {
        create("xd", true);
        mvc.perform(patch(TextMaintenanceIT.TEXTS).with(ADMIN).contentType(MediaType.APPLICATION_JSON)
                        .content(body(Map.of("texts", java.util.List.of(Map.of("key", "web.i18nTest.plain",
                                "language", "xd", "text", "Xd text"))))))
                .andExpect(status().isOk());

        mvc.perform(delete(LANGUAGES + "/xd").with(ADMIN)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("version"));
        mvc.perform(delete(LANGUAGES + "/xd").with(ADMIN).header(HttpHeaders.IF_MATCH, "\"7\""))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCodes.CONCURRENT_MODIFICATION));
        mvc.perform(delete(LANGUAGES + "/xd").with(ADMIN).header(HttpHeaders.IF_MATCH, "\"" + version("xd") + "\""))
                .andExpect(status().isNoContent());

        mvc.perform(get(LANGUAGES).param("size", "500"))
                .andExpect(jsonPath("$.content[*].code", not(hasItem("xd"))));
        mvc.perform(get(LanguageController.PATH + "/progress").with(ADMIN))
                .andExpect(jsonPath("$.content[*].code", not(hasItem("xd"))));
        mvc.perform(delete(LANGUAGES + "/xd").with(ADMIN).header(HttpHeaders.IF_MATCH, "0"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(ErrorCodes.LANGUAGE_NOT_FOUND));
    }

    @Test // API-C-6, Q-NF-2
    void update_withOutdatedVersion_isAConflict_andIfMatchIsAccepted() throws Exception {
        create("xa", true);
        mvc.perform(put(LANGUAGES + "/xa").with(ADMIN).contentType(MediaType.APPLICATION_JSON)
                        .content(body(Map.of("version", 5, "name", "Xa", "active", true, "defaultLanguage", false))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCodes.CONCURRENT_MODIFICATION));
        mvc.perform(put(LANGUAGES + "/xa").with(ADMIN).header(HttpHeaders.IF_MATCH, "\"0\"")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(Map.of("name", "Xa neu", "active", true, "defaultLanguage", false))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Xa neu"));
        mvc.perform(put(LANGUAGES + "/zz").with(ADMIN).contentType(MediaType.APPLICATION_JSON)
                        .content(body(Map.of("version", 0, "name", "Zz", "active", true, "defaultLanguage", false))))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(ErrorCodes.LANGUAGE_NOT_FOUND));
    }

    @Test // W25.3: progress in percent, English first
    void progress_perLanguage() throws Exception {
        create("xa", true);
        mvc.perform(get(LanguageController.PATH + "/progress").with(ADMIN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].code").value("en"))
                .andExpect(jsonPath("$.content[0].percent").value(100))
                .andExpect(jsonPath("$.content[?(@.code == 'de')].percent").value(100))
                .andExpect(jsonPath("$.content[?(@.code == 'xa')].percent").value(0))
                .andExpect(jsonPath("$.content[?(@.code == 'xa')].translated").value(0));
    }

    @Test // Q-SEC-5, API-C-11: maintenance needs SETTINGS_ADMIN
    void maintenance_needsSettingsAdmin() throws Exception {
        TestSession anonymous = users.anonymous();
        String body = body(Map.of("code", "xa", "name", "Xa", "active", true));
        mvc.perform(post(LANGUAGES).with(anonymous).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isUnauthorized());
        mvc.perform(post(LANGUAGES).with(TestUsers.withPermissions(Permission.MASTERDATA_WRITE))
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden());
        mvc.perform(get(LanguageController.PATH + "/progress")).andExpect(status().isUnauthorized());
        mvc.perform(delete(LANGUAGES + "/de").with(TestUsers.withPermissions()).header(HttpHeaders.IF_MATCH, "0"))
                .andExpect(status().isForbidden());
    }

    private void create(String code, boolean active) throws Exception {
        mvc.perform(post(LANGUAGES).with(ADMIN).contentType(MediaType.APPLICATION_JSON)
                        .content(body(Map.of("code", code, "name", "Test " + code, "active", active))))
                .andExpect(status().isCreated());
    }

    private ResultActions update(String code, Map<String, Object> fields) throws Exception {
        Map<String, Object> withVersion = new java.util.HashMap<>(fields);
        withVersion.put("version", Long.valueOf(version(code)));
        return mvc.perform(put(LANGUAGES + "/" + code).with(ADMIN).contentType(MediaType.APPLICATION_JSON)
                .content(body(withVersion)));
    }

    private String version(String code) throws Exception {
        return language(code).get("version").asString();
    }

    private JsonNode language(String code) throws Exception {
        String list = mvc.perform(get(LANGUAGES + "/maintenance").with(ADMIN).param("size", "500")).andReturn()
                .getResponse().getContentAsString();
        for (JsonNode language : json.readTree(list).get("content")) {
            if (language.get("code").asString().equals(code)) {
                return language;
            }
        }
        throw new IllegalStateException("No language " + code);
    }

    private String body(Object value) {
        return json.writeValueAsString(value);
    }
}
