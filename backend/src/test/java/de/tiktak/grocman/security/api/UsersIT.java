package de.tiktak.grocman.security.api;

import static de.tiktak.grocman.testsupport.JsonAssertions.absent;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.tiktak.grocman.common.api.Patch;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.file.domain.SampleFiles;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.security.domain.ProfileChanges;
import de.tiktak.grocman.security.domain.Role;
import de.tiktak.grocman.security.domain.RoleService;
import de.tiktak.grocman.security.domain.SystemRole;
import de.tiktak.grocman.security.domain.UserAdministrationService;
import de.tiktak.grocman.security.domain.UserChanges;
import de.tiktak.grocman.security.persistence.AccessTokenRepository;
import de.tiktak.grocman.security.persistence.LoginStateRepository;
import de.tiktak.grocman.security.persistence.PairingCodeRepository;
import de.tiktak.grocman.security.persistence.RoleRepository;
import de.tiktak.grocman.setting.persistence.SettingRepository;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.TestSession;
import de.tiktak.grocman.testsupport.TestToken;
import de.tiktak.grocman.testsupport.TestUsers;
import de.tiktak.grocman.testsupport.TestUsers.CreatedUser;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The user administration through the API (API-AUTH {@code /users}, W24.1, Q-SEC-3, D12) on every database. The
 * last-administrator rule (W24.4) is tested in {@code LastAdministratorIT}, which has a database of its own.
 */
@IntegrationTest
class UsersIT {

    private static final String USERS = "/api/v1/users";
    private static final String ME = "/api/v1/me";
    private static final String LOGIN = "/api/v1/auth/login";
    private static final String TOKEN_SIGN_IN = "/api/v1/auth/tokens";
    private static final String NEW_PASSWORD = "a-fresh-password-1";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private TestUsers users;

    @Autowired
    private JsonMapper json;

    @Autowired
    private RoleService roleService;

    @Autowired
    private RoleRepository roleRepository;

    @Autowired
    private AccessTokenRepository tokens;

    @Autowired
    private LoginStateRepository loginStates;

    @Autowired
    private PairingCodeRepository pairingCodes;

    @Autowired
    private UserAdministrationService administration;

    @Autowired
    private TransactionTemplate transactions;

    @Autowired
    private SettingRepository settingRows;

    private TestSession admin;
    private long householdRole;

    @BeforeEach
    void signInAsUserAdministrator() throws Exception {
        admin = users.loginWithPermissions(Permission.USER_ADMIN);
        householdRole = roleService.systemRoleId(SystemRole.HOUSEHOLD);
    }

