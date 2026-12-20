package de.tiktak.grocman.security.api;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import org.springframework.session.web.http.CookieSerializer.CookieValue;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Q-SEC-2: "stay signed in" means signed in until {@link SessionSettings#rememberMeIdleTimeout()} without use. Spring
 * Session writes the cookie only when the session id is new or changes, so a persistent cookie would end that long
 * after the sign-in however active the user is. A request of a remembered session therefore writes the cookie again,
 * with the same attributes and a fresh Max-Age, when it was last written more than {@link #RENEWAL_INTERVAL} ago. A
 * session without "stay signed in" keeps its session cookie; requests with a bearer token are left alone.
 */
@Component
public class RememberedCookieRenewal extends OncePerRequestFilter {

    /** The cookie is written at most once per interval, so that not every response carries it. */
    static final Duration RENEWAL_INTERVAL = Duration.ofDays(1);

    private final WebSessions webSessions;
    private final SessionCookieSerializer cookies;
    private final Clock clock;

    public RememberedCookieRenewal(WebSessions webSessions, SessionCookieSerializer cookies, Clock clock) {
        this.webSessions = webSessions;
        this.cookies = cookies;
        this.clock = clock;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        HttpSession session = ApiSecurity.isBearerTokenRequest(request) ? null : request.getSession(false);
        if (session != null && webSessions.isRemembered(session) && cookieIsDue(session)) {
            request.setAttribute(WebSessions.REMEMBER_ME_ATTRIBUTE, Boolean.TRUE);
            cookies.writeCookieValue(new CookieValue(request, response, session.getId()));
            webSessions.cookieWritten(session);
        }
        chain.doFilter(request, response);
    }

    private boolean cookieIsDue(HttpSession session) {
        return WebSessions.cookieWrittenAt(session)
                .map(writtenAt -> writtenAt.plus(RENEWAL_INTERVAL).isBefore(clock.instant())).orElse(true);
    }
}
