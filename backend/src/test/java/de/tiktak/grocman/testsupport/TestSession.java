package de.tiktak.grocman.testsupport;

import de.tiktak.grocman.security.api.SessionCookies;
import jakarta.servlet.http.Cookie;
import org.jspecify.annotations.Nullable;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/**
 * A browser-like client state for MockMvc requests through the real filter chain: the session cookie
 * {@code GROCMAN_SESSION} (absent before sign-in) and the CSRF cookie {@code XSRF-TOKEN} with the matching header
 * {@code X-XSRF-TOKEN}. Use as {@code mvc.perform(get(...).with(session))}.
 *
 * @param userId the signed-in user, {@code null} for an anonymous client
 * @param sessionId value of the session cookie, {@code null} for an anonymous client
 * @param csrfToken value of the CSRF cookie and header
 */
public record TestSession(@Nullable Long userId, @Nullable String sessionId, String csrfToken)
        implements RequestPostProcessor {

    public static final String SESSION_COOKIE = SessionCookies.SESSION_COOKIE;
    public static final String CSRF_COOKIE = SessionCookies.CSRF_COOKIE;
    public static final String CSRF_HEADER = SessionCookies.CSRF_HEADER;

    @Override
    public MockHttpServletRequest postProcessRequest(MockHttpServletRequest request) {
        if (sessionId != null) {
            request.setCookies(appended(request.getCookies(), new Cookie(SESSION_COOKIE, sessionId)));
        }
        request.setCookies(appended(request.getCookies(), new Cookie(CSRF_COOKIE, csrfToken)));
        request.addHeader(CSRF_HEADER, csrfToken);
        return request;
    }

    /** The same client without CSRF header (the cookies stay), to provoke CSRF failures. */
    public RequestPostProcessor withoutCsrfHeader() {
        return request -> {
            if (sessionId != null) {
                request.setCookies(appended(request.getCookies(), new Cookie(SESSION_COOKIE, sessionId)));
            }
            request.setCookies(appended(request.getCookies(), new Cookie(CSRF_COOKIE, csrfToken)));
            return request;
        };
    }

    /** The same client with a different session cookie value (e.g. one that was ended). */
    public TestSession withSessionId(@Nullable String otherSessionId) {
        return new TestSession(userId, otherSessionId, csrfToken);
    }

    private static Cookie[] appended(Cookie @Nullable [] cookies, Cookie cookie) {
        if (cookies == null) {
            return new Cookie[] {cookie};
        }
        Cookie[] result = java.util.Arrays.copyOf(cookies, cookies.length + 1);
        result[cookies.length] = cookie;
        return result;
    }
}
