package de.tiktak.grocman.i18n.api;

import static de.tiktak.grocman.testsupport.JsonAssertions.absent;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.text.MessageResolver;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.TestUsers;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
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

/**
 * W25.1, W25.2, Q-I18N-5, API-BASE {@code /i18n/texts}: the maintenance table with its filters, saving several texts
 * all or nothing, the placeholder and pattern checks, optimistic locking and reset. Uses the keys of
 * {@code i18n/i18ntest_*.properties}.
 */
@IntegrationTest
@Import(TextFixtures.class)
class TextMaintenanceIT {

    static final String TEXTS = "/api/v1/i18n/texts";
    private static final RequestPostProcessor ADMIN = TestUsers.withPermissions(Permission.SETTINGS_ADMIN);
    private static final String CHILL = "web.i18nTest.chill";
    /** The area of the test texts: shipped texts of the application must not change what a search finds. */
    private static final String AREA = "i18nTest";
    private static final String ITEMS = "web.i18nTest.items";
    private static final String PLAIN = "web.i18nTest.plain";
    private static final String TEST_LANGUAGE = "xf";

    @Autowired
    private MockMvc mvc;
    @Autowired
    private TextFixtures fixtures;
    @Autowired
    private MessageResolver messages;
    @Autowired
    private JsonMapper json;

    @AfterEach
    void restore() {
        fixtures.restore(TEST_LANGUAGE);
    }

    // --- W25.1 table and filters ----------------------------------------------------------------------------------

    @Test // W25.1: search in key and text ignores case on every database, umlauts included
    void search_ignoresCase_alsoForUmlauts() throws Exception {
        list(Map.of("search", "KÜHLEN", "scope", "web", "area", AREA))
                .andExpect(jsonPath("$.content[*].key", contains(CHILL)))
                .andExpect(jsonPath("$.totalElements").value(1));
        list(Map.of("search", "i18ntest.CHILL")).andExpect(jsonPath("$.content[*].key", contains(CHILL)));
        list(Map.of("search", "kuhlen", "scope", "web", "area", AREA)).andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test // W25.1, W25.2: every shown language as a cell with status, English first
    void row_hasACellPerLanguage_withStatus() throws Exception {
        list(Map.of("search", CHILL, "language", "de"))
                .andExpect(jsonPath("$.content[0].texts[*].language", contains("de")))
                .andExpect(jsonPath("$.content[0].texts[0].text").value("Kühlen ab"))
                .andExpect(jsonPath("$.content[0].texts[0].defaultText").value("Kühlen ab"))
                .andExpect(jsonPath("$.content[0].texts[0].status").value("DEFAULT"));
        list(Map.of("search", CHILL))
                .andExpect(jsonPath("$.content[0].texts[0].language").value("en"))
                .andExpect(jsonPath("$.content[0].texts[*].language", hasItem("de")));
    }

    @Test // W25.1: scope (with "common", D2) and area
    void filterByScopeAndArea() throws Exception {
        list(Map.of("scope", "common", "area", "i18nTest"))
                .andExpect(jsonPath("$.content[*].key", contains("common.i18nTest.shared")));
        list(Map.of("scope", "server", "area", "error", "size", "500"))
                .andExpect(jsonPath("$.content[*].key", everyItem(startsWith("server.error."))))
                .andExpect(jsonPath("$.content[*].key", hasItem("server.error.LANGUAGE_NOT_FOUND")));
        list(Map.of("scope", "elsewhere")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("scope"));
        list(Map.of("language", "zz")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_LANGUAGE_UNKNOWN));
    }

