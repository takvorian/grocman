package de.tiktak.grocman.security.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.security.domain.RoleService;
import de.tiktak.grocman.security.domain.SystemRole;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.ParallelRequests;
import de.tiktak.grocman.testsupport.TestSession;
import de.tiktak.grocman.testsupport.TestUsers;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * M1-B0 (4), D11: two requests taking the same name at once. Whether the check before saving or only the database's
 * unique constraint catches the second one, it gets the same answer: 409 {@code NAME_NOT_UNIQUE} on the field.
 */
@IntegrationTest
class ParallelNamesIT {

    private static final String ROLES = "/api/v1/roles";
    private static final String USERS = "/api/v1/users";
    private static final int ROUNDS = 10;

    @Autowired
    private MockMvc mvc;

    @Autowired
    private TestUsers users;

    @Autowired
    private JsonMapper json;

    @Autowired
    private RoleService roles;

    private TestSession admin;

    @BeforeEach
    void signIn() throws Exception {
        admin = users.loginWithPermissions(Permission.USER_ADMIN);
    }

    @Test // W24.3
    void rolesCreatedAtOnce_oneWins() throws Exception {
        for (int round = 0; round < ROUNDS; round++) {
            Map<String, Object> body = Map.of("name", unique(), "permissions", List.of());

            assertOneWins(ParallelRequests.run(2, () -> send(post(ROLES), body)), 201, RoleService.NAME_FIELD);
        }
    }

    @Test // W24.3
    void rolesRenamedAtOnce_oneWins() throws Exception {
        for (int round = 0; round < ROUNDS; round++) {
            long first = roles.createRole(unique(), Set.of());
            long second = roles.createRole(unique(), Set.of());
            Map<String, Object> body = Map.of("name", unique(), "version", 0);
            List<Callable<MockHttpServletResponse>> renames = List.of(
                    () -> send(patch(ROLES + "/" + first), body), () -> send(patch(ROLES + "/" + second), body));

            assertOneWins(ParallelRequests.run(renames), 200, RoleService.NAME_FIELD);
        }
    }

    @Test // W24.1
    void usersCreatedAtOnce_oneWins() throws Exception {
        long role = roles.systemRoleId(SystemRole.HOUSEHOLD);
        for (int round = 0; round < ROUNDS; round++) {
            Map<String, Object> body = Map.of("username", "race-" + UUID.randomUUID(), "displayName", "Race",
                    "roleIds", List.of(role));

            assertOneWins(ParallelRequests.run(2, () -> send(post(USERS), body)), 201, "username");
        }
    }

    private void assertOneWins(List<MockHttpServletResponse> responses, int success, String field) throws Exception {
        assertThat(responses).extracting(MockHttpServletResponse::getStatus)
                .containsExactlyInAnyOrder(success, 409);
        MockHttpServletResponse lost = responses.stream().filter(response -> response.getStatus() == 409)
                .findFirst().orElseThrow();
        JsonNode problem = json.readTree(lost.getContentAsString());
        assertThat(problem.path("code").asString()).isEqualTo(ErrorCodes.NAME_NOT_UNIQUE);
        assertThat(problem.path("errors")).hasSize(1);
        assertThat(problem.path("errors").path(0).path("field").asString()).isEqualTo(field);
        assertThat(problem.path("errors").path(0).path("code").asString())
                .isEqualTo(ErrorCodes.FIELD_NAME_NOT_UNIQUE);
    }

    private MockHttpServletResponse send(MockHttpServletRequestBuilder request, Object body) throws Exception {
        return mvc.perform(request.with(admin).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(body))).andReturn().getResponse();
    }

    private static String unique() {
        return "Race " + UUID.randomUUID();
    }
}
