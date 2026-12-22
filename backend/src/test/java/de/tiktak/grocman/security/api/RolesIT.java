package de.tiktak.grocman.security.api;

import static de.tiktak.grocman.testsupport.JsonAssertions.absent;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.security.domain.RoleService;
import de.tiktak.grocman.security.domain.SystemRole;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.TestSession;
import de.tiktak.grocman.testsupport.TestToken;
import de.tiktak.grocman.testsupport.TestUsers;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.json.JsonMapper;

/** Roles and permissions through the API (API-AUTH {@code /roles}, {@code /permissions}, W24.3, Q-SEC-5, Q-SEC-6, D3, D4). */
@IntegrationTest
class RolesIT {

    private static final String ROLES = "/api/v1/roles";
    private static final String USERS = "/api/v1/users";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private TestUsers users;

    @Autowired
    private JsonMapper json;

    @Autowired
    private RoleService roleService;

    private TestSession admin;

    @BeforeEach
    void signInAsUserAdministrator() throws Exception {
        admin = users.loginWithPermissions(Permission.USER_ADMIN);
    }

    @Test // W24.3, Q-SEC-5: a role is created with its permissions, also without any; names are unique (D11)
    void create_andRead() throws Exception {
        String name = "Guests " + UUID.randomUUID();
        MockHttpServletResponse response = create(name, List.of("STOCK_READ", "RECIPE_READ", "STOCK_READ"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value(name))
                .andExpect(absent("$", "systemKey"))
                .andExpect(jsonPath("$.editable").value(true))
                .andExpect(jsonPath("$.deletable").value(true))
                .andExpect(jsonPath("$.permissions", contains("STOCK_READ", "RECIPE_READ")))
                .andExpect(jsonPath("$.userCount").value(0))
                .andReturn().getResponse();
        long id = id(response);
        org.assertj.core.api.Assertions.assertThat(response.getHeader(HttpHeaders.LOCATION)).isEqualTo(ROLES + "/" + id);

        mvc.perform(get(ROLES + "/" + id).with(admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(0));
        create("  " + name.toUpperCase() + " ", List.of()).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCodes.NAME_NOT_UNIQUE))
                .andExpect(jsonPath("$.errors[0].field").value("name")) // M1-B0 (4)
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_NAME_NOT_UNIQUE))
                .andExpect(jsonPath("$.errors[0].message").value(
                        "This name is already used (capitalisation and accents are ignored)."));
        create("Empty " + UUID.randomUUID(), List.of()).andExpect(status().isCreated())
                .andExpect(jsonPath("$.permissions").isEmpty());
        create(" ", List.of()).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("name"));
        mvc.perform(post(ROLES).with(admin).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Unknown permission\",\"permissions\":[\"FLY\"]}"))
                .andExpect(status().isBadRequest());
        mvc.perform(get(ROLES + "/" + Long.MAX_VALUE).with(admin)).andExpect(status().isNotFound());
    }

    @Test // Q-SEC-6, D4: the shipped roles are listed with their permissions and number of users
    void list_showsShippedRolesWithUserCounts() throws Exception {
        users.createUser(SystemRole.READ_ONLY);

        String body = mvc.perform(get(ROLES).with(admin).param("size", "500").param("sort", "name"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[?(@.systemKey == 'ADMINISTRATOR')].permissions[*]",
                        org.hamcrest.Matchers.hasSize(Permission.values().length)))
                .andExpect(jsonPath("$.content[?(@.systemKey == 'ADMINISTRATOR')].editable", contains(false)))
                .andExpect(jsonPath("$.content[?(@.systemKey == 'HOUSEHOLD')].editable", contains(true)))
                .andExpect(jsonPath("$.content[?(@.systemKey == 'HOUSEHOLD')].deletable", contains(false)))
                .andExpect(jsonPath("$.content[?(@.systemKey == 'HOUSEHOLD')].permissions[*]",
                        hasItem("KEYS_WRITE")))
                .andReturn().getResponse().getContentAsString();
        long readOnlyUsers = -1;
        for (var role : json.readTree(body).get("content")) {
            if (role.has("systemKey") && "READ_ONLY".equals(role.get("systemKey").asString())) {
                readOnlyUsers = role.get("userCount").asLong();
            }
        }
        org.assertj.core.api.Assertions.assertThat(readOnlyUsers).isPositive();
        mvc.perform(get(ROLES).with(admin).param("sort", "permissions")).andExpect(status().isBadRequest());
        mvc.perform(get(ROLES).with(admin).param("page", "100000")).andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isEmpty());
    }

    @Test // W24.3: name and permissions change with the version; the permissions may become empty
    void update_renamesAndReplacesPermissions() throws Exception {
        long id = id(create("Kitchen " + UUID.randomUUID(), List.of("STOCK_READ")).andReturn().getResponse());
        String other = "Other " + UUID.randomUUID();
        create(other, List.of()).andExpect(status().isCreated());

        update(id, Map.of("name", " Cooks ", "permissions", List.of("MEALPLAN_WRITE", "STOCK_BOOK"), "version", 0))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Cooks"))
                .andExpect(jsonPath("$.permissions", contains("STOCK_BOOK", "MEALPLAN_WRITE")))
                .andExpect(jsonPath("$.version").value(1));
        update(id, Map.of("permissions", List.of(), "version", 1)).andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Cooks")).andExpect(jsonPath("$.permissions").isEmpty());
        update(id, Map.of("name", "COOKS", "version", 2)).andExpect(status().isOk());
        update(id, Map.of("name", other.toLowerCase(), "version", 3)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCodes.NAME_NOT_UNIQUE))
                .andExpect(jsonPath("$.errors[0].field").value("name")) // M1-B0 (4)
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_NAME_NOT_UNIQUE));
        update(id, Map.of("name", "Stale", "version", 0)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCodes.CONCURRENT_MODIFICATION))
                .andExpect(absent("$", "errors")); // M1-B0 (4): only a conflict caused by a field names one
        mvc.perform(patch(ROLES + "/" + id).with(admin).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":null,\"permissions\":null,\"version\":3}"))
                .andExpect(status().isBadRequest());
        mvc.perform(patch(ROLES + "/" + id).with(admin).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"x\"}")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("version"));
    }

    @Test // Q-SEC-6: the administrator role cannot be changed or deleted; the other shipped roles can be renamed
    void shippedRoles_areProtected() throws Exception {
        long administrator = roleService.systemRoleId(SystemRole.ADMINISTRATOR);
        long apiClient = roleService.systemRoleId(SystemRole.API_CLIENT);

        update(administrator, Map.of("permissions", List.of(), "version", version(administrator)))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value(ErrorCodes.ROLE_NOT_EDITABLE));
        update(administrator, Map.of("name", "Boss", "version", version(administrator)))
                .andExpect(status().isUnprocessableContent());
        deleteRole(administrator, version(administrator)).andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value(ErrorCodes.ROLE_NOT_DELETABLE));
        deleteRole(apiClient, version(apiClient)).andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value(ErrorCodes.ROLE_NOT_DELETABLE));

        String name = json.readTree(mvc.perform(get(ROLES + "/" + apiClient).with(admin)).andReturn().getResponse()
                .getContentAsString()).get("name").asString();
        update(apiClient, Map.of("name", name, "version", version(apiClient))).andExpect(status().isOk())
                .andExpect(jsonPath("$.systemKey").value("API_CLIENT"));
    }

    @Test // W24.3: a role still held by users cannot be deleted; an unused one can, with its version
    void delete_onlyUnusedRoles() throws Exception {
        long id = id(create("Temporary " + UUID.randomUUID(), List.of("STOCK_READ")).andReturn().getResponse());
        TestUsers.CreatedUser holder = users.createUser(false);
        long holderVersion = userVersion(holder.id());
        mvc.perform(patch(USERS + "/" + holder.id()).with(admin).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("roleIds", List.of(id), "version", holderVersion))))
                .andExpect(status().isOk());

        deleteRole(id, 0).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCodes.ROLE_IN_USE))
                .andExpect(jsonPath("$.detail").value("The role is still assigned to users (1)."));
        mvc.perform(delete(USERS + "/" + holder.id()).with(admin)
                .header(HttpHeaders.IF_MATCH, Long.toString(userVersion(holder.id())))).andExpect(status().isNoContent());
        deleteRole(id, 1).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCodes.CONCURRENT_MODIFICATION));
        mvc.perform(delete(ROLES + "/" + id).with(admin)).andExpect(status().isBadRequest());
        deleteRole(id, 0).andExpect(status().isNoContent());
        mvc.perform(get(ROLES + "/" + id).with(admin)).andExpect(status().isNotFound());
    }

    @Test // Q-SEC-5, Q-SEC-7: changed permissions take effect with the next request, with a session and with a token
    void permissionChanges_takeEffectAtTheNextRequest() throws Exception {
        long id = id(create("Late admins " + UUID.randomUUID(), List.of()).andReturn().getResponse());
        TestUsers.CreatedUser user = users.createUser(false);
        mvc.perform(patch(USERS + "/" + user.id()).with(admin).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("roleIds", List.of(id),
                                "version", userVersion(user.id())))))
                .andExpect(status().isOk());
        TestSession session = users.login(user.username(), TestUsers.PASSWORD, false);
        TestToken token = users.signInWithToken(user.username(), TestUsers.PASSWORD);
        mvc.perform(get(ROLES).with(session)).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCodes.FORBIDDEN));
        mvc.perform(get(ROLES).with(token)).andExpect(status().isForbidden());

        update(id, Map.of("permissions", List.of("USER_ADMIN"), "version", 0)).andExpect(status().isOk());
        mvc.perform(get(ROLES).with(session)).andExpect(status().isOk());
        mvc.perform(get(ROLES).with(token)).andExpect(status().isOk());

        update(id, Map.of("permissions", List.of(), "version", 1)).andExpect(status().isOk());
        mvc.perform(get(ROLES).with(session)).andExpect(status().isForbidden());
        mvc.perform(get(ROLES).with(token)).andExpect(status().isForbidden());
    }

    @Test // W24.3, D3, Q-SEC-5: the permissions by area and kind, areas only with the kinds that exist
    void permissions_areGroupedByAreaAndKind() throws Exception {
        mvc.perform(get("/api/v1/permissions").with(admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$.kinds", contains("READ", "BOOK", "REVERSE", "WRITE", "ADMIN")))
                .andExpect(jsonPath("$.areas[*].area", contains("STOCK", "SHOPPING", "INVENTORY", "RECIPE",
                        "MEALPLAN", "MASTERDATA", "KEYS", "JOURNAL", "SETTINGS", "USER")))
                .andExpect(jsonPath("$.areas[0].permissions[*].permission",
                        contains("STOCK_READ", "STOCK_BOOK", "STOCK_REVERSE")))
                .andExpect(jsonPath("$.areas[0].permissions[*].kind", contains("READ", "BOOK", "REVERSE")))
                .andExpect(jsonPath("$.areas[6].permissions[*].permission", contains("KEYS_WRITE")))
                .andExpect(jsonPath("$.areas[9].permissions[*].kind", contains("ADMIN")))
                .andExpect(jsonPath("$.areas[*].permissions[*].permission",
                        org.hamcrest.Matchers.containsInAnyOrder(Arrays.stream(Permission.values())
                                .map(Permission::name).toArray())));
    }

    private ResultActions create(String name, List<String> permissions) throws Exception {
        return mvc.perform(post(ROLES).with(admin).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("name", name, "permissions", permissions))));
    }

    private ResultActions update(long id, Map<String, ?> body) throws Exception {
        return mvc.perform(patch(ROLES + "/" + id).with(admin).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(body)));
    }

    private ResultActions deleteRole(long id, long version) throws Exception {
        return mvc.perform(delete(ROLES + "/" + id).with(admin).header(HttpHeaders.ACCEPT_LANGUAGE, "en")
                .header(HttpHeaders.IF_MATCH, Long.toString(version)));
    }

    private long version(long roleId) throws Exception {
        return json.readTree(mvc.perform(get(ROLES + "/" + roleId).with(admin)).andReturn().getResponse()
                .getContentAsString()).get("version").asLong();
    }

    private long userVersion(long userId) throws Exception {
        return json.readTree(mvc.perform(get(USERS + "/" + userId).with(admin)).andReturn().getResponse()
                .getContentAsString()).get("version").asLong();
    }

    private long id(MockHttpServletResponse response) throws Exception {
        return json.readTree(response.getContentAsString()).get("id").asLong();
    }
}
