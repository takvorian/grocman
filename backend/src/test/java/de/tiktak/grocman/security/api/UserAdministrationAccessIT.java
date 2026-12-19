package de.tiktak.grocman.security.api;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.TestUsers;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/**
 * Q-SEC-5, Q-SEC-7, API-C-11: every endpoint of the user administration (W24) needs {@code USER_ADMIN}: 401 without
 * sign-in, 403 {@code FORBIDDEN} without the permission (session and token), 403 {@code PASSWORD_CHANGE_REQUIRED}
 * before the forced password change; 403 {@code SESSION_REQUIRED} with a token where a credential is created (D15).
 * The checks come before anything else, so the ids need not exist.
 */
@IntegrationTest
class UserAdministrationAccessIT {

    private static final String ANY = "/" + Long.MAX_VALUE;
    private static final String EMPTY = "{}";
    /*
     * Valid bodies: Spring MVC validates the body before method security checks the permission, so an invalid body
     * would be answered 400 before 403.
     */
    private static final String NEW_USER = "{\"username\":\"nobody\",\"displayName\":\"Nobody\",\"roleIds\":[1]}";
    private static final String NEW_PASSWORD = "{\"password\":\"long-enough-password\",\"version\":0}";
    private static final String NEW_TOKEN = "{\"name\":\"Script\"}";
    private static final String NEW_ROLE = "{\"name\":\"Nobody\",\"permissions\":[]}";
    /** D15: the endpoints that create a credential (user, password of another user, token) need a web session. */
    private static final Set<String> SESSION_ONLY = Set.of("POST /api/v1/users", "PUT /api/v1/users" + ANY + "/password",
            "POST /api/v1/users" + ANY + "/tokens");

    @Autowired
    private MockMvc mvc;

    @Autowired
    private TestUsers users;

    static Stream<Arguments> endpoints() {
        return Stream.of(
                Arguments.of(HttpMethod.GET, "/api/v1/users", EMPTY),
                Arguments.of(HttpMethod.POST, "/api/v1/users", NEW_USER),
                Arguments.of(HttpMethod.GET, "/api/v1/users" + ANY, EMPTY),
                Arguments.of(HttpMethod.PATCH, "/api/v1/users" + ANY, EMPTY),
                Arguments.of(HttpMethod.DELETE, "/api/v1/users" + ANY, EMPTY),
                Arguments.of(HttpMethod.PUT, "/api/v1/users" + ANY + "/password", NEW_PASSWORD),
                Arguments.of(HttpMethod.DELETE, "/api/v1/users" + ANY + "/password", EMPTY),
                Arguments.of(HttpMethod.GET, "/api/v1/users" + ANY + "/tokens", EMPTY),
                Arguments.of(HttpMethod.POST, "/api/v1/users" + ANY + "/tokens", NEW_TOKEN),
                Arguments.of(HttpMethod.DELETE, "/api/v1/users" + ANY + "/tokens" + ANY, EMPTY),
                Arguments.of(HttpMethod.GET, "/api/v1/roles", EMPTY),
                Arguments.of(HttpMethod.POST, "/api/v1/roles", NEW_ROLE),
                Arguments.of(HttpMethod.GET, "/api/v1/roles" + ANY, EMPTY),
                Arguments.of(HttpMethod.PATCH, "/api/v1/roles" + ANY, EMPTY),
                Arguments.of(HttpMethod.DELETE, "/api/v1/roles" + ANY, EMPTY),
                Arguments.of(HttpMethod.GET, "/api/v1/permissions", EMPTY));
    }

    @ParameterizedTest(name = "{0} {1}") // Q-SEC-1
    @MethodSource("endpoints")
    void anonymous_isUnauthenticated(HttpMethod method, String path, String body) throws Exception {
        call(method, path, body, users.anonymous()).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(ErrorCodes.UNAUTHENTICATED));
    }

    @ParameterizedTest(name = "{0} {1}") // Q-SEC-5, Q-SEC-7: every other permission is not enough
    @MethodSource("endpoints")
    void withoutUserAdmin_isForbidden(HttpMethod method, String path, String body) throws Exception {
        Permission[] allButUserAdmin = Stream.of(Permission.values())
                .filter(permission -> permission != Permission.USER_ADMIN).toArray(Permission[]::new);
        call(method, path, body, users.loginWithPermissions(allButUserAdmin)).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCodes.FORBIDDEN));
        String expected = isSessionOnly(method, path) ? ErrorCodes.SESSION_REQUIRED : ErrorCodes.FORBIDDEN;
        call(method, path, body, users.tokenWithPermissions(allButUserAdmin)).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(expected));
    }

    @ParameterizedTest(name = "{0} {1}") // W01.3: nothing before the forced password change
    @MethodSource("endpoints")
    void pendingPasswordChange_isForbidden(HttpMethod method, String path, String body) throws Exception {
        TestUsers.CreatedUser user = users.createUser(true, Permission.USER_ADMIN);
        call(method, path, body, users.login(user.username(), TestUsers.PASSWORD, false)).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCodes.PASSWORD_CHANGE_REQUIRED));
    }

    static Stream<Arguments> sessionOnlyEndpoints() {
        return endpoints().filter(arguments -> isSessionOnly((HttpMethod) arguments.get()[0],
                (String) arguments.get()[1]));
    }

    @ParameterizedTest(name = "{0} {1}") // D15, Q-SEC-3: a token cannot create credentials that outlive its revocation
    @MethodSource("sessionOnlyEndpoints")
    void credentialEndpoints_refuseTokensEvenWithUserAdmin(HttpMethod method, String path, String body)
            throws Exception {
        call(method, path, body, users.tokenWithPermissions(Permission.USER_ADMIN)).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCodes.SESSION_REQUIRED));
    }

    @org.junit.jupiter.api.Test
    void sessionOnlyEndpoints_areAllListed() {
        org.assertj.core.api.Assertions.assertThat(sessionOnlyEndpoints()).hasSize(SESSION_ONLY.size());
    }

    private static boolean isSessionOnly(HttpMethod method, String path) {
        return SESSION_ONLY.contains(method.name() + " " + path);
    }

    private ResultActions call(HttpMethod method, String path, String body, RequestPostProcessor client)
            throws Exception {
        return mvc.perform(request(method, path).with(client).header(HttpHeaders.IF_MATCH, "0")
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }
}