    @Test // M1-B0 (8), W25.1: the areas the filters take, with their number of keys, sorted by scope and area
    void areas_withTheirNumberOfKeys() throws Exception {
        JsonNode areas = json.readTree(mvc.perform(get(TEXTS + "/areas").with(ADMIN)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
        List<String> names = new ArrayList<>();
        Map<String, Long> counts = new HashMap<>();
        for (JsonNode area : areas) {
            String name = area.get("scope").asString() + "." + area.get("area").asString();
            names.add(name);
            counts.put(name, area.get("keyCount").asLong());
        }
        List<String> scopeOrder = List.of("web", "android", "server", "common");
        assertThat(names).doesNotHaveDuplicates()
                .contains("web.login", "android.i18nTest", "server.error", "common.enum")
                .isSortedAccordingTo(Comparator.comparing((String name) -> scopeOrder.indexOf(name.split("\\.")[0]))
                        .thenComparing(name -> name.split("\\.")[1]));
        assertThat(counts).containsEntry("web.i18nTest", 3L).containsEntry("common.i18nTest", 1L)
                .containsEntry("android.i18nTest", 1L).containsEntry("server.i18nTest", 1L);

        long serverErrors = json.readTree(list(Map.of("scope", "server", "area", "error", "size", "1"))
                .andReturn().getResponse().getContentAsString()).get("totalElements").asLong();
        assertThat(counts).containsEntry("server.error", serverErrors);
    }

    @Test // W25.1, W25.2: "only missing" and "only modified" per shown language; status missing
    void filterMissingAndModified() throws Exception {
        createLanguage(TEST_LANGUAGE);
        save(entry(PLAIN, TEST_LANGUAGE, "Xf plain", null)).andExpect(status().isOk());
        save(entry(CHILL, "de", "Kühl ab", version(CHILL, "de"))).andExpect(status().isOk());

        list(Map.of("scope", "web", "area", "i18nTest", "language", TEST_LANGUAGE, "missing", "true"))
                .andExpect(jsonPath("$.content[*].key", contains(CHILL, ITEMS)))
                .andExpect(jsonPath("$.content[0].texts[0].status").value("MISSING"))
                .andExpect(absent("$.content[0].texts[0]", "text"));
        list(Map.of("scope", "web", "area", "i18nTest", "language", "de", "modified", "true"))
                .andExpect(jsonPath("$.content[*].key", contains(CHILL)))
                .andExpect(jsonPath("$.content[0].texts[0].status").value("MODIFIED"))
                .andExpect(jsonPath("$.content[0].texts[0].defaultText").value("Kühlen ab"));
        list(Map.of("scope", "web", "area", "i18nTest", "language", TEST_LANGUAGE, "modified", "true"))
                .andExpect(jsonPath("$.content[*].key", contains(PLAIN)));
    }

    @Test // API-C-4: paged by key, sortable only by key
    void pagingAndSorting() throws Exception {
        list(Map.of("scope", "web", "area", "i18nTest", "size", "2", "page", "1"))
                .andExpect(jsonPath("$.content[*].key", contains(PLAIN)))
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.page").value(1));
        list(Map.of("scope", "web", "area", "i18nTest", "sort", "key,desc"))
                .andExpect(jsonPath("$.content[*].key", contains(PLAIN, ITEMS, CHILL)));
        list(Map.of("sort", "text")).andExpect(status().isBadRequest());
    }

    // --- W25.1 save ----------------------------------------------------------------------------------------------

    @Test // W25.1, W25.5: saved texts take effect at once; equal to the default means "default" again
    void save_changesTexts_andTheyTakeEffect() throws Exception {
        save(entry(CHILL, "de", "Kühl ab", version(CHILL, "de")), entry(PLAIN, "en", "Plain English", version(PLAIN, "en")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.texts[0].status").value("MODIFIED"))
                .andExpect(jsonPath("$.texts[0].text").value("Kühl ab"))
                .andExpect(jsonPath("$.texts[1].language").value("en"))
                .andExpect(jsonPath("$.texts[1].status").value("MODIFIED"));
        assertThat(messages.resolve(CHILL, Locale.GERMAN)).isEqualTo("Kühl ab");
        assertThat(messages.resolve(PLAIN, Locale.ENGLISH)).isEqualTo("Plain English");

        save(entry(CHILL, "de", "Kühlen ab", version(CHILL, "de"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.texts[0].status").value("DEFAULT"));
    }

    @Test // W25.1: a missing text is created without version
    void save_createsAMissingText() throws Exception {
        createLanguage(TEST_LANGUAGE);
        save(entry(ITEMS, TEST_LANGUAGE, "{1}: {0}", null)).andExpect(status().isOk())
                .andExpect(jsonPath("$.texts[0].status").value("MODIFIED"))
                .andExpect(jsonPath("$.texts[0].version").value(0))
                .andExpect(absent("$.texts[0]", "defaultText"));
        assertThat(messages.resolve(ITEMS, Locale.forLanguageTag(TEST_LANGUAGE), 3, "box")).isEqualTo("box: 3");
    }

    @Test // W25.1: all or nothing, one field error per offending entry
    void save_isAllOrNothing_withAFieldErrorPerEntry() throws Exception {
        save(entry(CHILL, "de", "Kühl ab", version(CHILL, "de")),
                entry(ITEMS, "de", "{0} Stück", version(ITEMS, "de")),
                entry("web.i18nTest.unknown", "de", "x", null),
                entry(PLAIN, "zz", "x", null),
                entry(CHILL, "de", "Doppelt", version(CHILL, "de")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ErrorCodes.VALIDATION_FAILED))
                .andExpect(jsonPath("$.errors", hasSize(4)))
                .andExpect(jsonPath("$.errors[0].field").value("texts[1].text"))
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_PLACEHOLDER_MISMATCH))
                .andExpect(jsonPath("$.errors[0].message").value(containsString("{0}, {1}")))
                .andExpect(jsonPath("$.errors[1].field").value("texts[2].key"))
                .andExpect(jsonPath("$.errors[1].code").value(ErrorCodes.FIELD_TEXT_KEY_UNKNOWN))
                .andExpect(jsonPath("$.errors[2].field").value("texts[3].language"))
                .andExpect(jsonPath("$.errors[2].code").value(ErrorCodes.FIELD_LANGUAGE_UNKNOWN))
                .andExpect(jsonPath("$.errors[3].field").value("texts[4]"))
                .andExpect(jsonPath("$.errors[3].code").value(ErrorCodes.FIELD_TEXT_DUPLICATE));
        assertThat(messages.resolve(CHILL, Locale.GERMAN)).isEqualTo("Kühlen ab");
        list(Map.of("search", CHILL, "language", "de")).andExpect(jsonPath("$.content[0].texts[0].status").value("DEFAULT"));
    }

    @Test // Q-I18N-5: placeholders checked against the English text, also when English itself is edited
    void placeholders_mustMatchEnglish() throws Exception {
        save(entry(ITEMS, "en", "{0} items", version(ITEMS, "en")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_PLACEHOLDER_MISMATCH));
        save(entry(PLAIN, "de", "Text {0}", version(PLAIN, "de")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_PLACEHOLDERS_NOT_ALLOWED));
        save(entry(ITEMS, "de", "In {1}: {0} Stück", version(ITEMS, "de"))).andExpect(status().isOk());
    }

    @Test // Q-I18N-5: a stray brace is refused; a single quote is an ordinary character
    void brokenPattern_isRefused_quotesAreFine() throws Exception {
        save(entry(PLAIN, "de", "Text { offen", version(PLAIN, "de")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("texts[0].text"))
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_TEXT_PATTERN_INVALID));
        save(entry(ITEMS, "de", "{0} Stück in '{1}'", version(ITEMS, "de"))).andExpect(status().isOk());
        assertThat(messages.resolve(ITEMS, Locale.GERMAN, 2, "Kiste")).isEqualTo("2 Stück in 'Kiste'");
    }

    @Test // W25.1: empty texts, too long texts, NUL and missing fields are field errors
    void invalidEntries_areFieldErrors() throws Exception {
        save(entry(PLAIN, "de", " ", version(PLAIN, "de")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("texts[0].text"))
                .andExpect(jsonPath("$.errors[0].code").value("NOT_BLANK"));
        // M1-B0 (5): nothing but invisible characters is blank too, with the same code
        save(entry(PLAIN, "de", "\u200B\u00A0\u2060", version(PLAIN, "de")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("texts[0].text"))
                .andExpect(jsonPath("$.errors[0].code").value("NOT_BLANK"));
        save(entry(PLAIN, "de", "x".repeat(4001), version(PLAIN, "de")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].code").value("SIZE"));
        save(entry(PLAIN, "de", "nul\u0000", version(PLAIN, "de")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].code").value("STORABLE_TEXT"));
        mvc.perform(patch(TEXTS).with(ADMIN).contentType(MediaType.APPLICATION_JSON).content("{\"texts\":[]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("texts"));
    }

    @Test // API-C-6, Q-NF-2: a version per text; outdated, or created meanwhile, is 409 and nothing is saved
    void outdatedVersion_isAConflict() throws Exception {
        String current = version(PLAIN, "de");
        save(entry(PLAIN, "de", "Erste Änderung", current)).andExpect(status().isOk());
        save(entry(CHILL, "de", "Kühl ab", version(CHILL, "de")), entry(PLAIN, "de", "Zweite Änderung", current))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCodes.CONCURRENT_MODIFICATION));
        assertThat(messages.resolve(CHILL, Locale.GERMAN)).isEqualTo("Kühlen ab");
        assertThat(messages.resolve(PLAIN, Locale.GERMAN)).isEqualTo("Erste Änderung");

        createLanguage(TEST_LANGUAGE);
        save(entry(PLAIN, TEST_LANGUAGE, "Xf", "0")).andExpect(status().isConflict());
    }

    @Test // M1-B0 (6), API-C-6: creating a text (no version) that someone else created meanwhile is 409, not 400
    void creatingATextThatExistsMeanwhile_isAConflict() throws Exception {
        save(entry(CHILL, "de", "Kühl ab", version(CHILL, "de")), entry(PLAIN, "de", "Angelegt", null))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCodes.CONCURRENT_MODIFICATION));
        assertThat(messages.resolve(CHILL, Locale.GERMAN)).isEqualTo("Kühlen ab");
    }

    // --- W25.2 reset ---------------------------------------------------------------------------------------------

    @Test // W25.2: back to the shipped default; without one the text is removed (missing)
    void reset_goesBackToTheDefault_orRemoves() throws Exception {
        createLanguage(TEST_LANGUAGE);
        save(entry(CHILL, "de", "Kühl ab", version(CHILL, "de")), entry(PLAIN, TEST_LANGUAGE, "Xf", null))
                .andExpect(status().isOk());

        reset(Map.of("key", CHILL, "language", "de", "version", Long.valueOf(version(CHILL, "de"))),
                Map.of("key", PLAIN, "language", TEST_LANGUAGE, "version", Long.valueOf(version(PLAIN, TEST_LANGUAGE))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.texts[0].text").value("Kühlen ab"))
                .andExpect(jsonPath("$.texts[0].status").value("DEFAULT"))
                .andExpect(jsonPath("$.texts[1].status").value("MISSING"));
        assertThat(messages.resolve(CHILL, Locale.GERMAN)).isEqualTo("Kühlen ab");
        assertThat(messages.resolve(PLAIN, Locale.forLanguageTag(TEST_LANGUAGE))).isEqualTo("Plain text");

        reset(Map.of("key", PLAIN, "language", TEST_LANGUAGE, "version", 0L)).andExpect(status().isConflict());
        reset(Map.of("key", CHILL, "language", "de", "version", 99L)).andExpect(status().isConflict());
        // M1-B0 (6), API-C-6: a missing version is a validation error on the field, not a conflict
        reset(Map.of("key", CHILL, "language", "de"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("texts[0].version"));
        reset(Map.of("key", "web.i18nTest.unknown", "language", "de", "version", 0L))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_TEXT_KEY_UNKNOWN));
    }

    @Test // W25.1, W25.2 (review H2): language codes are canonicalised like everywhere else
    void languageCodes_inAnyCase_areCanonicalised() throws Exception {
        save(entry(PLAIN, "DE", "Schlicht", version(PLAIN, "de"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.texts[0].language").value("de"));
        reset(Map.of("key", PLAIN, "language", "De", "version", Long.valueOf(version(PLAIN, "de"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.texts[0].language").value("de"))
                .andExpect(jsonPath("$.texts[0].text").value("Einfacher Text"));
    }

    // --- permissions ---------------------------------------------------------------------------------------------

    @Test // Q-SEC-5, API-C-11: SETTINGS_ADMIN for every maintenance endpoint
    void maintenance_needsSettingsAdmin() throws Exception {
        mvc.perform(get(TEXTS)).andExpect(status().isUnauthorized());
        mvc.perform(get(TEXTS).with(TestUsers.withPermissions(Permission.USER_ADMIN))).andExpect(status().isForbidden());
        mvc.perform(get(TEXTS + "/areas").with(TestUsers.withPermissions(Permission.USER_ADMIN)))
                .andExpect(status().isForbidden());
        RequestPostProcessor reader = TestUsers.withPermissions(Permission.STOCK_READ);
        mvc.perform(patch(TEXTS).with(reader).contentType(MediaType.APPLICATION_JSON)
                .content(body(Map.of("texts", List.of(entry(PLAIN, "de", "x", "0")))))).andExpect(status().isForbidden());
        mvc.perform(post(TEXTS + "/reset").with(reader).contentType(MediaType.APPLICATION_JSON)
                .content(body(Map.of("texts", List.of(Map.of("key", PLAIN, "language", "de", "version", 0L))))))
                .andExpect(status().isForbidden());
        mvc.perform(get(TEXTS + "/export").with(reader).param("language", "de").param("format", "json"))
                .andExpect(status().isForbidden());
        mvc.perform(post(TEXTS + "/import").with(reader).param("language", "de")
                .contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isForbidden());
    }

    // --- helpers -------------------------------------------------------------------------------------------------

    private ResultActions list(Map<String, String> parameters) throws Exception {
        var request = get(TEXTS).with(ADMIN).header(HttpHeaders.ACCEPT_LANGUAGE, "en");
        parameters.forEach(request::param);
        return mvc.perform(request);
    }

    private ResultActions save(Object... entries) throws Exception {
        return mvc.perform(patch(TEXTS).with(ADMIN).contentType(MediaType.APPLICATION_JSON)
                .content(body(Map.of("texts", List.of(entries)))));
    }

    private ResultActions reset(Object... entries) throws Exception {
        return mvc.perform(post(TEXTS + "/reset").with(ADMIN).contentType(MediaType.APPLICATION_JSON)
                .content(body(Map.of("texts", List.of(entries)))));
    }

    static Map<String, Object> entry(String key, String language, String text, String version) {
        Map<String, Object> entry = new HashMap<>(Map.of("key", key, "language", language, "text", text));
        if (version != null) {
            entry.put("version", Long.valueOf(version));
        }
        return entry;
    }

    private String version(String key, String language) throws Exception {
        String response = mvc.perform(get(TEXTS).with(ADMIN).param("search", key).param("language", language))
                .andReturn().getResponse().getContentAsString();
        List<String> versions = new ArrayList<>();
        for (JsonNode row : json.readTree(response).get("content")) {
            if (row.get("key").asString().equals(key)) {
                versions.add(row.get("texts").get(0).get("version").asString());
            }
        }
        return versions.getFirst();
    }

    private void createLanguage(String code) throws Exception {
        mvc.perform(post(LanguageIT.LANGUAGES).with(ADMIN).contentType(MediaType.APPLICATION_JSON)
                        .content(body(Map.of("code", code, "name", "Test " + code, "active", true))))
                .andExpect(status().isCreated());
    }

    private String body(Object value) {
        return json.writeValueAsString(value);
    }
}
