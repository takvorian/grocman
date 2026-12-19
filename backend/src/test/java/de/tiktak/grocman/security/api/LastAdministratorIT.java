package de.tiktak.grocman.security.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.security.domain.RoleService;
import de.tiktak.grocman.security.domain.SystemRole;
import de.tiktak.grocman.testsupport.OwnDatabaseIntegrationTest;
import de.tiktak.grocman.testsupport.TestSession;
import de.tiktak.grocman.testsupport.TestUsers;
import de.tiktak.grocman.testsupport.TestUsers.CreatedUser;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * W24.4: the last active administrator who can sign in can neither be deleted, deactivated, demoted nor lose the
 * password, also when two administrators remove each other at the same moment. Runs on a database of its own
 * ({@link OwnDatabaseIntegrationTest}), where every administrator - the bootstrap administrator included - can be
 * taken away, so that the rule is tested for real on H2, MariaDB and PostgreSQL.
 */
@OwnDatabaseIntegrationTest
class LastAdministratorIT {

    private static final String USERS = "/api/v1/users";
    private static final int RACES = 8;
    private static final List<Integer> SUCCESS = List.of(200, 204);
    /**
     * 422: the rule; 409: the other change was committed first; 401 or 403: the loser's request was authorised only
     * after the winner had already deactivated, deleted, demoted or signed out the loser.
     */
    private static final List<Integer> LOST = List.of(422, 409, 401, 403);

    @Autowired
    private MockMvc mvc;

    @Autowired
    private TestUsers users;

    @Autowired
    private JsonMapper json;

    @Autowired
    private RoleService roles;

    /** Manages users without being an administrator: holds USER_ADMIN through a role of its own. */
    private TestSession manager;
    private long administratorRole;
    private long householdRole;

    @BeforeEach
    void signInAsManager() throws Exception {
        manager = users.loginWithPermissions(Permission.USER_ADMIN);
        administratorRole = roles.systemRoleId(SystemRole.ADMINISTRATOR);
        householdRole = roles.systemRoleId(SystemRole.HOUSEHOLD);
    }

