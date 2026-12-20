package de.tiktak.grocman.security.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.text.MessageResolver;
import de.tiktak.grocman.i18n.api.TextFixtures;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.security.domain.RoleService;
import de.tiktak.grocman.security.domain.SystemRole;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.TestSession;
import de.tiktak.grocman.testsupport.TestUsers;
import de.tiktak.grocman.testsupport.TestUsers.CreatedUser;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import tools.jackson.databind.json.JsonMapper;

/**
 * W23.5, W25.3, Q-I18N-5: a language activated or deactivated a moment ago counts at once for the own profile, even
 * though the check runs inside the transaction of the profile change.
 */
@IntegrationTest
@Import(TextFixtures.class)
class ProfileLanguageActivationIT {

    private static final String ME = "/api/v1/me";
    private static final String LANGUAGES = "/api/v1/i18n/languages";
    private static final String USERS = "/api/v1/users";
    /** Created by these tests only; removed after each. */
    private static final String LANGUAGE = "xp";
    private static final RequestPostProcessor ADMIN = TestUsers.withPermissions(Permission.SETTINGS_ADMIN);

    @Autowired
    private MockMvc mvc;
    @Autowired
    private TestUsers users;
    @Autowired
    private TextFixtures fixtures;
    @Autowired
    private JsonMapper json;
    @Autowired
    private MessageResolver messages;
    @Autowired
    private RoleService roles;

    @AfterEach
    void restore() {
        fixtures.restore(LANGUAGE);
    }

    @Test // W25.3, W23.5: the first request after the activation accepts the language
    void languageActivatedAMomentAgo_isAcceptedAtOnce() throws Exception {
        TestSession session = users.loginWithPermissions();
        long version = version(session);
        long languageVersion = createLanguage(false);

        setActive(languageVersion, true).andExpect(status().isOk());

        updateLanguage(session, version).andExpect(status().isOk())
                .andExpect(jsonPath("$.language").value(LANGUAGE));
    }

    @Test // W25.3, W23.5: the first request after the deactivation refuses the language
    void languageDeactivatedAMomentAgo_isRefusedAtOnce() throws Exception {
        TestSession session = users.loginWithPermissions();
        long version = version(session);
        long languageVersion = createLanguage(true);
        assertThat(messages.supportedLocales()).as("snapshot read outside a transaction")
                .contains(Locale.forLanguageTag(LANGUAGE));

        setActive(languageVersion, false).andExpect(status().isOk());

        updateLanguage(session, version).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ErrorCodes.VALIDATION_FAILED))
                .andExpect(jsonPath("$.errors[*].code").value(hasItem(ErrorCodes.FIELD_LANGUAGE_NOT_SUPPORTED)));
    }

    @Test // W24.2, W25.3: the user administration accepts a language activated a moment ago, on create and change
    void userAdministration_acceptsALanguageActivatedAMomentAgo() throws Exception {
        TestSession admin = users.loginWithPermissions(Permission.USER_ADMIN);
        long householdRole = roles.systemRoleId(SystemRole.HOUSEHOLD);
        long languageVersion = createLanguage(false);
        setActive(languageVersion, true).andExpect(status().isOk());

        String created = mvc.perform(post(USERS).with(admin).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("username", "lang-" + UUID.randomUUID(),
                                "displayName", "Language", "language", LANGUAGE, "roleIds", List.of(householdRole)))))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.language").value(LANGUAGE))
                .andReturn().getResponse().getContentAsString();
        long userId = json.readTree(created).get("id").asLong();
        setActive(languageVersion + 1, false).andExpect(status().isOk());
        setActive(languageVersion + 2, true).andExpect(status().isOk());

        mvc.perform(patch(USERS + "/" + userId).with(admin).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"language\":\"" + LANGUAGE + "\",\"displayName\":\"Renamed\",\"version\":"
                                + json.readTree(created).get("version").asLong() + "}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.language").value(LANGUAGE));
    }

    @Test // W24.2, W25.3: the user administration refuses a language deactivated a moment ago
    void userAdministration_refusesALanguageDeactivatedAMomentAgo() throws Exception {
        TestSession admin = users.loginWithPermissions(Permission.USER_ADMIN);
        CreatedUser user = users.createUser(false);
        long languageVersion = createLanguage(true);
        assertThat(messages.supportedLocales()).contains(Locale.forLanguageTag(LANGUAGE));

        setActive(languageVersion, false).andExpect(status().isOk());

        mvc.perform(patch(USERS + "/" + user.id()).with(admin).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"language\":\"" + LANGUAGE + "\",\"version\":" + userVersion(admin, user.id())
                                + "}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[*].code").value(hasItem(ErrorCodes.FIELD_LANGUAGE_NOT_SUPPORTED)));
        mvc.perform(post(USERS).with(admin).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("username", "lang-" + UUID.randomUUID(),
                                "displayName", "Language", "language", LANGUAGE,
                                "roleIds", List.of(roles.systemRoleId(SystemRole.HOUSEHOLD))))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[*].code").value(hasItem(ErrorCodes.FIELD_LANGUAGE_NOT_SUPPORTED)));
    }

    private long userVersion(TestSession admin, long userId) throws Exception {
        return json.readTree(mvc.perform(get(USERS + "/" + userId).with(admin)).andReturn().getResponse()
                .getContentAsString()).get("version").asLong();
    }

    private long createLanguage(boolean active) throws Exception {
        String body = mvc.perform(post(LANGUAGES).with(ADMIN).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"" + LANGUAGE + "\",\"name\":\"Testish\",\"active\":" + active + "}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return json.readTree(body).get("version").asLong();
    }

    private ResultActions setActive(long languageVersion, boolean active) throws Exception {
        return mvc.perform(put(LANGUAGES + "/" + LANGUAGE).with(ADMIN).contentType(MediaType.APPLICATION_JSON)
                .content("{\"version\":" + languageVersion + ",\"name\":\"Testish\",\"active\":" + active
                        + ",\"defaultLanguage\":false}"));
    }

    private ResultActions updateLanguage(TestSession session, long version) throws Exception {
        return mvc.perform(patch(ME).with(session).contentType(MediaType.APPLICATION_JSON)
                .content("{\"language\":\"" + LANGUAGE + "\",\"version\":" + version + "}"));
    }

    private long version(TestSession session) throws Exception {
        return json.readTree(mvc.perform(get(ME).with(session)).andReturn().getResponse().getContentAsString())
                .get("version").asLong();
    }
}
