package de.tiktak.grocman.security.api;

import de.tiktak.grocman.security.domain.AccessTokenAuthentication;
import de.tiktak.grocman.security.domain.AccessTokenService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Bearer authentication (API-C-2, Q-SEC-3) in the stateless filter chain: a valid token of an active user authenticates
 * the request as that user ({@link AccessTokenAuthentication}, the same principal and authorities as a web session).
 * Any other token leaves the request anonymous: public endpoints stay public, every other endpoint answers 401
 * {@code UNAUTHENTICATED} with {@code WWW-Authenticate: Bearer error="invalid_token"} ({@link SecurityProblems}).
 * Never logs the token. Not a bean, so that it runs only inside the security filter chain.
 */
class AccessTokenFilter extends OncePerRequestFilter {

    private final AccessTokenService tokens;
    private final SecurityContextRepository contexts;

    /** {@code contexts} keeps the authentication for later dispatches of the same request (error page, async). */
    AccessTokenFilter(AccessTokenService tokens, SecurityContextRepository contexts) {
        this.tokens = tokens;
        this.contexts = contexts;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        ApiSecurity.bearerToken(request).flatMap(tokens::authenticate).ifPresent(authentication -> {
            SecurityContext context = SecurityContextHolder.getContextHolderStrategy().createEmptyContext();
            context.setAuthentication(authentication);
            SecurityContextHolder.getContextHolderStrategy().setContext(context);
            contexts.saveContext(context, request, response);
        });
        chain.doFilter(request, response);
    }
}
