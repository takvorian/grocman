package de.tiktak.grocman.security.api;

import de.tiktak.grocman.security.domain.AuthenticatedUser;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Locale;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.AuthenticationTrustResolverImpl;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.authorization.AuthorizationManager;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.annotation.web.configurers.AuthorizeHttpRequestsConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;
import org.springframework.security.web.context.RequestAttributeSecurityContextRepository;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfFilter;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.stereotype.Component;

/**
 * The two security filter chains (Q-SEC-1, Q-SEC-2, API-C-2), built by {@code SecurityConfig}.
 *
 * <ul>
 *   <li>{@link #bearerTokenChain}: requests with {@code Authorization: Bearer …} (app, scripts). Stateless: never
 *       reads or creates a session, no CSRF. The token package adds its authentication filter here; until then such
 *       requests are anonymous (401 except public endpoints).</li>
 *   <li>{@link #sessionChain}: everything else. Session cookie {@code GROCMAN_SESSION}, CSRF protection with cookie
 *       {@code XSRF-TOKEN} and header {@code X-XSRF-TOKEN} for every state-changing request, the sign-in included.</li>
 * </ul>
 * Both authorise alike: public endpoints ({@code @PublicEndpoint}) and the health check are open, the API
 * documentation needs a user without pending password change, every other {@code /api} route a signed-in user (the
 * permission is checked by method security), everything else is denied.
 */
@Component
public class ApiSecurity {

    /** Header value prefix of token requests (RFC 6750). */
    static final String BEARER_PREFIX = "bearer ";
    static final String CSRF_COOKIE_SAME_SITE = "Strict";
    static final String COOKIE_PATH = "/";
    private static final String API = "/api/**";
    private static final String ERROR_PAGE = "/error";
    private static final String[] HEALTH = {"/actuator/health/**"};
    private static final String[] API_DOCUMENTATION = {"/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html"};

    private final PublicEndpointRequestMatcher publicEndpoints;
    private final SecurityProblems problems;
    private final SessionUserContextRepository sessionUsers;
    private final CookieCsrfTokenRepository csrfTokens;

    public ApiSecurity(PublicEndpointRequestMatcher publicEndpoints, SecurityProblems problems,
            SessionUserContextRepository sessionUsers) {
        this.publicEndpoints = publicEndpoints;
        this.problems = problems;
        this.sessionUsers = sessionUsers;
        this.csrfTokens = CookieCsrfTokenRepository.withHttpOnlyFalse();
        this.csrfTokens.setCookiePath(COOKIE_PATH);
        this.csrfTokens.setCookieCustomizer(cookie -> cookie.sameSite(CSRF_COOKIE_SAME_SITE));
    }

    /** Requests that carry a bearer token. */
    static boolean isBearerTokenRequest(HttpServletRequest request) {
        String authorization = request.getHeader(HttpHeaders.AUTHORIZATION);
        return authorization != null && authorization.toLowerCase(Locale.ROOT).startsWith(BEARER_PREFIX);
    }

    public SecurityFilterChain bearerTokenChain(HttpSecurity http) throws Exception {
        RequestMatcher bearerTokenRequests = ApiSecurity::isBearerTokenRequest;
        common(http.securityMatcher(bearerTokenRequests))
                .securityContext(context -> context.securityContextRepository(
                        new RequestAttributeSecurityContextRepository()))
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .csrf(AbstractHttpConfigurer::disable);
        return http.build();
    }

    public SecurityFilterChain sessionChain(HttpSecurity http) throws Exception {
        common(http)
                .securityContext(context -> context.securityContextRepository(sessionUsers))
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.NEVER))
                .csrf(csrf -> csrf.spa().csrfTokenRepository(csrfTokens))
                .addFilterAfter(new CsrfCookieFilter(), CsrfFilter.class);
        return http.build();
    }

    private HttpSecurity common(HttpSecurity http) throws Exception {
        return http
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .requestCache(AbstractHttpConfigurer::disable)
                .anonymous(Customizer.withDefaults())
                .exceptionHandling(exceptions -> exceptions.authenticationEntryPoint(problems)
                        .accessDeniedHandler(problems))
                .authorizeHttpRequests(this::authorize);
    }

    private void authorize(
            AuthorizeHttpRequestsConfigurer<HttpSecurity>.AuthorizationManagerRequestMatcherRegistry requests) {
        requests
                // Error page: keeps the status of the failed request; a direct call is 404.
                .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                .requestMatchers(ERROR_PAGE).permitAll()
                .requestMatchers(HEALTH).permitAll()
                .requestMatchers(publicEndpoints).permitAll()
                .requestMatchers(API_DOCUMENTATION).access(userWithoutPendingPasswordChange())
                .requestMatchers(API).authenticated()
                // The web package opens the static single-page application here (e.g. "/", "/assets/**").
                .anyRequest().denyAll();
    }

    /** Signed in and not obliged to change the password first (W01.3). */
    static AuthorizationManager<RequestAuthorizationContext> userWithoutPendingPasswordChange() {
        return (authentication, context) -> new AuthorizationDecision(isReady(authentication.get()));
    }

    static boolean isReady(Authentication authentication) {
        return new AuthenticationTrustResolverImpl().isAuthenticated(authentication)
                && authentication.getAuthorities().stream().noneMatch(
                        authority -> AuthenticatedUser.PASSWORD_CHANGE_PENDING.equals(authority.getAuthority()));
    }
}
