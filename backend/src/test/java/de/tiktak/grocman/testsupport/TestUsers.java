package de.tiktak.grocman.testsupport;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import de.tiktak.grocman.security.domain.AuthenticatedUser;
import de.tiktak.grocman.security.domain.NewUserAccount;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.security.domain.RoleService;
import de.tiktak.grocman.security.domain.SystemRole;
import de.tiktak.grocman.security.domain.UserAccountService;
import jakarta.servlet.http.Cookie;
import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;
import org.springframework.boot.test.context.TestComponent;
import org.springframework.boot.webmvc.test.autoconfigure.MockMvcBuilderCustomizer;
import org.springframework.boot.webmvc.test.autoconfigure.MockMvcPrint;
import org.springframework.boot.webmvc.test.autoconfigure.SpringBootMockMvcBuilderCustomizer;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.setup.DefaultMockMvcBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.json.JsonMapper;

/**
 * How integration tests act as a user (part of every {@link IntegrationTest} context). Two variants:
 *
 * <h2>Real sign-in (full filter chain, session in the database, CSRF cookie and header)</h2>
 * <pre>{@code
 * @Autowired TestUsers users;
 * TestSession session = users.loginWithPermissions(Permission.STOCK_READ);
 * mvc.perform(post("/api/v1/...").with(session)...);          // carries session cookie, XSRF cookie and header
 * }</pre>
 * {@link #loginAsAdministrator()} (all permissions), {@link #loginAsBootstrapAdministrator()} (the administrator
 * created at start-up, password change pending; never change its password in a test), {@link #anonymous()} (only the
 * CSRF cookie), {@link #createUser} + {@link #login} for special cases.
 *
 * <h2>Personal access token (full filter chain, like the app)</h2>
 * <pre>{@code
 * TestToken token = users.tokenWithPermissions(Permission.STOCK_READ);   // POST /auth/tokens
 * mvc.perform(get("/api/v1/...").with(token));                         // Authorization: Bearer …, nothing else
 * }</pre>
 * {@link #signInWithToken} for a given user (e.g. one created with {@link #createUser}).
 *
 * <h2>Cheap (no user in the database, no sign-in request)</h2>
 * <pre>{@code
 * mvc.perform(post("/api/v1/...").with(TestUsers.withPermissions(Permission.STOCK_BOOK))...);
 * MockMvc mvc = TestUsers.mockMvc(context, TestUsers.withPermissions(...));  // default for every request
 * }</pre>
 * The request is authenticated as a synthetic user ({@link #SYNTHETIC_USER_ID}) and carries a valid CSRF cookie and
 * header; filter chain, CSRF check and method security run as usual. Audit columns get the synthetic id. Requests that
 * store a record with a foreign key to its user (bookings) need a user that exists: {@link #existing}.
 */
@TestComponent
public class TestUsers {

    /** Bootstrap administrator of the test database (application-test.yaml). */
    public static final String BOOTSTRAP_ADMIN_USERNAME = "admin";
    public static final String BOOTSTRAP_ADMIN_PASSWORD = "test-admin-password";
    /** Password of every user created by {@link #createUser}. */
    public static final String PASSWORD = "correct-horse-battery";
    /** User id of the cheap variant. */
    public static final long SYNTHETIC_USER_ID = 0L;

    private static final String LOGIN = "/api/v1/auth/login";
    private static final String TOKEN_SIGN_IN = "/api/v1/auth/tokens";
    private static final String ME = "/api/v1/me";

    private final MockMvc mvc;
    private final UserAccountService accounts;
    private final RoleService roles;
    private final JsonMapper json;

    public TestUsers(MockMvc mvc, UserAccountService accounts, RoleService roles, JsonMapper json) {
        this.mvc = mvc;
        this.accounts = accounts;
        this.roles = roles;
        this.json = json;
    }

    // --- cheap variant -----------------------------------------------------------------------------------------

    /** Authenticated as a synthetic user with exactly these permissions, with a valid CSRF token. */
    public static RequestPostProcessor withPermissions(Permission... permissions) {
        return as(new AuthenticatedUser(SYNTHETIC_USER_ID, "synthetic-user", permissionSet(permissions), false));
    }

    /** Like {@link #withPermissions}, but as a user created in the database, without signing in. */
    public AuthenticatedUser existing(Permission... permissions) {
        CreatedUser user = createUser(false, permissions);
        return new AuthenticatedUser(user.id(), user.username(), permissionSet(permissions), false);
    }

    /** Authenticated as the given (synthetic) user, with a valid CSRF token. */
    public static RequestPostProcessor as(AuthenticatedUser user) {
        RequestPostProcessor authenticated = authentication(
                UsernamePasswordAuthenticationToken.authenticated(user, null, user.authorities()));
        TestSession csrf = new TestSession(null, null, UUID.randomUUID().toString());
        return request -> csrf.postProcessRequest(authenticated.postProcessRequest(request));
    }

    /** A MockMvc like the autowired one (all filters, Spring Security) that applies {@code user} to every request. */
    public static MockMvc mockMvc(WebApplicationContext context, RequestPostProcessor user) {
        DefaultMockMvcBuilder builder = MockMvcBuilders.webAppContextSetup(context);
        context.getBeanProvider(MockMvcBuilderCustomizer.class).orderedStream()
                .map(customizer -> customizer instanceof SpringBootMockMvcBuilderCustomizer ? filtersOnly(context)
                        : customizer)
                .forEach(customizer -> customizer.customize(builder));
        return builder.defaultRequest(get("/").with(user)).build();
    }

