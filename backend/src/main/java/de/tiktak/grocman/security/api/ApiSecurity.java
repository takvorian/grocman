package de.tiktak.grocman.security.api;

import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Locale;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.authorization.AuthorizationManager;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.annotation.web.configurers.AuthorizeHttpRequestsConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;
import org.springframework.security.web.context.RequestAttributeSecurityContextRepository;
import org.springframework.security.web.csrf.CsrfFilter;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.stereotype.Component;

/**
 * The two security filter chains (Q-SEC-1, Q-SEC-2, API-C-2), built by {@code SecurityConfig}.
 *
 * <ul>
 *   <li>{@link #bearerTokenChain}: requests with {@code Authorization: Bearer …} (app, scripts). Stateless: never
 *       reads or creates a session, no CSRF; the session endpoints (sign-in, sign-out) are closed to it. The token
 *       package adds its authentication filter here; until then such requests are anonymous.</li>
 *   <li>{@link #sessionChain}: everything else. Session cookie {@value SessionCookies#SESSION_COOKIE}, CSRF protection
 *       with cookie {@value SessionCookies#CSRF_COOKIE} and header {@value SessionCookies#CSRF_HEADER} for every
 *       state-changing request, the sign-in included.</li>
 * </ul>
 * Both authorise alike: the health check is open, {@code /api} is decided by {@link EndpointAccess} (access
 * annotation of the controller method, pending password change), the API documentation needs a user without pending
 * password change, everything else is denied.
 */
@Component
public class ApiSecurity {

    /** Header value prefix of token requests (RFC 6750). */
    static final String BEARER_PREFIX = "bearer ";
    private static final String API = "/api/**";
    private static final String ERROR_PAGE = "/error";
    private static final String[] HEALTH = {"/actuator/health/**"};
    private static final String[] API_DOCUMENTATION = {"/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html"};
    /** Endpoints that start or end a web session: never served to token requests. */
    private static final String[] SESSION_ENDPOINTS = {AuthController.LOGIN_PATH, AuthController.LOGOUT_PATH};

    private final EndpointAccess endpointAccess;
    private final SecurityProblems problems;
    private final SessionUserContextRepository sessionUsers;
    private final CsrfTokens csrfTokens;

    public ApiSecurity(EndpointAccess endpointAccess, SecurityProblems problems,
            SessionUserContextRepository sessionUsers, CsrfTokens csrfTokens) {
        this.endpointAccess = endpointAccess;
        this.problems = problems;
        this.sessionUsers = sessionUsers;
        this.csrfTokens = csrfTokens;
    }

    /** Requests that carry a bearer token. */
    static boolean isBearerTokenRequest(HttpServletRequest request) {
        String authorization = request.getHeader(HttpHeaders.AUTHORIZATION);
        return authorization != null && authorization.toLowerCase(Locale.ROOT).startsWith(BEARER_PREFIX);
    }

    public SecurityFilterChain bearerTokenChain(HttpSecurity http) throws Exception {
        RequestMatcher bearerTokenRequests = ApiSecurity::isBearerTokenRequest;
        common(http.securityMatcher(bearerTokenRequests), true)
                .securityContext(context -> context.securityContextRepository(
                        new RequestAttributeSecurityContextRepository()))
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .csrf(AbstractHttpConfigurer::disable);
        return http.build();
    }

    public SecurityFilterChain sessionChain(HttpSecurity http) throws Exception {
        common(http, false)
                .securityContext(context -> context.securityContextRepository(sessionUsers))
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.NEVER))
                .csrf(csrf -> csrf.spa().csrfTokenRepository(csrfTokens.repository()))
                .addFilterAfter(new CsrfCookieFilter(), CsrfFilter.class);
        return http.build();
    }

    private HttpSecurity common(HttpSecurity http, boolean stateless) throws Exception {
        return http
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .requestCache(AbstractHttpConfigurer::disable)
                .anonymous(Customizer.withDefaults())
                .exceptionHandling(exceptions -> exceptions.authenticationEntryPoint(problems)
                        .accessDeniedHandler(problems))
                .authorizeHttpRequests(requests -> authorize(requests, stateless));
    }

    private void authorize(
            AuthorizeHttpRequestsConfigurer<HttpSecurity>.AuthorizationManagerRequestMatcherRegistry requests,
            boolean stateless) {
        // Error page: keeps the status of the failed request; a direct call is 404.
        requests.dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                .requestMatchers(ERROR_PAGE).permitAll()
                .requestMatchers(HEALTH).permitAll();
        if (stateless) {
            requests.requestMatchers(SESSION_ENDPOINTS).denyAll();
        }
        requests.requestMatchers(API).access(endpointAccess)
                .requestMatchers(API_DOCUMENTATION).access(userWithoutPendingPasswordChange())
                // The web package opens the static single-page application here (e.g. "/", "/assets/**"), with
                // userWithoutPendingPasswordChange() for everything but the sign-in and password change pages.
                .anyRequest().denyAll();
    }

    /** Signed in and not obliged to change the password first (W01.3). */
    static AuthorizationManager<RequestAuthorizationContext> userWithoutPendingPasswordChange() {
        return (authentication, context) -> new AuthorizationDecision(EndpointAccess.isReady(authentication.get()));
    }
}
