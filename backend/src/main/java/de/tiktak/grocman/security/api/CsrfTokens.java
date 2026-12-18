package de.tiktak.grocman.security.api;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.stereotype.Component;

/**
 * CSRF tokens of web sessions (Q-SEC-2): double-submit cookie {@value SessionCookies#CSRF_COOKIE}, readable by the
 * web client, and header {@value SessionCookies#CSRF_HEADER}.
 */
@Component
public class CsrfTokens {

    private final CookieCsrfTokenRepository repository;

    public CsrfTokens() {
        repository = CookieCsrfTokenRepository.withHttpOnlyFalse();
        repository.setCookieName(SessionCookies.CSRF_COOKIE);
        repository.setHeaderName(SessionCookies.CSRF_HEADER);
        repository.setCookiePath(SessionCookies.PATH);
        repository.setCookieCustomizer(cookie -> cookie.sameSite(SessionCookies.SAME_SITE));
    }

    public CsrfTokenRepository repository() {
        return repository;
    }

    /**
     * A new token at sign-in and sign-out: written as cookie into this response, so the client reads it before its
     * next request. The previous token no longer matches the cookie the browser holds.
     */
    public void renew(HttpServletRequest request, HttpServletResponse response) {
        CsrfToken token = repository.generateToken(request);
        repository.saveToken(token, request, response);
    }
}