    @Test // W24.1: a user created with a password must change it at the first sign-in
    void create_withPassword_mustChangeItAtTheFirstSignIn() throws Exception {
        String name = uniqueName();
        MockHttpServletResponse response = create(Map.of("username", "  " + name + " ", "displayName", " Jane Doe ",
                "email", "jane@example.org", "language", "DE", "roleIds", List.of(householdRole),
                "password", NEW_PASSWORD))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.username").value(name))
                .andExpect(jsonPath("$.displayName").value("Jane Doe"))
                .andExpect(jsonPath("$.email").value("jane@example.org"))
                .andExpect(jsonPath("$.language").value("de"))
                .andExpect(jsonPath("$.roles[0].id").value(householdRole))
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.passwordSet").value(true))
                .andExpect(jsonPath("$.mustChangePassword").value(true))
                .andExpect(absent("$", "lastLoginAt"))
                .andReturn().getResponse();
        long id = id(response);
        assertThat(response.getHeader(HttpHeaders.LOCATION)).isEqualTo(USERS + "/" + id);

        TestSession user = users.login(name, NEW_PASSWORD, false);
        mvc.perform(get(ME).with(user)).andExpect(jsonPath("$.mustChangePassword").value(true));
        mvc.perform(get(USERS + "/" + id).with(admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$.lastLoginAt").exists());
    }

    @Test // W24.1, D12: a technical user cannot sign in with a password, and the answer is that of a wrong password
    void create_withoutPassword_isATechnicalUser() throws Exception {
        String name = uniqueName();
        create(Map.of("username", name, "displayName", "Backup script", "roleIds", List.of(householdRole)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.passwordSet").value(false))
                .andExpect(jsonPath("$.mustChangePassword").value(false));
        CreatedUser withPassword = users.createUser(false);

        String technical = signInProblem(name, TestUsers.PASSWORD);
        assertThat(technical).isEqualTo(signInProblem(withPassword.username(), "wrong-password-123"))
                .isEqualTo(signInProblem(uniqueName(), TestUsers.PASSWORD));
        mvc.perform(post(TOKEN_SIGN_IN).contentType(MediaType.APPLICATION_JSON)
                        .content(users.tokenSignInBody(name, TestUsers.PASSWORD, "Phone")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(ErrorCodes.INVALID_CREDENTIALS));
    }

    @Test // W24.1: every field is checked, all errors in one answer
    void create_withInvalidInput_isAFieldError() throws Exception {
        create(Map.of("username", "Bjørn", "displayName", " ", "language", "xx",
                "roleIds", List.of(householdRole), "password", "short"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[*].field", containsInAnyOrder("username", "displayName",
                        "language", "password")));
        create(Map.of("username", uniqueName(), "displayName", "Name", "email", "no-address",
                "roleIds", List.of(householdRole)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("email"))
                .andExpect(jsonPath("$.errors[0].code").value("EMAIL"));
        create(Map.of("username", uniqueName(), "displayName", "Name", "language", "xx",
                "roleIds", List.of(householdRole)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_LANGUAGE_NOT_SUPPORTED));
        create(Map.of("username", uniqueName(), "displayName", "Name", "roleIds", List.of()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("roleIds"))
                .andExpect(jsonPath("$.errors[0].code").value("NOT_EMPTY"));
        create(Map.of("username", uniqueName(), "displayName", "Name", "roleIds", List.of(Long.MAX_VALUE)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("roleIds"))
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_INVALID));
        String name = uniqueName();
        create(Map.of("username", name, "displayName", "Name", "roleIds", List.of(householdRole), "password", name))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_PASSWORD_EQUALS_USERNAME));
    }

    @Test // W24.1, D11: user names are unique ignoring case and accents
    void create_withATakenName_isAConflict() throws Exception {
        String name = "rené-" + UUID.randomUUID();
        create(Map.of("username", name, "displayName", "René", "roleIds", List.of(householdRole)))
                .andExpect(status().isCreated());

        create(Map.of("username", "RENE" + name.substring(4), "displayName", "Rene", "roleIds",
                List.of(householdRole)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCodes.NAME_NOT_UNIQUE))
                .andExpect(jsonPath("$.errors[0].field").value("username")) // M1-B0 (4)
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_NAME_NOT_UNIQUE));
    }

    @Test // W24.1: an unknown user is 404
    void unknownUser_isNotFound() throws Exception {
        mvc.perform(get(USERS + "/" + Long.MAX_VALUE).with(admin)).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(ErrorCodes.NOT_FOUND));
        mvc.perform(patch(USERS + "/" + Long.MAX_VALUE).with(admin).contentType(MediaType.APPLICATION_JSON)
                .content("{\"version\":0}")).andExpect(status().isNotFound());
    }

