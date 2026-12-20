package de.tiktak.grocman.security.api;

import static de.tiktak.grocman.testsupport.JsonAssertions.absent;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.TestSession;
import de.tiktak.grocman.testsupport.TestToken;
import de.tiktak.grocman.testsupport.TestUsers;
import de.tiktak.grocman.testsupport.TestUsers.CreatedUser;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import tools.jackson.databind.json.JsonMapper;

/**
 * Change of the own profile (API-AUTH {@code PATCH /me}, W23.5) and the PATCH convention (API-C-3): absent =
 * unchanged, {@code null} = clear (or 400 where the value is required), value = set; optimistic locking (API-C-6).
 */
@IntegrationTest
class ProfileUpdateIT {

    private static final String ME = "/api/v1/me";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private TestUsers users;

    @Autowired
    private JsonMapper json;

    @Test // W23.5, API-C-3: a value sets, an absent property stays, null clears; the answer is the changed user
    void patch_setsKeepsAndClears() throws Exception {
        TestSession session = users.loginWithPermissions();
        long version = version(session);

        update(session, "{\"displayName\":\"  Anna B. \",\"email\":\"anna@example.org\",\"language\":\"DE\","
                + "\"version\":" + version + "}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.displayName").value("Anna B."))
                .andExpect(jsonPath("$.email").value("anna@example.org"))
                .andExpect(jsonPath("$.language").value("de"))
                .andExpect(jsonPath("$.version").value(version + 1));

        update(session, "{\"email\":null,\"version\":" + (version + 1) + "}").andExpect(status().isOk())
                .andExpect(jsonPath("$.displayName").value("Anna B."))
                .andExpect(absent("$", "email"))
                .andExpect(jsonPath("$.language").value("de"));
        update(session, "{\"language\":null,\"version\":" + (version + 2) + "}").andExpect(status().isOk())
                .andExpect(absent("$", "language"));
        mvc.perform(get(ME).with(session)).andExpect(jsonPath("$.displayName").value("Anna B."))
                .andExpect(jsonPath("$.version").value(version + 3));
    }

    @Test // API-C-3: an empty change is valid and changes nothing, not even the version
    void patch_withoutProperties_changesNothing() throws Exception {
        TestSession session = users.loginWithPermissions();
        long version = version(session);

        update(session, "{\"version\":" + version + "}").andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(version));
    }

    @Test // API-C-3: null is a field error where the value cannot be empty; blank and too long names are refused
    void displayName_cannotBeCleared() throws Exception {
        TestSession session = users.loginWithPermissions();
        long version = version(session);

        update(session, "{\"displayName\":null,\"version\":" + version + "}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("displayName"))
                .andExpect(jsonPath("$.errors[0].code").value("NOT_NULL"));
        update(session, "{\"displayName\":\" \",\"version\":" + version + "}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_REQUIRED));
        update(session, "{\"displayName\":\"" + "x".repeat(101) + "\",\"version\":" + version + "}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_NAME_TOO_LONG));
    }

    @Test // W23.5: e-mail format and supported languages are checked; the rules of the service report all fields at once
    void invalidValues_areFieldErrors() throws Exception {
        TestSession session = users.loginWithPermissions();
        long version = version(session);

        update(session, "{\"email\":\"no-address\",\"version\":" + version + "}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("email"))
                .andExpect(jsonPath("$.errors[0].code").value("EMAIL"));
        update(session, "{\"email\":\"a@example.org\\u0000\",\"version\":" + version + "}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[*].field").value(org.hamcrest.Matchers.everyItem(
                        org.hamcrest.Matchers.is("email"))));
        update(session, "{\"email\":\"\",\"language\":\"fr\",\"displayName\":\"\",\"version\":" + version + "}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[*].field", org.hamcrest.Matchers.containsInAnyOrder(
                        "displayName", "email", "language")))
                .andExpect(jsonPath("$.errors[?(@.field == 'language')].code")
                        .value(ErrorCodes.FIELD_LANGUAGE_NOT_SUPPORTED));
        update(session, "{\"language\":\"de-AT-x-unknown-but-long-enough-to-exceed-the-limit\",\"version\":"
                + version + "}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("language"));
        mvc.perform(get(ME).with(session)).andExpect(jsonPath("$.version").value(version));
    }

    @Test // API-C-1, API-C-3: the value of a property is read with the strict JSON rules; unknown properties fail
    void strictJson_appliesToPatchValues() throws Exception {
        TestSession session = users.loginWithPermissions();
        long version = version(session);

        update(session, "{\"displayName\":5,\"version\":" + version + "}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("displayName"))
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_INVALID));
        update(session, "{\"language\":[\"de\"],\"version\":" + version + "}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("language"));
        update(session, "{\"username\":\"other\",\"version\":" + version + "}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_UNKNOWN_PROPERTY));
    }

    @Test // API-C-6, Q-NF-2: the version is required (field or If-Match); a stale one is 409
    void optimisticLocking_isEnforced() throws Exception {
        TestSession session = users.loginWithPermissions();
        long version = version(session);

        update(session, "{\"email\":\"a@example.org\"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("version"))
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_REQUIRED));
        mvc.perform(patch(ME).with(session).header(HttpHeaders.IF_MATCH, "\"" + version + "\"")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"a@example.org\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.version").value(version + 1));
        update(session, "{\"email\":\"b@example.org\",\"version\":" + version + "}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCodes.CONCURRENT_MODIFICATION));
        mvc.perform(get(ME).with(session)).andExpect(jsonPath("$.email").value("a@example.org"));
    }

    @Test // API-C-2, W23.5: the app changes the profile with its token
    void patch_withAToken() throws Exception {
        TestToken token = users.tokenWithPermissions();
        long version = version(token);

        update(token, "{\"language\":\"en\",\"version\":" + version + "}").andExpect(status().isOk())
                .andExpect(jsonPath("$.language").value("en"));
    }

    @Test // W01.3: before the forced password change the profile cannot be changed
    void pendingPasswordChange_blocksTheChange() throws Exception {
        CreatedUser user = users.createUser(true);
        TestSession session = users.login(user.username(), TestUsers.PASSWORD, false);

        update(session, "{\"version\":" + version(session) + "}").andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCodes.PASSWORD_CHANGE_REQUIRED));
    }

    private ResultActions update(RequestPostProcessor client, String body) throws Exception {
        return mvc.perform(patch(ME).with(client).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private long version(RequestPostProcessor client) throws Exception {
        return json.readTree(mvc.perform(get(ME).with(client)).andReturn().getResponse().getContentAsString())
                .get("version").asLong();
    }
}
