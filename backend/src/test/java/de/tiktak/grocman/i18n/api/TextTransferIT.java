package de.tiktak.grocman.i18n.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.text.MessageResolver;
import de.tiktak.grocman.common.text.PropertiesFormat;
import de.tiktak.grocman.i18n.domain.TextTransferService;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.TestUsers;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** W25.4, Q-I18N-5: export and import per language, as properties and as JSON. */
@IntegrationTest
@Import(TextFixtures.class)
class TextTransferIT {

    private static final String EXPORT = TextMaintenanceIT.TEXTS + "/export";
    private static final String IMPORT = TextMaintenanceIT.TEXTS + "/import";
    private static final RequestPostProcessor ADMIN = TestUsers.withPermissions(Permission.SETTINGS_ADMIN);
    private static final String SOURCE = "xh";
    private static final String TARGET = "xi";
    /** Texts with every character the formats must carry; placeholders as in English. */
    private static final Map<String, String> TRICKY = Map.of(
            "web.i18nTest.chill", "Kühlen ab: Größe = ß \\ Ende",
            "web.i18nTest.items", "{0} Stück\nin {1} # nicht kommentiert",
            "web.i18nTest.plain", "  führende Leerzeichen, Tab\t und 😀");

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
        fixtures.restore(SOURCE, TARGET);
    }

    @Test // W25.4: every key, missing texts empty, UTF-8, as attachment
    void export_containsEveryKey_missingOnesEmpty() throws Exception {
        createLanguage(SOURCE);
        String properties = mvc.perform(get(EXPORT).with(ADMIN).param("language", SOURCE).param("format", "properties"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_TYPE, containsString("text/plain")))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION,
                        containsString("attachment; filename=\"texts_" + SOURCE + ".properties\"")))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        Map<String, String> entries = PropertiesFormat.parse(properties);
        assertThat(entries).containsEntry("web.i18nTest.chill", "").containsEntry("server.error.TEST_RULE", "");

        String german = mvc.perform(get(EXPORT).with(ADMIN).param("language", "de").param("format", "json"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_TYPE, containsString("application/json")))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        JsonNode germanTexts = json.readTree(german);
        assertThat(germanTexts.get("web.i18nTest.chill").asString()).isEqualTo("Kühlen ab");
        assertThat(germanTexts.propertyNames()).hasSameSizeAs(entries.keySet());
    }

    @ParameterizedTest // W25.4: export and import again, umlauts, = : \ # newline, tab, leading blanks, emoji
    @ValueSource(strings = {"properties", "json"})
    void roundTrip_carriesEveryCharacter(String format) throws Exception {
        createLanguage(SOURCE);
        createLanguage(TARGET);
        List<Map<String, Object>> entries = TRICKY.entrySet().stream()
                .map(entry -> TextMaintenanceIT.entry(entry.getKey(), SOURCE, entry.getValue(), null)).toList();
        mvc.perform(patch(TextMaintenanceIT.TEXTS).with(ADMIN).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("texts", entries)))).andExpect(status().isOk());

        byte[] exported = mvc.perform(get(EXPORT).with(ADMIN).param("language", SOURCE).param("format", format))
                .andReturn().getResponse().getContentAsByteArray();
        importFile(TARGET, format, exported)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.changed").value(TRICKY.size()))
                .andExpect(jsonPath("$.unchanged").value(0))
                .andExpect(jsonPath("$.unknownKeys").value(0))
                .andExpect(jsonPath("$.skipped").value(org.hamcrest.Matchers.greaterThan(0)));

        TRICKY.forEach((key, text) -> assertThat(messages.resolve(key, Locale.forLanguageTag(TARGET), "{0}", "{1}"))
                .isEqualTo(text));
        importFile(TARGET, format, exported).andExpect(jsonPath("$.changed").value(0))
                .andExpect(jsonPath("$.unchanged").value(TRICKY.size()));
    }

    @Test // W25.4: unknown keys are ignored and counted, changed texts are modified, equal to default is not
    void import_countsUnknownKeys_andMarksChangedTexts() throws Exception {
        Map<String, String> file = new LinkedHashMap<>();
        file.put("web.i18nTest.chill", "Kühl ab");
        file.put("web.i18nTest.plain", "Einfacher Text");
        file.put("web.i18nTest.gone", "Weg");
        file.put("web.i18nTest.items", "");
        importFile("de", "properties", PropertiesFormat.write(file).getBytes(StandardCharsets.UTF_8))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.changed").value(1))
                .andExpect(jsonPath("$.unchanged").value(1))
                .andExpect(jsonPath("$.skipped").value(1))
                .andExpect(jsonPath("$.unknownKeys").value(1));
        assertThat(messages.resolve("web.i18nTest.chill", Locale.GERMAN)).isEqualTo("Kühl ab");
        mvc.perform(get(TextMaintenanceIT.TEXTS).with(ADMIN).param("search", "web.i18nTest.chill")
                        .param("language", "de"))
                .andExpect(jsonPath("$.content[0].texts[0].status").value("MODIFIED"));
    }

    @Test // W25.4, Q-I18N-5: all or nothing with the checks of PATCH; field errors name the key
    void import_isAllOrNothing() throws Exception {
        String file = json.writeValueAsString(Map.of("web.i18nTest.chill", "Kühl ab", "web.i18nTest.items",
                "{0} Stück", "web.i18nTest.plain", "Klammer {"));
        importFile("de", "json", file.getBytes(StandardCharsets.UTF_8))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[?(@.field == 'web.i18nTest.items')].code")
                        .value(ErrorCodes.FIELD_PLACEHOLDER_MISMATCH))
                .andExpect(jsonPath("$.errors[?(@.field == 'web.i18nTest.plain')].code")
                        .value(ErrorCodes.FIELD_TEXT_PATTERN_INVALID));
        assertThat(messages.resolve("web.i18nTest.chill", Locale.GERMAN)).isEqualTo("Kühlen ab");
    }

    @Test // W25.4: a text longer than the column is a field error on the key
    void import_tooLongText() throws Exception {
        String file = json.writeValueAsString(Map.of("web.i18nTest.plain", "x".repeat(4001)));
        importFile("de", "json", file.getBytes(StandardCharsets.UTF_8))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("web.i18nTest.plain"))
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_TEXT_TOO_LONG));
    }

    @Test // W25.4: unreadable files
    void import_unreadableFiles() throws Exception {
        byte[] latin1 = "web.i18nTest.chill=Kühl".getBytes(StandardCharsets.ISO_8859_1);
        importFile("de", "properties", latin1).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value(TextTransferService.CONTENT_FIELD))
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_IMPORT_UNREADABLE));
        for (String jsonFile : List.of("[]", "{\"web.i18nTest.chill\": 5}", "{", "")) {
            importFile("de", "json", jsonFile.getBytes(StandardCharsets.UTF_8)).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_IMPORT_UNREADABLE));
        }
        importFile("de", "properties", "a=\\u12".getBytes(StandardCharsets.UTF_8)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_IMPORT_UNREADABLE));
    }

    @Test // W25.4: a key twice is an error in both formats, not "last one wins"
    void import_duplicateKeys() throws Exception {
        importFile("de", "properties", "web.i18nTest.chill=a\nweb.i18nTest.chill=b\n".getBytes(StandardCharsets.UTF_8))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("web.i18nTest.chill"))
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_TEXT_DUPLICATE));
        importFile("de", "json", "{\"web.i18nTest.chill\":\"a\",\"web.i18nTest.chill\":\"b\"}"
                .getBytes(StandardCharsets.UTF_8))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_IMPORT_UNREADABLE));
    }

    @Test // W25.4, Q-I18N-5 (review F1): blanks are refused like in PATCH; an empty text is skipped
    void import_blankText_isRefusedLikePatch() throws Exception {
        String file = "{\"web.i18nTest.plain\":\"   \",\"web.i18nTest.chill\":\"\"}";
        importFile("de", "json", file.getBytes(StandardCharsets.UTF_8))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.length()").value(1))
                .andExpect(jsonPath("$.errors[0].field").value("web.i18nTest.plain"))
                .andExpect(jsonPath("$.errors[0].code").value("NOT_BLANK"));
        // M1-B0 (5): nothing but invisible characters (zero-width space, word joiner) is blank too
        importFile("de", "properties", "web.i18nTest.plain=\u200B\u2060\n".getBytes(StandardCharsets.UTF_8))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("web.i18nTest.plain"))
                .andExpect(jsonPath("$.errors[0].code").value("NOT_BLANK"));
        assertThat(messages.resolve("web.i18nTest.plain", Locale.GERMAN)).isEqualTo("Einfacher Text");
    }

    @Test // W25.4 (review H4/H5): the format follows the content type; other content types are 415
    void import_formatFollowsTheContentType() throws Exception {
        mvc.perform(post(IMPORT).with(ADMIN).param("language", "de").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"web.i18nTest.chill\":\"Kühl ab\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.changed").value(1));
        mvc.perform(post(IMPORT).with(ADMIN).param("language", "de")
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED).content("web.i18nTest.plain=Formular"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.code").value(ErrorCodes.MEDIA_TYPE_NOT_SUPPORTED));
        assertThat(messages.resolve("web.i18nTest.plain", Locale.GERMAN)).isEqualTo("Einfacher Text");
    }

    @Test // W25.4 (review N5): only UTF-8 is accepted; another declared charset is 415, not misread
    void import_otherCharset_is415() throws Exception {
        for (String contentType : List.of("text/plain; charset=ISO-8859-1", "application/json; charset=UTF-16")) {
            mvc.perform(post(IMPORT).with(ADMIN).param("language", "de").contentType(contentType)
                            .content("web.i18nTest.plain=Kühl".getBytes(StandardCharsets.ISO_8859_1)))
                    .andExpect(status().isUnsupportedMediaType())
                    .andExpect(jsonPath("$.code").value(ErrorCodes.MEDIA_TYPE_NOT_SUPPORTED));
        }
        mvc.perform(post(IMPORT).with(ADMIN).param("language", "de").contentType("text/plain; charset=utf-8")
                        .content("web.i18nTest.plain=Schlicht".getBytes(StandardCharsets.UTF_8)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.changed").value(1));
    }

    @Test // W25.4 (review H2): the language code is canonicalised, also in the file name
    void export_canonicalisesTheLanguageCode() throws Exception {
        mvc.perform(get(EXPORT).with(ADMIN).param("language", "DE").param("format", "json"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION,
                        containsString("filename=\"texts_de.json\"")));
    }

    @Test // W25.4: size limit
    void import_tooLarge_is413() throws Exception {
        importFile("de", "properties", new byte[TextTransferService.MAX_IMPORT_BYTES + 1])
                .andExpect(status().isContentTooLarge())
                .andExpect(jsonPath("$.code").value(ErrorCodes.PAYLOAD_TOO_LARGE));
    }

    @Test // W25.4: unknown language and format
    void unknownLanguageOrFormat() throws Exception {
        mvc.perform(get(EXPORT).with(ADMIN).param("language", "zz").param("format", "json"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(ErrorCodes.LANGUAGE_NOT_FOUND));
        mvc.perform(get(EXPORT).with(ADMIN).param("language", "de").param("format", "xml"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("format"));
        importFile("zz", "json", "{}".getBytes(StandardCharsets.UTF_8)).andExpect(status().isNotFound());
    }

    @Test // M1-B0 (7), W25.4: the contract types the file in both formats, as body of the import and the export
    void contract_typesTheTextFile() throws Exception {
        JsonNode paths = json.readTree(mvc.perform(get("/v3/api-docs").with(ADMIN)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString()).get("paths");
        for (JsonNode content : List.of(paths.at("/~1api~1v1~1i18n~1texts~1import/post/requestBody/content"),
                paths.at("/~1api~1v1~1i18n~1texts~1export/get/responses/200/content"))) {
            assertThat(content.at("/application~1json/schema/type").asString()).isEqualTo("object");
            assertThat(content.at("/application~1json/schema/additionalProperties/type").asString())
                    .isEqualTo("string");
            assertThat(content.at("/text~1plain/schema/type").asString()).isEqualTo("string");
            assertThat(content.at("/text~1plain/schema/description").asString()).contains("key=text");
        }
    }

    private ResultActions importFile(String language, String format, byte[] content) throws Exception {
        return mvc.perform(post(IMPORT).with(ADMIN).param("language", language)
                .contentType(format.equals("json") ? MediaType.APPLICATION_JSON : MediaType.TEXT_PLAIN)
                .content(content));
    }

    private void createLanguage(String code) throws Exception {
        mvc.perform(post(LanguageIT.LANGUAGES).with(ADMIN).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("code", code, "name", "Test " + code, "active", true))))
                .andExpect(status().isCreated());
    }
}