    /** Boot's customizer registers its result printer once per context: a second instance adds only the filters. */
    private static MockMvcBuilderCustomizer filtersOnly(WebApplicationContext context) {
        SpringBootMockMvcBuilderCustomizer filters = new SpringBootMockMvcBuilderCustomizer(context);
        filters.setAddFilters(true);
        filters.setPrint(MockMvcPrint.NONE);
        return filters;
    }

    // --- real sign-in -------------------------------------------------------------------------------------------

    /** An anonymous client that has fetched its CSRF cookie with a first GET (like the web client). */
    public TestSession anonymous() throws Exception {
        MockHttpServletResponse response = mvc.perform(get(ME)).andReturn().getResponse();
        Cookie csrf = response.getCookie(TestSession.CSRF_COOKIE);
        if (csrf == null) {
            throw new IllegalStateException("No CSRF cookie issued");
        }
        return new TestSession(null, null, csrf.getValue());
    }

    /** Creates a user with an own role holding exactly these permissions; password {@link #PASSWORD}. */
    public CreatedUser createUser(boolean mustChangePassword, Permission... permissions) {
        String name = uniqueName();
        long roleId = roles.createRole("role-" + name, permissionSet(permissions));
        return create(name, roleId, mustChangePassword);
    }

    /** Creates a user with this name and an own role without permissions; password {@link #PASSWORD}. */
    public CreatedUser createUser(String username) {
        long roleId = roles.createRole("role-" + uniqueName(), permissionSet());
        return create(username, roleId, false);
    }

    /** Creates a user with a shipped role; password {@link #PASSWORD}. */
    public CreatedUser createUser(SystemRole role) {
        return create(uniqueName(), roles.systemRoleId(role), false);
    }

    public TestSession loginWithPermissions(Permission... permissions) throws Exception {
        CreatedUser user = createUser(false, permissions);
        return login(user.username(), PASSWORD, false);
    }

    public TestSession loginAsAdministrator() throws Exception {
        return login(createUser(SystemRole.ADMINISTRATOR).username(), PASSWORD, false);
    }

    /** The administrator created at start-up (Q-SEC-8): must change the password, so only GET /me etc. work. */
    public TestSession loginAsBootstrapAdministrator() throws Exception {
        return login(BOOTSTRAP_ADMIN_USERNAME, BOOTSTRAP_ADMIN_PASSWORD, false);
    }

    /** Signs in through {@code POST /auth/login}; fails unless the answer is 200. */
    public TestSession login(String username, String password, boolean rememberMe) throws Exception {
        TestSession client = anonymous();
        MockHttpServletResponse response = mvc.perform(post(LOGIN).with(client)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginBody(username, password, rememberMe)))
                .andReturn().getResponse();
        Cookie session = response.getCookie(TestSession.SESSION_COOKIE);
        if (response.getStatus() != HttpStatus.OK.value() || session == null) {
            throw new IllegalStateException("Sign-in failed with " + response.getStatus() + ": "
                    + response.getContentAsString());
        }
        long userId = json.readTree(response.getContentAsString()).get("id").asLong();
        Cookie renewedCsrf = response.getCookie(TestSession.CSRF_COOKIE); // H1: new token with the sign-in
        return new TestSession(userId, session.getValue(),
                renewedCsrf == null ? client.csrfToken() : renewedCsrf.getValue());
    }

    // --- personal access token ---------------------------------------------------------------------------------

    /** Creates a user with exactly these permissions and signs in with a token (the app's sign-in). */
    public TestToken tokenWithPermissions(Permission... permissions) throws Exception {
        CreatedUser user = createUser(false, permissions);
        return signInWithToken(user.username(), PASSWORD);
    }

    /** Signs in through {@code POST /auth/tokens}; fails unless the answer is 201. */
    public TestToken signInWithToken(String username, String password) throws Exception {
        MockHttpServletResponse response = mvc.perform(post(TOKEN_SIGN_IN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(tokenSignInBody(username, password, "Test device")))
                .andReturn().getResponse();
        if (response.getStatus() != HttpStatus.CREATED.value()) {
            throw new IllegalStateException("Token sign-in failed with " + response.getStatus() + ": "
                    + response.getContentAsString());
        }
        var body = json.readTree(response.getContentAsString());
        return new TestToken(body.get("user").get("id").asLong(), body.get("accessToken").get("id").asLong(),
                body.get("token").asString());
    }

    /** JSON body of a token sign-in request. */
    public String tokenSignInBody(String username, String password, String deviceName) {
        return json.writeValueAsString(new TokenSignInBody(username, password, deviceName));
    }

    /** JSON body of a sign-in request. */
    public String loginBody(String username, String password, boolean rememberMe) {
        return json.writeValueAsString(new LoginBody(username, password, rememberMe));
    }

    private CreatedUser create(String username, long roleId, boolean mustChangePassword) {
        long id = accounts.createUser(new NewUserAccount(username, "Test " + username, null, null, Set.of(roleId),
                PASSWORD, mustChangePassword));
        return new CreatedUser(id, username);
    }

    private static Set<Permission> permissionSet(Permission... permissions) {
        Set<Permission> set = EnumSet.noneOf(Permission.class);
        set.addAll(Set.of(permissions));
        return set;
    }

    private static String uniqueName() {
        return "user-" + UUID.randomUUID();
    }

    /** A user created by {@link #createUser}. */
    public record CreatedUser(long id, String username) {
    }

    private record LoginBody(String username, String password, Boolean rememberMe) {
    }

    private record TokenSignInBody(String username, String password, String deviceName) {
    }
}
