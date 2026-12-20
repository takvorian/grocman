package de.tiktak.grocman.security.api;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import de.tiktak.grocman.security.domain.UserAccountService;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.session.FindByIndexNameSessionRepository;
import org.springframework.session.security.web.authentication.SpringSessionRememberMeServices;
import org.springframework.stereotype.Component;

/**
 * Web sessions in the database (Q-SEC-2, Spring Session JDBC). A session holds nothing but the id of its user, stored
 * as Spring Session's principal name so that all sessions of a user can be found; permissions are loaded on every
 * request ({@link SessionUserContextRepository}).
 */
@Component
public class WebSessions {

    /**
     * Request attribute that makes the session cookie persistent. Spring Boot configures Spring Session's cookie
     * serializer with this attribute name when Spring Security is present.
     */
    public static final String REMEMBER_ME_ATTRIBUTE = SpringSessionRememberMeServices.REMEMBER_ME_LOGIN_ATTR;
    private static final String USER_ATTRIBUTE = FindByIndexNameSessionRepository.PRINCIPAL_NAME_INDEX_NAME;
    /** The user's session generation at sign-in ({@code UserAccount#endSessions}); absent counts as 0. */
    private static final String GENERATION_ATTRIBUTE = "grocman.sessionGeneration";
    /** When the session cookie was last written ({@link RememberedCookieRenewal}). */
    private static final String COOKIE_WRITTEN_ATTRIBUTE = "grocman.cookieWrittenAt";

    private final FindByIndexNameSessionRepository<?> sessions;
    private final SessionSettings settings;
    private final CsrfTokens csrfTokens;
    private final UserAccountService accounts;
    private final Clock clock;

    public WebSessions(FindByIndexNameSessionRepository<?> sessions, SessionSettings settings, CsrfTokens csrfTokens,
            UserAccountService accounts, Clock clock) {
        this.sessions = sessions;
        this.settings = settings;
        this.csrfTokens = csrfTokens;
        this.accounts = accounts;
        this.clock = clock;
    }

    /**
     * Starts a session for the user after a successful sign-in. A previous session is ended, so the session id is
     * always new (session fixation), and so is the CSRF token.
     *
     * @throws IllegalStateException for a token request, which must never create a session (Q-SEC-2)
     */
    public void start(HttpServletRequest request, HttpServletResponse response, long userId, boolean rememberMe) {
        if (ApiSecurity.isBearerTokenRequest(request)) {
            throw new IllegalStateException("A request with a bearer token must not start a web session");
        }
        HttpSession previous = request.getSession(false);
        if (previous != null) {
            previous.invalidate();
        }
        HttpSession session = request.getSession(true);
        session.setAttribute(USER_ATTRIBUTE, principalName(userId));
        session.setAttribute(GENERATION_ATTRIBUTE, accounts.sessionGeneration(userId));
        Duration timeout = rememberMe ? settings.rememberMeIdleTimeout() : settings.idleTimeout();
        session.setMaxInactiveInterval(Math.toIntExact(timeout.toSeconds()));
        keepCookiePersistence(request, session);
        csrfTokens.renew(request, response);
    }

    /** Ends the current session, if any; its cookie is cleared and the CSRF token renewed. */
    public void end(HttpServletRequest request, HttpServletResponse response) {
        HttpSession session = request.getSession(false);
        if (session != null) {
            session.invalidate();
        }
        SecurityContextHolder.clearContext();
        csrfTokens.renew(request, response);
    }

    /**
     * After a password change: ends all other sessions of the user (clean-up; they are already rejected through their
     * generation) and gives the current one a new id and the new generation, so that it stays signed in.
     *
     * @param generation the user's session generation after the change
     */
    public void renewAfterPasswordChange(HttpServletRequest request, long userId, int generation) {
        HttpSession current = request.getSession(false);
        String currentId = current == null ? null : current.getId();
        sessions.findByPrincipalName(principalName(userId)).keySet().stream()
                .filter(id -> !id.equals(currentId))
                .forEach(sessions::deleteById);
        if (current != null) {
            current.setAttribute(GENERATION_ATTRIBUTE, generation);
            request.changeSessionId();
            keepCookiePersistence(request, current);
        }
    }

    /**
     * Ends every session of the user (user administration: password set or removed, user deactivated or deleted). The
     * current session is ended too when it belongs to that user. Clean-up only: such sessions are already rejected
     * through their generation or the user's state ({@code UserAccountService#findSessionUser}). Call it outside any transaction: Spring Session
     * writes in transactions of its own.
     */
    public void endAllOf(HttpServletRequest request, long userId) {
        HttpSession current = request.getSession(false);
        if (current != null && WebSessions.userId(current).filter(id -> id == userId).isPresent()) {
            current.invalidate();
        }
        sessions.findByPrincipalName(principalName(userId)).keySet().forEach(sessions::deleteById);
    }

    /** The user a session belongs to; empty for a session without sign-in. */
    static Optional<Long> userId(HttpSession session) {
        return session.getAttribute(USER_ATTRIBUTE) instanceof String name ? Optional.of(Long.valueOf(name))
                : Optional.empty();
    }

    /** The generation the session was started with ({@link #start}). */
    static int generation(HttpSession session) {
        return session.getAttribute(GENERATION_ATTRIBUTE) instanceof Integer generation ? generation : 0;
    }

    /** A "stay signed in" session keeps its persistent cookie when the cookie is rewritten for a new session id. */
    private void keepCookiePersistence(HttpServletRequest request, HttpSession session) {
        if (isRemembered(session)) {
            request.setAttribute(REMEMBER_ME_ATTRIBUTE, Boolean.TRUE);
        }
        cookieWritten(session);
    }

    /** A session started with "stay signed in": its idle timeout is the remember-me one. */
    boolean isRemembered(HttpSession session) {
        return session.getMaxInactiveInterval() >= settings.rememberMeIdleTimeout().toSeconds();
    }

    /** When the session's cookie was last written; empty when not known (a session from before this attribute). */
    static Optional<Instant> cookieWrittenAt(HttpSession session) {
        return session.getAttribute(COOKIE_WRITTEN_ATTRIBUTE) instanceof Instant writtenAt ? Optional.of(writtenAt)
                : Optional.empty();
    }

    /** Records that the session's cookie is written in this response. */
    void cookieWritten(HttpSession session) {
        session.setAttribute(COOKIE_WRITTEN_ATTRIBUTE, clock.instant());
    }

    private static String principalName(long userId) {
        return Long.toString(userId);
    }
}
