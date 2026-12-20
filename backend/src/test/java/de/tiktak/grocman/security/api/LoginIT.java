package de.tiktak.grocman.security.api;

import static de.tiktak.grocman.testsupport.JsonAssertions.absent;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.security.domain.SystemRole;
import de.tiktak.grocman.security.persistence.UserAccountRepository;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.TestSession;
import de.tiktak.grocman.testsupport.TestUsers;
import de.tiktak.grocman.testsupport.TestUsers.CreatedUser;
import jakarta.servlet.http.Cookie;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.session.FindByIndexNameSessionRepository;
import org.springframework.session.Session;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Web sign-in and sign-out (API-AUTH, Q-SEC-2, D6, W01.2): session cookie, CSRF, session in the database. */
@IntegrationTest
class LoginIT {

    private static final String LOGIN = "/api/v1/auth/login";
    private static final String LOGOUT = "/api/v1/auth/logout";
    private static final String ME = "/api/v1/me";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private TestUsers users;

    @Autowired
    private UserAccountRepository userRepository;

    @Autowired
    private FindByIndexNameSessionRepository<? extends Session> sessions;

    @Test // Q-SEC-2: the single-page client gets the CSRF cookie with its first GET, readable by JavaScript
    void firstGet_issuesTheCsrfCookie() throws Exception {
        MockHttpServletResponse response = mvc.perform(get(ME)).andReturn().getResponse();

        Cookie cookie = response.getCookie(TestSession.CSRF_COOKIE);
        assertThat(cookie).isNotNull();
        assertThat(cookie.getPath()).isEqualTo("/");
        assertThat(cookie.getAttribute("SameSite")).isEqualTo("Strict");
        assertThat(cookie.isHttpOnly()).isFalse();
        assertThat(cookie.getSecure()).isFalse();
        mvc.perform(get(ME).with(users.anonymous()))
                .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE));
    }

    @Test // API-AUTH, Q-SEC-2: the answer is the user; the session cookie is HttpOnly, SameSite=Strict, per browser session
    void login_startsASessionAndAnswersWithTheUser() throws Exception {
        CreatedUser user = users.createUser(false, Permission.STOCK_READ, Permission.RECIPE_READ);
        TestSession client = users.anonymous();

        MockHttpServletResponse response = login(client, user.username(), TestUsers.PASSWORD, false)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(user.id()))
                .andExpect(jsonPath("$.username").value(user.username()))
                .andExpect(jsonPath("$.displayName").value("Test " + user.username()))
                .andExpect(jsonPath("$.permissions", contains("STOCK_READ", "RECIPE_READ")))
                .andExpect(jsonPath("$.roles[0].name").value("role-" + user.username()))
                .andExpect(jsonPath("$.mustChangePassword").value(false))
                .andExpect(absent("$", "password"))
                .andReturn().getResponse();

        String cookie = setCookie(response, TestSession.SESSION_COOKIE);
        assertThat(cookie).contains("HttpOnly", "SameSite=Strict", "Path=/").doesNotContain("Max-Age", "Secure");
        TestSession session = client.withSessionId(response.getCookie(TestSession.SESSION_COOKIE).getValue());
        mvc.perform(get(ME).with(session)).andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(user.id()));
        assertThat(storedSession(session).getMaxInactiveInterval()).isEqualTo(Duration.ofHours(12)); // D6
    }

    @Test // Q-SEC-2: "stay signed in" makes the cookie persistent and the idle timeout 30 days
    void rememberMe_persistsTheCookieForThirtyDaysOfInactivity() throws Exception {
        CreatedUser user = users.createUser(false);
        TestSession session = users.login(user.username(), TestUsers.PASSWORD, true);

        assertThat(storedSession(session).getMaxInactiveInterval()).isEqualTo(Duration.ofDays(30));
        MockHttpServletResponse response = login(users.anonymous(), user.username(), TestUsers.PASSWORD, true)
                .andReturn().getResponse();
        assertThat(setCookie(response, TestSession.SESSION_COOKIE)).contains("Max-Age=" + Duration.ofDays(30).toSeconds(),
                "Expires=");
    }

    @Test // Q-SEC-2: cookies of a secure request carry the Secure flag
    void secureRequest_getsSecureCookies() throws Exception {
        CreatedUser user = users.createUser(false);
        TestSession client = users.anonymous();

        MockHttpServletResponse response = mvc.perform(withLoginBody(post(LOGIN).secure(true).with(client),
                user.username(), TestUsers.PASSWORD)).andExpect(status().isOk()).andReturn().getResponse();

        assertThat(setCookie(response, TestSession.SESSION_COOKIE)).contains("Secure");
        assertThat(mvc.perform(get(ME).secure(true)).andReturn().getResponse().getCookie(TestSession.CSRF_COOKIE)
                .getSecure()).isTrue();
    }

    @Test // Q-SEC-2: a new session id at every sign-in (session fixation); the previous session ends
    void login_alwaysStartsANewSession() throws Exception {
        CreatedUser user = users.createUser(false);
        TestSession first = users.login(user.username(), TestUsers.PASSWORD, false);

        MockHttpServletResponse response = login(first, user.username(), TestUsers.PASSWORD, false)
                .andExpect(status().isOk()).andReturn().getResponse();

        String second = response.getCookie(TestSession.SESSION_COOKIE).getValue();
        assertThat(second).isNotEqualTo(first.sessionId());
        assertThat(sessions.findById(sessionId(first))).isNull();
        mvc.perform(get(ME).with(first)).andExpect(status().isUnauthorized());
        mvc.perform(get(ME).with(first.withSessionId(second))).andExpect(status().isOk());
    }

    @Test // Q-SEC-2: the sign-in itself needs the CSRF token
    void login_withoutCsrfToken_isRejected() throws Exception {
        CreatedUser user = users.createUser(false);
        TestSession client = users.anonymous();

        mvc.perform(withLoginBody(post(LOGIN).with(client.withoutCsrfHeader()), user.username(), TestUsers.PASSWORD)
                        .header(HttpHeaders.ACCEPT_LANGUAGE, "de"))
                .andExpect(status().isForbidden())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value(ErrorCodes.CSRF_TOKEN_INVALID))
                .andExpect(jsonPath("$.detail").value(containsString("neu laden")))
                .andExpect(header().string(HttpHeaders.SET_COOKIE, not(containsString(TestSession.SESSION_COOKIE))));
        mvc.perform(withLoginBody(post(LOGIN), user.username(), TestUsers.PASSWORD))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCodes.CSRF_TOKEN_INVALID));
        mvc.perform(withLoginBody(post(LOGIN).with(new TestSession(null, null, "forged")).header(
                        TestSession.CSRF_HEADER, "other"), user.username(), TestUsers.PASSWORD))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCodes.CSRF_TOKEN_INVALID));
    }

    @Test // W01.2: wrong user name, wrong password, inactive user, user without password: the same answer
    void failedLogins_areIndistinguishable() throws Exception {
        CreatedUser inactive = users.createUser(false);
        userRepository.findById(inactive.id()).ifPresent(account -> {
            account.setActive(false);
            userRepository.save(account);
        });
        CreatedUser withoutPassword = users.createUser(false);
        userRepository.findById(withoutPassword.id()).ifPresent(account -> {
            account.setPassword(null, false);
            userRepository.save(account);
        });
        CreatedUser active = users.createUser(false);

        List<String> bodies = Stream.of(
                        new String[] {"nobody-" + active.username(), TestUsers.PASSWORD},
                        new String[] {active.username(), "wrong-password"},
                        new String[] {inactive.username(), TestUsers.PASSWORD},
                        new String[] {withoutPassword.username(), TestUsers.PASSWORD},
                        new String[] {active.username(), "x".repeat(200)})
                .map(credentials -> failedLogin(credentials[0], credentials[1])).toList();

        assertThat(bodies).hasSize(5).allSatisfy(body -> assertThat(body).isEqualTo(bodies.getFirst()));
    }

    private String failedLogin(String username, String password) {
        try {
            return login(users.anonymous(), username, password, false)
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value(ErrorCodes.INVALID_CREDENTIALS))
                    .andExpect(jsonPath("$.detail").value("The user name or the password is wrong."))
                    .andExpect(header().doesNotExist(HttpHeaders.WWW_AUTHENTICATE))
                    .andReturn().getResponse().getContentAsString();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @Test // user names are compared case-insensitively
    void username_isCaseInsensitive() throws Exception {
        CreatedUser user = users.createUser(SystemRole.READ_ONLY);

        login(users.anonymous(), "  " + user.username().toUpperCase(java.util.Locale.ROOT), TestUsers.PASSWORD, false)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value(user.username()))
                .andExpect(jsonPath("$.permissions.length()").value(Permission.readPermissions().size()));
    }

    @Test // API-C-5: a request without session is 401 as problem details, never a login dialog or redirect
    void requestWithoutSession_isUnauthenticated() throws Exception {
        mvc.perform(get(ME).header(HttpHeaders.ACCEPT_LANGUAGE, "de"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(header().string(HttpHeaders.CONTENT_LANGUAGE, "de"))
                .andExpect(header().doesNotExist(HttpHeaders.WWW_AUTHENTICATE))
                .andExpect(header().doesNotExist(HttpHeaders.LOCATION))
                .andExpect(jsonPath("$.code").value(ErrorCodes.UNAUTHENTICATED))
                .andExpect(jsonPath("$.detail").value("Bitte melden Sie sich an."))
                .andExpect(jsonPath("$.instance").value(ME));
        mvc.perform(get(ME).with(new TestSession(null, "unknown-session", "x")))
                .andExpect(status().isUnauthorized());
    }

    @Test // API-AUTH: sign-out ends the session and clears its cookie; it needs the CSRF token
    void logout_endsTheSession() throws Exception {
        TestSession session = users.loginWithPermissions();

        mvc.perform(post(LOGOUT).with(session.withoutCsrfHeader())).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCodes.CSRF_TOKEN_INVALID));
        MockHttpServletResponse response = mvc.perform(post(LOGOUT).with(session))
                .andExpect(status().isNoContent()).andReturn().getResponse();

        assertThat(setCookie(response, TestSession.SESSION_COOKIE)).contains("Max-Age=0");
        assertThat(sessions.findById(sessionId(session))).isNull();
        mvc.perform(get(ME).with(session)).andExpect(status().isUnauthorized());
        mvc.perform(post(LOGOUT).with(session)).andExpect(status().isUnauthorized());
    }

    @Test // API-C-1: missing fields are field errors, not failed sign-ins
    void loginWithoutPassword_isValidationFailure() throws Exception {
        mvc.perform(post(LOGIN).with(users.anonymous()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"someone\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("password"))
                .andExpect(jsonPath("$.errors[0].code").value("NOT_NULL"));
    }

    @Test // Q-SEC-2: a token request never uses or creates a session, even with a valid session cookie
    void bearerTokenRequest_ignoresTheSession() throws Exception {
        TestSession session = users.loginWithPermissions();

        mvc.perform(get(ME).with(session).header(HttpHeaders.AUTHORIZATION, "Bearer some-token"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(ErrorCodes.UNAUTHENTICATED))
                .andExpect(header().string(HttpHeaders.SET_COOKIE, not(containsString(TestSession.SESSION_COOKIE))));
        mvc.perform(get("/actuator/health").header(HttpHeaders.AUTHORIZATION, "Bearer some-token"))
                .andExpect(status().isOk());
    }

    @Test // Q-SEC-2: sign-in with a bearer header never starts a session, with or without CSRF token
    void loginWithBearerToken_isRejected() throws Exception {
        CreatedUser user = users.createUser(false);

        for (MockHttpServletRequestBuilder request : List.of(post(LOGIN), post(LOGIN).with(users.anonymous()))) {
            MockHttpServletResponse response = mvc.perform(withLoginBody(request, user.username(), TestUsers.PASSWORD)
                            .header(HttpHeaders.AUTHORIZATION, "Bearer junk"))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value(ErrorCodes.UNAUTHENTICATED))
                    .andReturn().getResponse();
            assertThat(response.getCookie(TestSession.SESSION_COOKIE)).isNull();
        }
    }

    @Test // Q-SEC-2: sign-out with a bearer header does not touch the session of the cookie
    void logoutWithBearerToken_isRejected() throws Exception {
        TestSession session = users.loginWithPermissions();

        mvc.perform(post(LOGOUT).with(session).header(HttpHeaders.AUTHORIZATION, "Bearer junk"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(ErrorCodes.UNAUTHENTICATED));

        mvc.perform(get(ME).with(session)).andExpect(status().isOk());
    }

    @Test // H1: sign-in and sign-out renew the CSRF token; the response carries the new cookie
    void loginAndLogout_renewTheCsrfToken() throws Exception {
        CreatedUser user = users.createUser(false);
        TestSession client = users.anonymous();

        MockHttpServletResponse loggedIn = login(client, user.username(), TestUsers.PASSWORD, false)
                .andExpect(status().isOk()).andReturn().getResponse();
        String renewed = loggedIn.getCookie(TestSession.CSRF_COOKIE).getValue();
        String sessionId = loggedIn.getCookie(TestSession.SESSION_COOKIE).getValue();
        assertThat(renewed).isNotEqualTo(client.csrfToken());

        // The browser now holds the new cookie: a header with the old token no longer matches.
        mvc.perform(post(LOGOUT).with(new TestSession(null, sessionId, renewed).withoutCsrfHeader())
                        .header(TestSession.CSRF_HEADER, client.csrfToken()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCodes.CSRF_TOKEN_INVALID));
        MockHttpServletResponse loggedOut = mvc.perform(post(LOGOUT).with(new TestSession(null, sessionId, renewed)))
                .andExpect(status().isNoContent()).andReturn().getResponse();
        assertThat(loggedOut.getCookie(TestSession.CSRF_COOKIE).getValue()).isNotEqualTo(renewed);
    }

    private ResultActions login(TestSession client, String username, String password, boolean rememberMe)
            throws Exception {
        return mvc.perform(post(LOGIN).with(client).contentType(MediaType.APPLICATION_JSON)
                .content(users.loginBody(username, password, rememberMe)));
    }

    private MockHttpServletRequestBuilder withLoginBody(MockHttpServletRequestBuilder request, String username,
            String password) {
        return request.contentType(MediaType.APPLICATION_JSON).content(users.loginBody(username, password, false));
    }

    private Session storedSession(TestSession session) {
        return sessions.findById(sessionId(session));
    }

    /** The cookie carries the session id Base64-encoded (Spring Session's DefaultCookieSerializer). */
    static String sessionId(TestSession session) {
        return new String(Base64.getDecoder().decode(session.sessionId()), StandardCharsets.UTF_8);
    }

    static String setCookie(MockHttpServletResponse response, String name) {
        return response.getHeaders(HttpHeaders.SET_COOKIE).stream().filter(value -> value.startsWith(name + "="))
                .reduce((first, last) -> last)
                .orElseThrow(() -> new AssertionError("No Set-Cookie " + name + " in " + response.getHeaderNames()));
    }
}
