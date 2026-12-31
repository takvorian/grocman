package de.tiktak.grocman.i18n.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.text.InstallationLanguage;
import de.tiktak.grocman.common.text.MessageResolver;
import de.tiktak.grocman.i18n.domain.DatabaseMessageResolver;
import de.tiktak.grocman.i18n.domain.LanguageInfo;
import de.tiktak.grocman.i18n.domain.LanguageService;
import de.tiktak.grocman.i18n.domain.TextChange;
import de.tiktak.grocman.i18n.domain.TextMaintenanceService;
import de.tiktak.grocman.i18n.domain.TextSnapshot;
import de.tiktak.grocman.i18n.domain.UiText;
import de.tiktak.grocman.i18n.persistence.UiTextRepository;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.TestItemController;
import de.tiktak.grocman.testsupport.TestUsers;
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
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/**
 * Q-I18N-1, API-C-5, FM-N-4: server texts come from the database through an in-memory snapshot that is replaced after
 * every committed change; error messages use the edited texts in the language of {@code Accept-Language}.
 */
@IntegrationTest
@Import({TextFixtures.class, TestItemController.class, I18nTestController.class})
class DatabaseMessageResolverIT {

    private static final RequestPostProcessor ADMIN = TestUsers.withPermissions(Permission.SETTINGS_ADMIN);
    private static final String RULE_KEY = "server.error.TEST_RULE";
    private static final String TEST_LANGUAGE = "xk";

    @Autowired
    private MockMvc mvc;
    @Autowired
    private MessageResolver messages;
    @Autowired
    private DatabaseMessageResolver resolver;
    @Autowired
    private InstallationLanguage installationLanguage;
    @Autowired
    private TextFixtures fixtures;
    @Autowired
    private JsonMapper json;
    @Autowired
    private TextMaintenanceService maintenance;
    @Autowired
    private LanguageService languages;
    @Autowired
    private UiTextRepository texts;
    @Autowired
    private TransactionTemplate transaction;

    @AfterEach
    void restore() {
        fixtures.restore(TEST_LANGUAGE);
    }

    @Test // Q-I18N-1: the i18n module replaces the property-file resolver of common
    void messageResolver_isTheDatabaseResolver() {
        assertThat(messages).isSameAs(resolver);
        assertThat(installationLanguage.text("common.role.HOUSEHOLD")).isEqualTo("Household");
    }

    @Test // API-C-5, Q-I18N-1: an edited error text is used for detail at once, only in its language
    void editedErrorText_isTheDetail() throws Exception {
        rule("de").andExpect(jsonPath("$.detail").value("Regel R1 verbietet das für test."));

        save(RULE_KEY, "de", "Geänderte Regel {0} für {1}.");

        rule("de").andExpect(status().isUnprocessableContent())
                .andExpect(header().string(HttpHeaders.CONTENT_LANGUAGE, "de"))
                .andExpect(jsonPath("$.detail").value("Geänderte Regel R1 für test."));
        rule("en").andExpect(jsonPath("$.detail").value("Rule R1 forbids this for test."));
    }

    @Test // API-C-5: field messages (server.validation.*) come from edited texts as well
    void editedValidationText_isTheFieldMessage() throws Exception {
        save(I18nTestController.FIELD_TEXT_KEY, "de", "Text des Testfelds (geändert).");

        mvc.perform(post(I18nTestController.PATH).with(TestUsers.withPermissions())
                        .header(HttpHeaders.ACCEPT_LANGUAGE, "de"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].code").value(I18nTestController.FIELD_CODE))
                .andExpect(jsonPath("$.errors[0].message").value("Text des Testfelds (geändert)."));
    }

    @Test // Q-I18N-1: the snapshot is replaced after a commit, not after a rollback; reads never hit the database
    void snapshot_isReplacedAfterCommitOnly() throws Exception {
        TextSnapshot before = resolver.snapshot();
        assertThat(resolver.supportedLocales()).isSameAs(resolver.supportedLocales());

        mvc.perform(patch(TextMaintenanceIT.TEXTS).with(ADMIN).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("texts", List.of(TextMaintenanceIT.entry(
                                RULE_KEY, "de", "kaputt {", null))))))
                .andExpect(status().isBadRequest());
        assertThat(resolver.snapshot()).isSameAs(before);