    @Test // W24.1: the list is filtered by text and active flag and sorted by the last sign-in
    void list_filtersAndSorts() throws Exception {
        String marker = "Marker" + UUID.randomUUID().toString().substring(0, 8);
        long never = id(create(Map.of("username", "b-" + marker, "displayName", "Never signed in",
                "roleIds", List.of(householdRole), "password", NEW_PASSWORD)).andReturn().getResponse());
        long first = id(create(Map.of("username", "a-" + marker, "displayName", "First",
                "roleIds", List.of(householdRole), "password", NEW_PASSWORD)).andReturn().getResponse());
        long inactive = id(create(Map.of("username", uniqueName(), "displayName", "Inactive " + marker.toUpperCase(),
                "email", marker + "@example.org", "roleIds", List.of(householdRole))).andReturn().getResponse());
        users.login("a-" + marker, NEW_PASSWORD, false);
        update(inactive, Map.of("active", false, "version", version(inactive))).andExpect(status().isOk());

        list("q", marker.toLowerCase()).andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.content[*].id", contains((int) never, (int) first, (int) inactive)));
        list("q", marker, "sort", "lastLoginAt,desc")
                .andExpect(jsonPath("$.content[*].id", contains((int) first, (int) never, (int) inactive)));
        list("q", marker, "sort", "lastLoginAt", "sort", "username,desc")
                .andExpect(jsonPath("$.content[0].id").value(inactive))
                .andExpect(jsonPath("$.content[2].id").value(first));
        list("q", marker, "active", "false").andExpect(jsonPath("$.content[*].id", contains((int) inactive)));
        list("q", marker, "active", "true", "sort", "displayName,desc")
                .andExpect(jsonPath("$.content[*].id", contains((int) never, (int) first)));
        list("q", marker + "@example").andExpect(jsonPath("$.content[*].id", contains((int) inactive)));
        list("q", "%" + marker).andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(0));
        list("q", "_" + marker).andExpect(jsonPath("$.totalElements").value(0));
        list("sort", "passwordHash").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_NOT_SORTABLE));
        list("q", "x".repeat(UsersController.TEXT_FILTER_MAX_LENGTH + 1)).andExpect(status().isBadRequest());
    }

    @Test // W24.1, API-C-6: profile, roles and active flag change with the version; the user name cannot change
    void update_changesTheUser() throws Exception {
        CreatedUser user = users.createUser(false);
        long readOnlyRole = roleService.systemRoleId(SystemRole.READ_ONLY);
        long version = version(user.id());

        update(user.id(), Map.of("displayName", " Renamed ", "email", "r@example.org", "language", "en",
                "roleIds", List.of(householdRole, readOnlyRole), "version", version))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.displayName").value("Renamed"))
                .andExpect(jsonPath("$.email").value("r@example.org"))
                .andExpect(jsonPath("$.language").value("en"))
                .andExpect(jsonPath("$.roles[*].id", containsInAnyOrder((int) householdRole, (int) readOnlyRole)))
                .andExpect(jsonPath("$.version").value(version + 1));
        mvc.perform(patch(USERS + "/" + user.id()).with(admin).header(HttpHeaders.IF_MATCH, "\"" + (version + 1) + "\"")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"email\":null,\"language\":null}"))
                .andExpect(status().isOk())
                .andExpect(absent("$", "email"))
                .andExpect(absent("$", "language"))
                .andExpect(jsonPath("$.displayName").value("Renamed"));

        update(user.id(), Map.of("displayName", "Stale", "version", version)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCodes.CONCURRENT_MODIFICATION));
        patchRaw(user.id(), "{\"displayName\":\"No version\"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("version"));
        patchRaw(user.id(), "{\"username\":\"other\",\"version\":" + version(user.id()) + "}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_UNKNOWN_PROPERTY));
        patchRaw(user.id(), "{\"roleIds\":[],\"displayName\":null,\"active\":null,\"version\":0}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[*].field", containsInAnyOrder("roleIds", "displayName", "active")));
        patchRaw(user.id(), "{\"roleIds\":[" + Long.MAX_VALUE + "],\"language\":\"xx\",\"version\":"
                + version(user.id()) + "}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[*].code", containsInAnyOrder(ErrorCodes.FIELD_INVALID,
                        ErrorCodes.FIELD_LANGUAGE_NOT_SUPPORTED)));
    }

    @Test // W24.1, Q-SEC-3: deactivating ends sessions at once and stops tokens; reactivating restores the tokens
    void deactivate_endsSessionsAndStopsTokens() throws Exception {
        CreatedUser user = users.createUser(false);
        TestSession session = users.login(user.username(), TestUsers.PASSWORD, false);
        TestToken token = users.signInWithToken(user.username(), TestUsers.PASSWORD);

        update(user.id(), Map.of("active", false, "version", version(user.id())))
                .andExpect(status().isOk()).andExpect(jsonPath("$.active").value(false));

        mvc.perform(get(ME).with(session)).andExpect(status().isUnauthorized());
        mvc.perform(get(ME).with(token)).andExpect(status().isUnauthorized());
        assertThat(signInProblem(user.username(), TestUsers.PASSWORD))
                .isEqualTo(signInProblem(uniqueName(), TestUsers.PASSWORD));

        update(user.id(), Map.of("active", true, "version", version(user.id()))).andExpect(status().isOk());
        mvc.perform(get(ME).with(token)).andExpect(status().isOk());
        mvc.perform(get(ME).with(session)).andExpect(status().isUnauthorized()); // the session stays ended
    }

    @Test // W24.1: the administrator sets a password: forced change, sessions end, tokens stay
    void setPassword_forcesAChangeAndEndsTheSessions() throws Exception {
        CreatedUser user = users.createUser(false);
        TestSession session = users.login(user.username(), TestUsers.PASSWORD, false);
        TestToken token = users.signInWithToken(user.username(), TestUsers.PASSWORD);

        setPassword(user.id(), NEW_PASSWORD, version(user.id())).andExpect(status().isOk())
                .andExpect(jsonPath("$.passwordSet").value(true))
                .andExpect(jsonPath("$.mustChangePassword").value(true));

        mvc.perform(get(ME).with(session)).andExpect(status().isUnauthorized());
        mvc.perform(get(ME).with(token)).andExpect(status().isOk())
                .andExpect(jsonPath("$.mustChangePassword").value(true));
        assertThat(signInProblem(user.username(), TestUsers.PASSWORD)).contains(ErrorCodes.INVALID_CREDENTIALS);
        TestSession renewed = users.login(user.username(), NEW_PASSWORD, false);
        mvc.perform(get(USERS).with(renewed)).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCodes.PASSWORD_CHANGE_REQUIRED));
    }

    @Test // W24.1, D13: the password rules apply; the version is required
    void setPassword_checksRulesAndVersion() throws Exception {
        CreatedUser user = users.createUser(false);

        setPassword(user.id(), "short", version(user.id())).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("password"))
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_PASSWORD_TOO_SHORT));
        setPassword(user.id(), user.username().toUpperCase(), version(user.id())).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_PASSWORD_EQUALS_USERNAME));
        setPassword(user.id(), NEW_PASSWORD, version(user.id()) - 1).andExpect(status().isConflict());
        mvc.perform(put(USERS + "/" + user.id() + "/password").with(admin).contentType(MediaType.APPLICATION_JSON)
                .content("{\"password\":\"" + NEW_PASSWORD + "\"}")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("version"));
        mvc.perform(put(USERS + "/" + Long.MAX_VALUE + "/password").with(admin)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"password\":\"" + NEW_PASSWORD + "\",\"version\":0}")).andExpect(status().isNotFound());
    }

    @Test // W24.1: without password the user becomes a technical user; tokens stay valid, sessions end
    void removePassword_makesATechnicalUser() throws Exception {
        CreatedUser user = users.createUser(false);
        TestSession session = users.login(user.username(), TestUsers.PASSWORD, false);
        TestToken token = users.signInWithToken(user.username(), TestUsers.PASSWORD);

        removePassword(user.id(), version(user.id())).andExpect(status().isOk())
                .andExpect(jsonPath("$.passwordSet").value(false))
                .andExpect(jsonPath("$.mustChangePassword").value(false));

        mvc.perform(get(ME).with(session)).andExpect(status().isUnauthorized());
        mvc.perform(get(ME).with(token)).andExpect(status().isOk());
        assertThat(signInProblem(user.username(), TestUsers.PASSWORD))
                .isEqualTo(signInProblem(uniqueName(), TestUsers.PASSWORD));
        mvc.perform(delete(USERS + "/" + user.id() + "/password").with(admin)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("version"));
        removePassword(user.id(), 0).andExpect(status().isConflict());
    }

    @Test // W24.1: an administrator changing the own account follows the same rules (own sessions end too)
    void ownAccount_followsTheSameRules() throws Exception {
        setPassword(admin.userId(), NEW_PASSWORD, version(admin.userId())).andExpect(status().isOk());

        mvc.perform(get(ME).with(admin)).andExpect(status().isUnauthorized());
    }

    @Test // W24.1, Q-SEC-3: deleting revokes tokens, ends sessions, removes the sign-in state; audit ids stay
    void delete_removesTheUserWithTokensSessionsAndSignInState() throws Exception {
        CreatedUser user = users.createUser(false, Permission.USER_ADMIN);
        TestSession session = users.login(user.username(), TestUsers.PASSWORD, false);
        TestToken token = users.signInWithToken(user.username(), TestUsers.PASSWORD);
        mvc.perform(post("/api/v1/auth/pairing").with(session)).andExpect(status().isOk());
        long createdRole = id(mvc.perform(post("/api/v1/roles").with(session).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("name", "Role of " + user.username(),
                                "permissions", List.of()))))
                .andExpect(status().isCreated()).andReturn().getResponse());

        mvc.perform(delete(USERS + "/" + user.id()).with(admin)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("version"));
        mvc.perform(delete(USERS + "/" + user.id()).with(admin).header(HttpHeaders.IF_MATCH, "99"))
                .andExpect(status().isConflict());
        mvc.perform(delete(USERS + "/" + user.id()).with(admin)
                .header(HttpHeaders.IF_MATCH, Long.toString(version(user.id())))).andExpect(status().isNoContent());

        mvc.perform(get(USERS + "/" + user.id()).with(admin)).andExpect(status().isNotFound());
        mvc.perform(get(ME).with(session)).andExpect(status().isUnauthorized());
        mvc.perform(get(ME).with(token)).andExpect(status().isUnauthorized());
        assertThat(tokens.findById(token.tokenId())).isEmpty();
        assertThat(loginStates.findByUserAccountId(user.id())).isEmpty();
        assertThat(pairingCodes.findAll()).noneMatch(code -> code.getUserAccountId() == user.id());
        Role role = roleRepository.findById(createdRole).orElseThrow();
        assertThat(role.getCreatedBy()).isEqualTo(user.id());
        mvc.perform(get("/api/v1/roles/" + createdRole).with(admin)).andExpect(status().isOk());
        assertThat(signInProblem(user.username(), TestUsers.PASSWORD))
                .isEqualTo(signInProblem(uniqueName(), TestUsers.PASSWORD));
    }

    @Test // W24.1, FM-SET: the user's settings and view states go with the user; files keep the id in their audit
    void delete_withSettingsViewStatesAndFiles() throws Exception {
        CreatedUser user = users.createUser(false, Permission.MASTERDATA_WRITE);
        TestSession session = users.login(user.username(), TestUsers.PASSWORD, false);
        mvc.perform(put("/api/v1/me/settings").with(session).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"settings\":[{\"key\":\"user.colorScheme\",\"value\":\"DARK\",\"version\":null}]}"))
                .andExpect(status().isOk());
        mvc.perform(put("/api/v1/me/views/stock.list").with(session).contentType(MediaType.APPLICATION_JSON)
                .content("{\"content\":{\"sort\":\"name\"},\"version\":null}")).andExpect(status().isOk());
        long file = id(mvc.perform(multipart("/api/v1/files").file(new MockMultipartFile("file", "logo.png",
                        "image/png", SampleFiles.PNG)).with(session))
                .andExpect(status().isCreated()).andReturn().getResponse());
        assertThat(settingRows.findAll()).anyMatch(row -> Long.valueOf(user.id()).equals(row.getUserId()));

        mvc.perform(delete(USERS + "/" + user.id()).with(admin)
                .header(HttpHeaders.IF_MATCH, Long.toString(version(user.id())))).andExpect(status().isNoContent());

        assertThat(settingRows.findAll()).noneMatch(row -> Long.valueOf(user.id()).equals(row.getUserId()));
        mvc.perform(get("/api/v1/files/" + file + "/metadata").with(admin)).andExpect(status().isOk());
    }

    @Test // W24.1: a web session of a user without password is rejected even if ending the sessions failed
    void sessionOfATechnicalUser_isRejectedWithoutEndingTheSessions() throws Exception {
        CreatedUser user = users.createUser(false, Permission.STOCK_READ);
        TestSession session = users.login(user.username(), TestUsers.PASSWORD, false);
        TestToken token = users.signInWithToken(user.username(), TestUsers.PASSWORD);

        administration.removePassword(user.id(), version(user.id())); // the service only: no session is ended

        mvc.perform(get(ME).with(session)).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(ErrorCodes.UNAUTHENTICATED));
        mvc.perform(get(ME).with(token)).andExpect(status().isOk()).andExpect(jsonPath("$.id").value(user.id()));
    }

    @Test // W24.1: setting the password or deactivating ends sessions through their generation, without deleting them
    void sessionGeneration_endsSessionsWithoutDeletingThem() throws Exception {
        CreatedUser user = users.createUser(false);
        TestSession before = users.login(user.username(), TestUsers.PASSWORD, false);

        administration.setPassword(user.id(), version(user.id()), NEW_PASSWORD); // the service only
        mvc.perform(get(ME).with(before)).andExpect(status().isUnauthorized());
        TestSession after = users.login(user.username(), NEW_PASSWORD, false);
        mvc.perform(get(ME).with(after)).andExpect(status().isOk());

        UserChanges deactivate = new UserChanges(new ProfileChanges(Patch.absent(), Patch.absent(), Patch.absent()),
                Patch.absent(), Patch.of(false));
        UserChanges reactivate = new UserChanges(new ProfileChanges(Patch.absent(), Patch.absent(), Patch.absent()),
                Patch.absent(), Patch.of(true));
        administration.update(user.id(), version(user.id()), deactivate);
        administration.update(user.id(), version(user.id()), reactivate);
        mvc.perform(get(ME).with(after)).andExpect(status().isUnauthorized());
    }

    @Test // W24.4: the guard refuses to join a transaction that is not READ_COMMITTED (it would count from a snapshot)
    void lastAdministratorGuard_refusesAnOuterTransactionWithOtherIsolation() throws Exception {
        CreatedUser user = users.createUser(false);
        long version = version(user.id());
        UserChanges deactivate = new UserChanges(new ProfileChanges(Patch.absent(), Patch.absent(), Patch.absent()),
                Patch.absent(), Patch.of(false));

        assertThatThrownBy(() -> transactions.executeWithoutResult(status ->
                administration.update(user.id(), version, deactivate)))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("READ_COMMITTED");
        assertThatThrownBy(() -> transactions.executeWithoutResult(status ->
                administration.removePassword(user.id(), version))).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> transactions.executeWithoutResult(status ->
                administration.delete(user.id(), version))).isInstanceOf(IllegalStateException.class);
        mvc.perform(get(USERS + "/" + user.id()).with(admin)).andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.passwordSet").value(true));
    }

    @Test // M1-B0 (1), W24.1: the list is filtered by role; several roles mean any of them, each user listed once
    void list_filtersByRole() throws Exception {
        String marker = "Roles" + UUID.randomUUID().toString().substring(0, 8);
        long cooks = roleService.createRole("Cooks " + marker, Set.of());
        long shoppers = roleService.createRole("Shoppers " + marker, Set.of());
        long cook = id(create(Map.of("username", "c-" + marker, "displayName", "Cook " + marker,
                "roleIds", List.of(cooks))).andReturn().getResponse());
        long both = id(create(Map.of("username", "b-" + marker, "displayName", "Both " + marker,
                "roleIds", List.of(cooks, shoppers))).andReturn().getResponse());
        long other = id(create(Map.of("username", "o-" + marker, "displayName", "Other " + marker,
                "roleIds", List.of(householdRole))).andReturn().getResponse());

        list("roleId", String.valueOf(cooks), "sort", "username")
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[*].id", contains((int) both, (int) cook)));
        list("roleId", String.valueOf(shoppers)).andExpect(jsonPath("$.content[*].id", contains((int) both)));
        list("roleId", String.valueOf(cooks), "roleId", String.valueOf(shoppers), "sort", "username")
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[*].id", contains((int) both, (int) cook)));
        list("q", marker, "roleId", String.valueOf(householdRole))
                .andExpect(jsonPath("$.content[*].id", contains((int) other)));
        list("q", marker, "roleId", String.valueOf(cooks), "active", "false")
                .andExpect(jsonPath("$.totalElements").value(0));
        list("roleId", "-1").andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(0));
        list("roleId", "cooks").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("roleId"));
    }

    @Test // W24.1: the text filter ignores case on every database and takes %, _ and ! literally
    void list_textFilterIsLiteralAndIgnoresCase() throws Exception {
        String tag = UUID.randomUUID().toString().substring(0, 8);
        long literal = id(create(Map.of("username", uniqueName(), "displayName", tag + " Zoë a%b_c!d",
                "email", "Zoe." + tag + "@Example.org", "roleIds", List.of(householdRole)))
                .andExpect(status().isCreated()).andReturn().getResponse());
        long lookalike = id(create(Map.of("username", uniqueName(), "displayName", tag + " Zoë aXbYcd",
                "roleIds", List.of(householdRole))).andExpect(status().isCreated()).andReturn().getResponse());

        assertThat(found(tag.toUpperCase(java.util.Locale.ROOT) + " ZOË"))
                .containsExactlyInAnyOrder(literal, lookalike);
        assertThat(found(tag + " zoë A%B")).containsExactly(literal);
        assertThat(found(tag + " Zoë a%")).containsExactly(literal);
        assertThat(found(tag + " Zoë a%b_C")).containsExactly(literal);
        assertThat(found("B_C!D")).contains(literal).doesNotContain(lookalike);
        assertThat(found("zoe." + tag + "@example")).containsExactly(literal);
        assertThat(found(tag + " %")).isEmpty();
    }

    private List<Long> found(String text) throws Exception {
        JsonNode page = json.readTree(list("q", text, "size", "100").andExpect(status().isOk()).andReturn()
                .getResponse().getContentAsString());
        List<Long> ids = new java.util.ArrayList<>();
        page.get("content").forEach(user -> ids.add(user.get("id").asLong()));
        return ids;
    }

    private ResultActions create(Map<String, ?> body) throws Exception {
        return mvc.perform(post(USERS).with(admin).header(HttpHeaders.ACCEPT_LANGUAGE, "en")
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)));
    }

    private ResultActions update(long id, Map<String, ?> body) throws Exception {
        return patchRaw(id, json.writeValueAsString(body));
    }

    private ResultActions patchRaw(long id, String body) throws Exception {
        return mvc.perform(patch(USERS + "/" + id).with(admin).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions setPassword(long id, String password, long version) throws Exception {
        return mvc.perform(put(USERS + "/" + id + "/password").with(admin).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("password", password, "version", version))));
    }

    private ResultActions removePassword(long id, long version) throws Exception {
        return mvc.perform(delete(USERS + "/" + id + "/password").with(admin)
                .header(HttpHeaders.IF_MATCH, Long.toString(version)));
    }

    private ResultActions list(String... parameters) throws Exception {
        var request = get(USERS).with(admin);
        for (int i = 0; i < parameters.length; i += 2) {
            request.param(parameters[i], parameters[i + 1]);
        }
        return mvc.perform(request).andExpect(header().doesNotExist(HttpHeaders.LOCATION));
    }

    private long version(long userId) throws Exception {
        return json.readTree(mvc.perform(get(USERS + "/" + userId).with(admin)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString()).get("version").asLong();
    }

    private long id(MockHttpServletResponse response) throws Exception {
        JsonNode body = json.readTree(response.getContentAsString());
        return body.get("id").asLong();
    }

    /** Status, code and text of a failed web sign-in: must be equal for every reason (D12). */
    private String signInProblem(String username, String password) throws Exception {
        RequestPostProcessor client = users.anonymous();
        MockHttpServletResponse response = mvc.perform(post(LOGIN).with(client)
                        .header(HttpHeaders.ACCEPT_LANGUAGE, "en").contentType(MediaType.APPLICATION_JSON)
                        .content(users.loginBody(username, password, false)))
                .andReturn().getResponse();
        JsonNode body = json.readTree(response.getContentAsString());
        return response.getStatus() + " " + body.get("code").asString() + " " + body.get("detail").asString();
    }

    private static String uniqueName() {
        return "user-" + UUID.randomUUID();
    }
}
