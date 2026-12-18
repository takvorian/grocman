package de.tiktak.grocman.security.api;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Q-SEC-2: issues the {@code XSRF-TOKEN} cookie with every response that does not have one yet, so that a single-page
 * client receives it with its first {@code GET} (Spring Security creates the token only on demand). Placed right
 * after the {@code CsrfFilter}; not a bean, so that it runs only inside the security filter chain.
 */
class CsrfCookieFilter extends OncePerRequestFilter {

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (request.getAttribute(CsrfToken.class.getName()) instanceof CsrfToken token) {
            token.getToken(); // loads the token from the cookie, or creates it and writes the cookie
        }
        chain.doFilter(request, response);
    }
}