    @Test // W24.4: none of the four ways removes the last administrator; the user stays unchanged
    void lastAdministrator_cannotBeRemoved() throws Exception {
        long last = users.createUser(SystemRole.ADMINISTRATOR).id();
        onlyAdministrators(last);

        rejected(patchUser(last, Map.of("active", false)));
        rejected(patchUser(last, Map.of("roleIds", List.of(householdRole))));
        rejected(mvc.perform(delete(USERS + "/" + last + "/password").with(manager)
                .header(HttpHeaders.IF_MATCH, Long.toString(version(last)))).andReturn().getResponse().getStatus(),
                last);
        rejected(mvc.perform(delete(USERS + "/" + last).with(manager)
                .header(HttpHeaders.IF_MATCH, Long.toString(version(last)))).andReturn().getResponse().getStatus(),
                last);

        JsonNode user = user(last);
        assertThat(user.get("active").asBoolean()).isTrue();
        assertThat(user.get("passwordSet").asBoolean()).isTrue();
        assertThat(isSignInAdministrator(user)).isTrue();
        // Changes that keep the administrator are fine.
        assertThat(patchUser(last, Map.of("displayName", "Still in charge", "roleIds",
                List.of(administratorRole, householdRole)))).isEqualTo(200);
        assertThat(mvc.perform(put(USERS + "/" + last + "/password").with(manager)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("password", "another-password", "version",
                                version(last)))))
                .andReturn().getResponse().getStatus()).isEqualTo(200);
    }

    @Test // W24.4: the last administrator can demote itself only when another administrator exists
    void ownAccount_followsTheSameRule() throws Exception {
        CreatedUser last = users.createUser(SystemRole.ADMINISTRATOR);
        onlyAdministrators(last.id());
        TestSession self = users.login(last.username(), TestUsers.PASSWORD, false);

        mvc.perform(patch(USERS + "/" + last.id()).with(self).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("active", false, "version", version(last.id())))))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value(ErrorCodes.LAST_ADMINISTRATOR));
        long other = users.createUser(SystemRole.ADMINISTRATOR).id();
        mvc.perform(patch(USERS + "/" + last.id()).with(self).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("roleIds", List.of(householdRole),
                                "version", version(last.id())))))
                .andExpect(status().isOk());
        assertThat(isSignInAdministrator(user(other))).isTrue();
    }

    @Test // W24.4: technical and inactive users with the role do not count; one with a pending password change does
    void onlyAdministratorsWhoCanSignInCount() throws Exception {
        long last = users.createUser(SystemRole.ADMINISTRATOR).id();
        onlyAdministrators(last);
        long technical = createUser(administratorRole, null);
        long inactive = createUser(administratorRole, "inactive-password");
        assertThat(patchUser(inactive, Map.of("active", false))).isEqualTo(200);

        rejected(patchUser(last, Map.of("active", false)));

        long pending = createUser(administratorRole, "pending-password");
        assertThat(user(pending).get("mustChangePassword").asBoolean()).isTrue();
        assertThat(patchUser(last, Map.of("active", false))).isEqualTo(200);
        rejected(mvc.perform(delete(USERS + "/" + pending + "/password").with(manager)
                .header(HttpHeaders.IF_MATCH, Long.toString(version(pending)))).andReturn().getResponse().getStatus(),
                pending);
        assertThat(isSignInAdministrator(user(technical))).isFalse();
    }

    @Test // W24.4: two administrators who remove each other at the same moment: exactly one wins, never none is left
    void mutualRemoval_leavesExactlyOneAdministrator() throws Exception {
        for (int race = 0; race < RACES; race++) {
            CreatedUser first = users.createUser(SystemRole.ADMINISTRATOR);
            CreatedUser second = users.createUser(SystemRole.ADMINISTRATOR);
            onlyAdministrators(first.id(), second.id());
            TestSession firstSession = users.login(first.username(), TestUsers.PASSWORD, false);
            TestSession secondSession = users.login(second.username(), TestUsers.PASSWORD, false);
            Removal removal = Removal.values()[race % Removal.values().length];
            MockHttpServletRequestBuilder firstRemovesSecond = removal.request(second.id(), version(second.id()), householdRole)
                    .with(firstSession);
            MockHttpServletRequestBuilder secondRemovesFirst = removal.request(first.id(), version(first.id()), householdRole)
                    .with(secondSession);

            List<Integer> statuses = inParallel(firstRemovesSecond, secondRemovesFirst);

            assertThat(statuses).as(removal + " " + statuses).filteredOn(SUCCESS::contains).hasSize(1);
            assertThat(statuses).as(removal + " " + statuses).allMatch(code -> SUCCESS.contains(code)
                    || LOST.contains(code));
            assertThat(signInAdministrators()).as(removal.name()).hasSize(1);
        }
    }

    /** The four ways of taking the administrator away from a user. */
    private enum Removal {
        DEMOTE, DEACTIVATE, REMOVE_PASSWORD, DELETE;

        MockHttpServletRequestBuilder request(long target, long version, long otherRole) {
            String user = USERS + "/" + target;
            return switch (this) {
                case DEMOTE -> patch(user).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"roleIds\":[" + otherRole + "],\"version\":" + version + "}");
                case DEACTIVATE -> patch(user).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"active\":false,\"version\":" + version + "}");
                case REMOVE_PASSWORD -> delete(user + "/password").header(HttpHeaders.IF_MATCH, Long.toString(version));
                case DELETE -> delete(user).header(HttpHeaders.IF_MATCH, Long.toString(version));
            };
        }
    }

    private List<Integer> inParallel(MockHttpServletRequestBuilder... requests) throws Exception {
        CyclicBarrier start = new CyclicBarrier(requests.length);
        List<Integer> statuses = new ArrayList<>();
        try (ExecutorService executor = Executors.newFixedThreadPool(requests.length)) {
            List<Future<Integer>> futures = new ArrayList<>();
            for (MockHttpServletRequestBuilder request : requests) {
                futures.add(executor.submit(() -> {
                    start.await();
                    return mvc.perform(request).andReturn().getResponse().getStatus();
                }));
            }
            for (Future<Integer> future : futures) {
                statuses.add(future.get());
            }
        }
        return statuses;
    }

    /** Deactivates every administrator who can sign in except {@code keep}, the bootstrap administrator included. */
    private void onlyAdministrators(long... keep) throws Exception {
        List<Long> kept = java.util.Arrays.stream(keep).boxed().toList();
        for (JsonNode user : signInAdministrators()) {
            long id = user.get("id").asLong();
            if (!kept.contains(id)) {
                assertThat(patchUser(id, Map.of("active", false))).isEqualTo(200);
            }
        }
        assertThat(signInAdministrators()).extracting(user -> user.get("id").asLong())
                .containsExactlyInAnyOrderElementsOf(kept);
    }

    private List<JsonNode> signInAdministrators() throws Exception {
        List<JsonNode> administrators = new ArrayList<>();
        JsonNode page = json.readTree(mvc.perform(get(USERS).with(manager).param("active", "true")
                .param("size", "500")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        for (JsonNode user : page.get("content")) {
            if (isSignInAdministrator(user)) {
                administrators.add(user);
            }
        }
        assertThat(page.get("totalElements").asLong()).isLessThan(500);
        return administrators;
    }

    private boolean isSignInAdministrator(JsonNode user) {
        boolean holdsRole = false;
        for (JsonNode role : user.get("roles")) {
            holdsRole |= role.get("id").asLong() == administratorRole;
        }
        return holdsRole && user.get("active").asBoolean() && user.get("passwordSet").asBoolean();
    }

    private long createUser(long role, String password) throws Exception {
        Map<String, Object> body = new java.util.HashMap<>(Map.of("username", "user-" + UUID.randomUUID(),
                "displayName", "Candidate", "roleIds", List.of(role)));
        if (password != null) {
            body.put("password", password);
        }
        return json.readTree(mvc.perform(post(USERS).with(manager).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(body))).andExpect(status().isCreated()).andReturn().getResponse()
                .getContentAsString()).get("id").asLong();
    }

    private int patchUser(long id, Map<String, Object> changes) throws Exception {
        Map<String, Object> body = new java.util.HashMap<>(changes);
        body.put("version", version(id));
        return mvc.perform(patch(USERS + "/" + id).with(manager).header(HttpHeaders.ACCEPT_LANGUAGE, "en")
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)))
                .andReturn().getResponse().getStatus();
    }

    private void rejected(int status) throws Exception {
        assertThat(status).isEqualTo(422);
    }

    private void rejected(int status, long stillAdministrator) throws Exception {
        rejected(status);
        assertThat(isSignInAdministrator(user(stillAdministrator))).isTrue();
    }

    private JsonNode user(long id) throws Exception {
        return json.readTree(mvc.perform(get(USERS + "/" + id).with(manager)).andExpect(status().isOk()).andReturn()
                .getResponse().getContentAsString());
    }

    private long version(long id) throws Exception {
        return user(id).get("version").asLong();
    }
}
