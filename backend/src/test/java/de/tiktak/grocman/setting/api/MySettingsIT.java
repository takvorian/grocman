package de.tiktak.grocman.setting.api;

import static de.tiktak.grocman.testsupport.JsonAssertions.absent;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.setting.domain.ColorScheme;
import de.tiktak.grocman.setting.domain.GeneralSettings;
import de.tiktak.grocman.setting.domain.SettingsService;
import de.tiktak.grocman.setting.domain.ViewStateService;
import de.tiktak.grocman.setting.persistence.SettingRepository;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.ParallelRequests;
import de.tiktak.grocman.testsupport.TestSession;
import de.tiktak.grocman.testsupport.TestToken;
import de.tiktak.grocman.testsupport.TestSettings;
import de.tiktak.grocman.testsupport.TestUsers;
import de.tiktak.grocman.testsupport.TestUsers.CreatedUser;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/**
 * The user's own settings and remembered view state (W23.5, FM-SET "je Benutzer", Q-UX-2, API-C-6): every user reads
 * and changes only their own.
 */
@IntegrationTest
@Import(TestSettings.class)
@ExtendWith(OutputCaptureExtension.class)
class MySettingsIT {

    private static final String MY_SETTINGS = "/api/v1/me/settings";
    private static final String VIEWS = "/api/v1/me/views/";
    private static final String STOCK_VIEW = "{\"columns\":[\"name\",\"amount\"],\"filter\":{\"q\":\"Milch\"}}";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private TestUsers users;

    @Autowired
    private SettingsService settings;

    @Autowired
    private SettingRepository repository;

