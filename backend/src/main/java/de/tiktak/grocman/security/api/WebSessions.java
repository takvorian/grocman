package de.tiktak.grocman.security.api;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.time.Duration;
import java.util.Optional;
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

    /** Name of the session cookie (Q-SEC-2). */
    public static final String SESSION_COOKIE = "GROCMAN_SESSION";
    /** Same-site policy of the session and CSRF cookies (Q-SEC-2). */
    public static final String SAME_SITE = "Strict";
    /** Path of the session and CSRF cookies. */
    public static final String COOKIE_PATH = "/";
    /**
     * Request attribute that makes the session cookie persistent. Spring Boot configures Spring Session's cookie
     * serializer with this attribute name when Spring Security is present.
     */
    public static final String REMEMBER_ME_ATTRIBUTE = SpringSessionRememberMeServices.REMEMBER_ME_LOGIN_ATTR;
    private static final String USER_ATTRIBUTE = FindByIndexNameSessionRepository.PRINCIPAL_NAME_INDEX_NAME;

    private final FindByIndexNameSessionRepository<?> sessions;
    private final SessionSettings settings;

    public WebSessions(FindByIndexNameSessionRepository<?> sessions, SessionSettings settings) {
        this.sessions = sessions;
        this.settings = settings;
    }

    /**
     * Starts a session for the user after a successful sign-in. A previous session is ended, so the session id is
     * always new (session fixation).
     */
    public void start(HttpServletRequest request, long userId, boolean rememberMe) {
        HttpSession previous = request.getSession(false);
        if (previous != null) {
            previous.invalidate();
        }
        HttpSession session = request.getSession(true);
        session.setAttribute(USER_ATTRIBUTE, principalName(userId));
        Duration timeout = rememberMe ? settings.rememberMeIdleTimeout() : settings.idleTimeout();
        session.setMaxInactiveInterval(Math.toIntExact(timeout.toSeconds()));
        keepCookiePersistence(request, session);
    }

    /** Ends the current session, if any; its cookie is cleared. */
    public void end(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session != null) {
            session.invalidate();
        }
        SecurityContextHolder.clearContext();
    }

    /** After a password change: ends all other sessions of the user and gives the current one a new id. */
    public void renewAfterPasswordChange(HttpServletRequest request, long userId) {
        HttpSession current = request.getSession(false);
        String currentId = current == null ? null : current.getId();
        sessions.findByPrincipalName(principalName(userId)).keySet().stream()
                .filter(id -> !id.equals(currentId))
                .forEach(sessions::deleteById);
        if (current != null) {
            request.changeSessionId();
            keepCookiePersistence(request, current);
        }
    }

    /** The user a session belongs to; empty for a session without sign-in. */
    static Optional<Long> userId(HttpSession session) {
        return session.getAttribute(USER_ATTRIBUTE) instanceof String name ? Optional.of(Long.valueOf(name))
                : Optional.empty();
    }

    /** A "stay signed in" session keeps its persistent cookie when the cookie is rewritten for a new session id. */
    private void keepCookiePersistence(HttpServletRequest request, HttpSession session) {
        if (session.getMaxInactiveInterval() >= settings.rememberMeIdleTimeout().toSeconds()) {
            request.setAttribute(REMEMBER_ME_ATTRIBUTE, Boolean.TRUE);
        }
    }

    private static String principalName(long userId) {
        return Long.toString(userId);
    }
}