        save(RULE_KEY, "de", "Neu {0} {1}");
        assertThat(resolver.snapshot()).isNotSameAs(before);
        assertThat(messages.resolve(RULE_KEY, Locale.GERMANY, "a", "b")).isEqualTo("Neu a b");
    }

    @Test // Q-I18N-1 (review L3): a change that is rolled back after it was published leaves the snapshot alone
    void rolledBackChange_doesNotReplaceTheSnapshot() {
        UiText german = germanRule();
        TextSnapshot before = resolver.snapshot();

        transaction.executeWithoutResult(status -> {
            maintenance.save(List.of(new TextChange(RULE_KEY, "de", "Zurückgerollt {0} {1}", german.getVersion())));
            status.setRollbackOnly();
        });

        assertThat(resolver.resolve(RULE_KEY, Locale.GERMAN, "R1", "test"))
                .isEqualTo("Regel R1 verbietet das für test.");
        assertThat(resolver.snapshot()).isSameAs(before);
    }

    @Test // W25.5, W25.3: a transaction that knows a language as it was does not bring that state back with its commit
    void languageReadBeforeItsChange_isNotSharedAfterTheCommit() {
        LanguageInfo created = languages.create(TEST_LANGUAGE, "Xk", true);
        assertThat(resolver.supportedLocales()).contains(Locale.forLanguageTag(TEST_LANGUAGE));
        TransactionTemplate other = new TransactionTemplate(transaction.getTransactionManager());
        other.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);

        transaction.executeWithoutResult(status -> {
            assertThat(languages.get(TEST_LANGUAGE).active()).isTrue();
            other.executeWithoutResult(inner ->
                    languages.update(TEST_LANGUAGE, created.version(), "Xk", false, false));
            maintenance.save(List.of(new TextChange(RULE_KEY, "de", "Neu {0} {1}", germanRule().getVersion())));
        });

        assertThat(resolver.supportedLocales()).doesNotContain(Locale.forLanguageTag(TEST_LANGUAGE));
        assertThat(resolver.resolve(RULE_KEY, Locale.GERMAN, "a", "b")).isEqualTo("Neu a b");
    }

    @Test // Q-I18N-5: a language without texts falls back to English per key; unknown keys resolve to the key
    void fallbackToEnglish_andUnknownKeys() throws Exception {
        mvc.perform(post(LanguageIT.LANGUAGES).with(ADMIN).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("code", TEST_LANGUAGE, "name", "Xk", "active", true))))
                .andExpect(status().isCreated());

        assertThat(messages.supportedLocales()).contains(Locale.forLanguageTag(TEST_LANGUAGE));
        rule(TEST_LANGUAGE).andExpect(header().string(HttpHeaders.CONTENT_LANGUAGE, TEST_LANGUAGE))
                .andExpect(jsonPath("$.detail").value("Rule R1 forbids this for test."));
        assertThat(messages.resolve("server.error.NO_SUCH_KEY", Locale.GERMAN)).isEqualTo("server.error.NO_SUCH_KEY");
        mvc.perform(get("/api/v1/test-items/" + Long.MAX_VALUE).with(TestUsers.withPermissions())
                        .header(HttpHeaders.ACCEPT_LANGUAGE, "de"))
                .andExpect(jsonPath("$.code").value(ErrorCodes.NOT_FOUND))
                .andExpect(jsonPath("$.detail").value("Das Angeforderte gibt es nicht."));
    }

    private UiText germanRule() {
        return texts.findAllWithLanguage().stream()
                .filter(text -> text.getTextKey().equals(RULE_KEY) && text.getLanguage().getCode().equals("de"))
                .findFirst().orElseThrow();
    }

    private org.springframework.test.web.servlet.ResultActions rule(String language) throws Exception {
        return mvc.perform(post("/api/v1/test-items/rule").with(TestUsers.withPermissions())
                .header(HttpHeaders.ACCEPT_LANGUAGE, language));
    }

    private void save(String key, String language, String text) throws Exception {
        String response = mvc.perform(get(TextMaintenanceIT.TEXTS).with(ADMIN).param("search", key)
                .param("language", language)).andReturn().getResponse().getContentAsString();
        String version = json.readTree(response).get("content").get(0).get("texts").get(0).get("version").asString();
        mvc.perform(patch(TextMaintenanceIT.TEXTS).with(ADMIN).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("texts", List.of(TextMaintenanceIT.entry(
                                key, language, text, version))))))
                .andExpect(status().isOk());
    }
}
