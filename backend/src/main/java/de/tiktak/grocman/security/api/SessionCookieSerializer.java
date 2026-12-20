package de.tiktak.grocman.security.api;

import org.springframework.session.web.http.DefaultCookieSerializer;

/**
 * Session cookie (Q-SEC-2): HttpOnly, SameSite, path; Secure follows the request. "Stay signed in" makes it persistent
 * with a Max-Age of the server-side idle timeout of such a session ({@link SessionSettings#rememberMeIdleTimeout()},
 * 30 days) instead of Spring Session's {@code Integer.MAX_VALUE} seconds. Spring Session writes the cookie only for a
 * new or changed session id; {@link RememberedCookieRenewal} writes it again while the session is used, so that it
 * ends after 30 days without use, like the session. Set here rather than through
 * {@code server.servlet.session.cookie.*}, which a mock or WAR servlet context ignores.
 */
public final class SessionCookieSerializer extends DefaultCookieSerializer {

    private final int rememberMeMaxAgeSeconds;

    public SessionCookieSerializer(SessionSettings settings) {
        this.rememberMeMaxAgeSeconds = Math.toIntExact(settings.rememberMeIdleTimeout().toSeconds());
        setCookieName(SessionCookies.SESSION_COOKIE);
        setUseHttpOnlyCookie(true);
        setSameSite(SessionCookies.SAME_SITE);
        setCookiePath(SessionCookies.PATH);
        setRememberMeRequestAttribute(WebSessions.REMEMBER_ME_ATTRIBUTE);
    }

    /** A "stay signed in" cookie gets the remember-me idle timeout; a cookie that is cleared keeps its Max-Age 0. */
    @Override
    public void writeCookieValue(CookieValue cookieValue) {
        boolean rememberMe = cookieValue.getRequest().getAttribute(WebSessions.REMEMBER_ME_ATTRIBUTE) != null;
        if (cookieValue.getCookieMaxAge() < 0 && rememberMe) {
            cookieValue.setCookieMaxAge(rememberMeMaxAgeSeconds);
        }
        super.writeCookieValue(cookieValue);
    }
}