    @Test // W23.5: the user's settings with their defaults; global ones are not among them
    void mySettings_listTheUserSettings() throws Exception {
        TestSession user = users.loginWithPermissions();

        mvc.perform(get(MY_SETTINGS).with(user))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].key").value(contains("test.userNumber", "user.colorScheme",
                        "user.unsubscribedNotifications")))
                .andExpect(jsonPath("$[1].type").value("ENUM"))
                .andExpect(jsonPath("$[1].enumName").value("ColorScheme"))
                .andExpect(jsonPath("$[1].allowedValues[*]").value(contains("LIGHT", "DARK", "SYSTEM")))
                .andExpect(jsonPath("$[*].changeable").value(contains(true, true, true))) // M1-B0 (9): own settings
                .andExpect(absent("$[1]", "value"))
                .andExpect(absent("$[1]", "defaultValue"))
                .andExpect(jsonPath("$[0].defaultValue").value(5));
    }

    @Test // W23.5, Q-UX-6: own colour scheme, isolated between users; unset follows the global default
    void colourScheme_isPerUser() throws Exception {
        TestSession anna = users.loginWithPermissions();
        TestSession ben = users.loginWithPermissions();

        putMine(anna, "{\"key\":\"user.colorScheme\",\"value\":\"DARK\",\"version\":null}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.key == 'user.colorScheme')].value").value(contains("DARK")))
                .andExpect(jsonPath("$[?(@.key == 'user.colorScheme')].version").value(contains(0)));

        mvc.perform(get(MY_SETTINGS).with(ben))
                .andExpect(jsonPath("$[?(@.key == 'user.colorScheme')].value").doesNotExist());
        assertThat(settings.colorScheme(anna.userId())).isEqualTo(ColorScheme.DARK);
        assertThat(settings.colorScheme(ben.userId())).isEqualTo(ColorScheme.SYSTEM);
        assertThat(settings.userValue(TestSettings.USER_NUMBER, ben.userId())).contains(5L);

        putMine(ben, "{\"key\":\"test.userNumber\",\"value\":7,\"version\":null}").andExpect(status().isOk());
        assertThat(settings.userValue(TestSettings.USER_NUMBER, ben.userId())).contains(7L);
        assertThat(settings.userValue(TestSettings.USER_NUMBER, anna.userId())).contains(5L);

        putMine(anna, "{\"key\":\"user.colorScheme\",\"value\":null,\"version\":0}")
                .andExpect(jsonPath("$[?(@.key == 'user.colorScheme')].stored").value(contains(false)))
                .andExpect(jsonPath("$[?(@.key == 'user.colorScheme')].version").value(contains(1)));
        assertThat(settings.colorScheme(anna.userId())).isEqualTo(ColorScheme.SYSTEM);
    }

    @Test // M1-B0 (9), Q-NF-2: a lost race names the entry here too, for a first write and for a change
    void parallelChanges_nameTheEntry() throws Exception {
        TestSession user = users.loginWithPermissions();
        for (Long version : new Long[] {null, 0L, 1L, 2L}) {
            String entry = "{\"key\":\"test.userNumber\",\"value\":%d,\"version\":" + version + "}";
            int value = version == null ? 10 : 20 + 2 * version.intValue();
            List<MockHttpServletResponse> responses = ParallelRequests.run(List.of(
                    () -> putMine(user, entry.formatted(value)).andReturn().getResponse(),
                    () -> putMine(user, entry.formatted(value + 1)).andReturn().getResponse()));

            assertThat(responses).extracting(MockHttpServletResponse::getStatus)
                    .containsExactlyInAnyOrder(200, 409);
            assertThat(responses).filteredOn(response -> response.getStatus() == 409).singleElement()
                    .satisfies(lost -> assertThat(lost.getContentAsString()).contains("settings[0].version"));
        }
    }

    @Test // M1-B0 (14), Q-UX-6, W01.3: /me carries the scheme in effect, also while the password change is pending
    void me_carriesTheColourSchemeInEffect() throws Exception {
        String installationDefault = settings.value(GeneralSettings.COLOR_SCHEME).name();
        TestSession anna = users.loginWithPermissions();
        mvc.perform(get("/api/v1/me").with(anna)).andExpect(jsonPath("$.colorScheme").value(installationDefault));
        putMine(anna, "{\"key\":\"user.colorScheme\",\"value\":\"DARK\",\"version\":null}").andExpect(status().isOk());
        mvc.perform(get("/api/v1/me").with(anna)).andExpect(jsonPath("$.colorScheme").value("DARK"));

        CreatedUser pending = users.createUser(true);
        TestSession session = users.login(pending.username(), TestUsers.PASSWORD, false);
        mvc.perform(get(MY_SETTINGS).with(session)).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCodes.PASSWORD_CHANGE_REQUIRED));
        mvc.perform(get("/api/v1/me").with(session)).andExpect(status().isOk())
                .andExpect(jsonPath("$.mustChangePassword").value(true))
                .andExpect(jsonPath("$.colorScheme").value(installationDefault));
    }

    @Test // Q-NF-2, API-C-6 (review F5): per-user setting: read v0, reset, set again; the old v0 must not win
    void staleVersionAfterResetOfAUserSetting_isAConflict() throws Exception {
        TestSession user = users.loginWithPermissions();
        putMine(user, "{\"key\":\"test.userNumber\",\"value\":11,\"version\":null}").andExpect(status().isOk());
        putMine(user, "{\"key\":\"test.userNumber\",\"value\":null,\"version\":0}").andExpect(status().isOk());
        putMine(user, "{\"key\":\"test.userNumber\",\"value\":12,\"version\":1}").andExpect(status().isOk());

        putMine(user, "{\"key\":\"test.userNumber\",\"value\":13,\"version\":0}").andExpect(status().isConflict());
        putMine(user, "{\"key\":\"test.userNumber\",\"value\":13,\"version\":null}").andExpect(status().isConflict());
        assertThat(settings.userValue(TestSettings.USER_NUMBER, user.userId())).contains(12L);
        // Q-SEC-10: the audit columns name the user
        assertThat(repository.findByOwnerIdAndSettingKey(user.userId(), "test.userNumber")).get()
                .satisfies(row -> assertThat(row.getCreatedBy()).isEqualTo(user.userId()))
                .satisfies(row -> assertThat(row.getUpdatedBy()).isEqualTo(user.userId()));
    }

    @Test // Q-NF-2, API-C-6 (review F5): a view forgotten and stored again continues its version; an old If-Match loses
    void staleIfMatchAfterDeleteAndRecreateOfAView_isAConflict() throws Exception {
        TestSession user = users.loginWithPermissions();
        putView(user, "recreated", "{\"content\":{\"a\":1},\"version\":null}").andExpect(jsonPath("$.version").value(0));
        mvc.perform(delete(VIEWS + "recreated").with(user).header(HttpHeaders.IF_MATCH, "\"0\""))
                .andExpect(status().isNoContent());
        expectNotStored(user, "recreated");
        putView(user, "recreated", "{\"content\":{\"b\":2},\"version\":0}").andExpect(status().isConflict());
        putView(user, "recreated", "{\"content\":{\"b\":2},\"version\":null}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(2));

        mvc.perform(put(VIEWS + "recreated").with(user).header(HttpHeaders.IF_MATCH, "\"0\"")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"content\":{\"c\":3}}"))
                .andExpect(status().isConflict());
        mvc.perform(delete(VIEWS + "recreated").with(user).header(HttpHeaders.IF_MATCH, "\"0\""))
                .andExpect(status().isConflict());
        mvc.perform(get(VIEWS + "recreated").with(user)).andExpect(jsonPath("$.content.b").value(2));
    }

    @Test // review F3: content must be storable text, refused before anything is written; the row stays readable
    void unpairedSurrogateOrNulInContent_isRefused() throws Exception {
        TestSession user = users.loginWithPermissions();
        // an unpaired surrogate in a property name is already refused by the JSON parser (400 MALFORMED_REQUEST)
        putView(user, "surrogate", "{\"content\":{\"\\udc00\":1},\"version\":null}").andExpect(status().isBadRequest());
        for (String bad : new String[] {"{\"t\":\"\\ud800x\"}", "{\"t\":\"a\\u0000b\"}", "{\"\\u0000\":1}",
            "{\"list\":[{\"deep\":\"\\ud83d\"}]}"}) {
            putView(user, "surrogate", "{\"content\":" + bad + ",\"version\":null}")
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors[0].field").value("content"))
                    .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_TEXT_NOT_STORABLE));
            expectNotStored(user, "surrogate");
        }
        putView(user, "surrogate", "{\"content\":{\"t\":\"\\ud83c\\udf45 Tomate\"},\"version\":null}")
                .andExpect(status().isOk());
        mvc.perform(get(VIEWS + "surrogate").with(user))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.t").value("\uD83C\uDF45 Tomate"));
    }

    @Test // review hint: the same JSON value comes back: exact numbers, repeated names refused
    void content_keepsExactNumbersAndRefusesRepeatedNames() throws Exception {
        TestSession user = users.loginWithPermissions();
        String body = putView(user, "exact", "{\"content\":{\"big\":1e400,\"fine\":0.10000000000000000000001,"
                        + "\"int\":123456789012345678901234567890},\"version\":null}")
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(body).contains("\"fine\":0.10000000000000000000001")
                .contains("\"int\":123456789012345678901234567890").doesNotContain("Infinity");
        assertThat(new java.math.BigDecimal(body.replaceAll(".*\"big\":([^,}]+).*", "$1")))
                .isEqualByComparingTo("1e400");

        putView(user, "exact", "{\"content\":{\"a\":1,\"a\":2},\"version\":0}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ErrorCodes.MALFORMED_REQUEST)); // API-C-1: unreadable JSON
        putView(user, "exact", "{\"content\":{\"o\":{\"x\":1,\"x\":1}},\"version\":0}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ErrorCodes.MALFORMED_REQUEST));
    }

    @Test // FM-SET: own settings never reach global ones; errors as for global settings
    void globalKeysAndBadValues_areFieldErrors() throws Exception {
        TestSession user = users.loginWithPermissions(Permission.SETTINGS_ADMIN);

        putMine(user, "{\"key\":\"general.timeZone\",\"value\":\"UTC\",\"version\":null}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("settings[0].key"))
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_SETTING_UNKNOWN));
        putMine(user, "{\"key\":\"user.colorScheme\",\"value\":\"dark\",\"version\":null}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_VALUE_NOT_ALLOWED));
        putMine(user, "{\"key\":\"user.colorScheme\",\"value\":\"DARK\",\"version\":4}")
                .andExpect(status().isConflict());
    }

    @Test // Q-SEC-1
    void anonymous_isUnauthenticated() throws Exception {
        mvc.perform(get(MY_SETTINGS)).andExpect(status().isUnauthorized());
        mvc.perform(get(VIEWS + "stock")).andExpect(status().isUnauthorized());
    }

    @Test // FM-SET, Q-UX-2, API-C-6: store, read back as it is, update with version, delete with If-Match
    void viewState_lifecycle() throws Exception {
        TestSession user = users.loginWithPermissions();

        putView(user, "stock.list", "{\"content\":" + STOCK_VIEW + ",\"version\":null}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.viewKey").value("stock.list"))
                .andExpect(jsonPath("$.content.filter.q").value("Milch"))
                .andExpect(jsonPath("$.version").value(0));
        mvc.perform(get(VIEWS + "stock.list").with(user))
                .andExpect(status().isOk())
                .andExpect(content().json("{\"viewKey\":\"stock.list\",\"content\":" + STOCK_VIEW + ",\"version\":0}",
                        org.springframework.test.json.JsonCompareMode.STRICT));

        putView(user, "stock.list", "{\"content\":{\"columns\":[]},\"version\":null}")
                .andExpect(status().isConflict());
        putView(user, "stock.list", "{\"content\":{\"columns\":[]},\"version\":0}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(1));
        mvc.perform(put(VIEWS + "stock.list").with(user).header(HttpHeaders.IF_MATCH, "\"1\"")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"content\":{\"sort\":\"name\"}}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(2));

        mvc.perform(delete(VIEWS + "stock.list").with(user))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("version"));
        mvc.perform(delete(VIEWS + "stock.list").with(user).header(HttpHeaders.IF_MATCH, "1"))
                .andExpect(status().isConflict());
        mvc.perform(delete(VIEWS + "stock.list").with(user).header(HttpHeaders.IF_MATCH, "\"2\""))
                .andExpect(status().isNoContent());
        expectNotStored(user, "stock.list");
        mvc.perform(delete(VIEWS + "stock.list").with(user).header(HttpHeaders.IF_MATCH, "2"))
                .andExpect(status().isNotFound());
    }

    @Test // isolation: another user neither sees nor changes my view state
    void viewState_isPerUser() throws Exception {
        TestSession anna = users.loginWithPermissions();
        TestSession ben = users.loginWithPermissions();
        putView(anna, "shopping", "{\"content\":{\"a\":1},\"version\":null}").andExpect(status().isOk());

        expectNotStored(ben, "shopping");
        putView(ben, "shopping", "{\"content\":{\"b\":2},\"version\":null}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(0));
        mvc.perform(get(VIEWS + "shopping").with(anna)).andExpect(jsonPath("$.content.a").value(1));
        mvc.perform(get(MY_SETTINGS).with(anna)).andExpect(jsonPath("$[*].key").value(
                contains("test.userNumber", "user.colorScheme", "user.unsubscribedNotifications")));
    }

    @Test // bounded: key pattern, JSON object only, size
    void viewState_limits() throws Exception {
        TestSession user = users.loginWithPermissions();

        for (String badKey : new String[] {"Stock", "1stock", "stock list", "x".repeat(65), "stock~list"}) {
            putView(user, badKey, "{\"content\":{},\"version\":null}")
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors[0].field").value("viewKey"))
                    .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_VIEW_KEY_INVALID));
            mvc.perform(get(VIEWS + badKey).with(user)).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_VIEW_KEY_INVALID));
        }
        // an encoded slash never reaches the controller: the firewall refuses it
        putView(user, "stock%2Flist", "{\"content\":{},\"version\":null}").andExpect(status().isBadRequest());
        putView(user, "x".repeat(64), "{\"content\":{},\"version\":null}").andExpect(status().isOk());
        for (String notAnObject : new String[] {"[1,2]", "\"text\"", "null", "3"}) {
            putView(user, "stock", "{\"content\":" + notAnObject + ",\"version\":null}")
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors[0].field").value("content"))
                    .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_VIEW_STATE_NOT_OBJECT));
        }
        putView(user, "stock", "{\"version\":null}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("content"));
        String justFits = "{\"q\":\"" + "y".repeat(ViewStateService.MAX_CONTENT_LENGTH - 8) + "\"}";
        putView(user, "large", "{\"content\":" + justFits + ",\"version\":null}").andExpect(status().isOk());
        String tooLarge = "{\"q\":\"" + "y".repeat(ViewStateService.MAX_CONTENT_LENGTH - 7) + "\"}";
        putView(user, "larger", "{\"content\":" + tooLarge + ",\"version\":null}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_VIEW_STATE_TOO_LARGE));
    }

    @Test // bounded: at most 200 view keys ever used per user (forgotten views keep their row, review F5)
    void viewKeys_areLimitedIncludingForgottenOnes() throws Exception {
        TestSession user = users.loginWithPermissions();
        for (int index = 0; index < ViewStateService.MAX_VIEWS; index++) {
            putView(user, "old" + index, "{\"content\":{},\"version\":null}").andExpect(status().isOk());
            mvc.perform(delete(VIEWS + "old" + index).with(user).header(HttpHeaders.IF_MATCH, "\"0\""))
                    .andExpect(status().isNoContent());
        }
        for (int index = 0; index < ViewStateService.MAX_VIEW_KEYS - ViewStateService.MAX_VIEWS; index++) {
            putView(user, "new" + index, "{\"content\":{},\"version\":null}").andExpect(status().isOk());
        }
        mvc.perform(delete(VIEWS + "new0").with(user).header(HttpHeaders.IF_MATCH, "\"0\""))
                .andExpect(status().isNoContent());

        putView(user, "another", "{\"content\":{},\"version\":null}")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value(ErrorCodes.VIEW_STATE_LIMIT_REACHED));
        putView(user, "old7", "{\"content\":{},\"version\":null}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(2));
    }

    @Test // bounded: at most 100 views per user (422); existing ones can still be changed
    void viewState_countIsLimited() throws Exception {
        TestSession user = users.loginWithPermissions();
        for (int index = 0; index < ViewStateService.MAX_VIEWS; index++) {
            putView(user, "view" + index, "{\"content\":{},\"version\":null}").andExpect(status().isOk());
        }

        putView(user, "oneTooMany", "{\"content\":{},\"version\":null}")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value(ErrorCodes.VIEW_STATE_LIMIT_REACHED));
        putView(user, "view0", "{\"content\":{\"x\":1},\"version\":0}").andExpect(status().isOk());
    }

    @Test // FM-SET: view rows are no settings: never listed, never reported as unknown at start
    void viewRows_areNotSettings(CapturedOutput output) throws Exception {
        TestSession user = users.loginWithPermissions();
        putView(user, "journal", "{\"content\":{},\"version\":null}").andExpect(status().isOk());

        settings.loadAtStart();

        assertThat(output.getOut()).doesNotContain("Ignoring stored setting view.");
        assertThat(repository.findByOwnerIdAndSettingKey(user.userId(), "view.journal")).isPresent();
    }

    @Test // API-BASE settings, Q-SEC-3 (review): the app's bearer token reaches own settings and view state
    void ownSettingsAndViews_workWithABearerToken() throws Exception {
        TestToken app = users.tokenWithPermissions();
        putMine(app, "{\"key\":\"user.colorScheme\",\"value\":\"DARK\",\"version\":null}")
                .andExpect(status().isOk());
        mvc.perform(get(MY_SETTINGS).with(app)).andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.key == 'user.colorScheme')].value").value(contains("DARK")));

        putView(app, "stock.list", "{\"content\":" + STOCK_VIEW + ",\"version\":null}").andExpect(status().isOk());
        mvc.perform(get(VIEWS + "stock.list").with(app)).andExpect(status().isOk())
                .andExpect(jsonPath("$.content.filter.q").value("Milch"));
        mvc.perform(delete(VIEWS + "stock.list").with(app).header(HttpHeaders.IF_MATCH, "\"0\""))
                .andExpect(status().isNoContent());
    }

    private ResultActions putMine(RequestPostProcessor user, String entry) throws Exception {
        return mvc.perform(put(MY_SETTINGS).with(user).contentType(MediaType.APPLICATION_JSON)
                .content("{\"settings\":[" + entry + "]}"));
    }

    /** W-views: nothing stored (never, or forgotten) is a normal answer: 200 without content and version. */
    private void expectNotStored(RequestPostProcessor user, String viewKey) throws Exception {
        mvc.perform(get(VIEWS + viewKey).with(user))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.viewKey").value(viewKey))
                .andExpect(absent("$", "content"))
                .andExpect(absent("$", "version"));
    }

    private ResultActions putView(RequestPostProcessor user, String viewKey, String body) throws Exception {
        return mvc.perform(put(VIEWS + viewKey).with(user).contentType(MediaType.APPLICATION_JSON).content(body));
    }
}
