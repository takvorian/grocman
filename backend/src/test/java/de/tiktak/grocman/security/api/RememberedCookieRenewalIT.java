package de.tiktak.grocman.security.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.MutableClock;
import de.tiktak.grocman.testsupport.TestSession;
import de.tiktak.grocman.testsupport.TestUsers;
import de.tiktak.grocman.testsupport.TestUsers.CreatedUser;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;

/** Q-SEC-2: "stay signed in" lasts until 30 days without use, so the cookie is renewed while the session is used. */
@IntegrationTest
class RememberedCookieRenewalIT {

    private static final String ME = "/api/v1/me";
    private static final String LOGOUT = "/api/v1/auth/logout";
    private static final Duration TWO_DAYS = Duration.ofDays(2);
    private static final String THIRTY_DAYS = "Max-Age=" + Duration.ofDays(30).toSeconds();

    @Autowired
    private MockMvc mvc;
    @Autowired
    private TestUsers users;
    @Autowired
    private MutableClock clock;

    @TestConfiguration
    static class TestClock {

        @Bean
        MutableClock testClock() {
            return new MutableClock(Instant.parse("2026-12-18T10:00:00Z"));
        }
    }

    @Test // Q-SEC-2: day 2 renews the cookie with a fresh Max-Age, a second request that day does not
    void rememberedSession_renewsItsCookieOncePerDay() throws Exception {
        TestSession session = remembered(true);
        assertThat(sessionCookies(me(session))).as("the same day as the sign-in").isEmpty();

        clock.advance(TWO_DAYS);

        MockHttpServletResponse renewed = me(session);
        assertThat(sessionCookies(renewed)).singleElement().asString()
                .startsWith(TestSession.SESSION_COOKIE + "=").contains(THIRTY_DAYS, "HttpOnly", "SameSite=Strict",
                        "Path=/");
        assertThat(sessionCookies(me(session))).as("a second request the same day").isEmpty();
    }

    @Test // Q-SEC-2: a session without "stay signed in" keeps its session cookie
    void sessionWithoutStaySignedIn_isNeverRenewed() throws Exception {
        TestSession session = remembered(false);

        clock.advance(TWO_DAYS);

        assertThat(sessionCookies(me(session))).isEmpty();
    }

    @Test // API-AUTH: sign-out still clears the cookie, also when a renewal is due
    void signOut_clearsTheCookieAlsoWhenARenewalIsDue() throws Exception {
        TestSession session = remembered(true);
        clock.advance(TWO_DAYS);

        MockHttpServletResponse response = mvc.perform(post(LOGOUT).with(session))
                .andExpect(status().isNoContent()).andReturn().getResponse();

        assertThat(LoginIT.setCookie(response, TestSession.SESSION_COOKIE)).contains("Max-Age=0");
    }

    private TestSession remembered(boolean rememberMe) throws Exception {
        CreatedUser user = users.createUser(false);
        return users.login(user.username(), TestUsers.PASSWORD, rememberMe);
    }

    private MockHttpServletResponse me(TestSession session) throws Exception {
        return mvc.perform(get(ME).with(session)).andExpect(status().isOk()).andReturn().getResponse();
    }

    private static List<String> sessionCookies(MockHttpServletResponse response) {
        return response.getHeaders(HttpHeaders.SET_COOKIE).stream()
                .filter(value -> value.startsWith(TestSession.SESSION_COOKIE + "=")).toList();
    }
}
