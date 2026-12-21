package de.tiktak.grocman.security.api;

import jakarta.servlet.DispatcherType;
import de.tiktak.grocman.delivery.domain.WebDelivery;
import de.tiktak.grocman.security.domain.AccessTokenService;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.authorization.AuthorizationManager;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.annotation.web.configurers.AuthorizeHttpRequestsConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.www.BasicAuthenticationFilter;
import org.springframework.security.web.context.SecurityContextHolderFilter;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;
import org.springframework.security.web.context.RequestAttributeSecurityContextRepository;
import org.springframework.security.web.csrf.CsrfFilter;
import org.springframework.security.web.header.Header;
import org.springframework.security.web.header.writers.DelegatingRequestMatcherHeaderWriter;
import org.springframework.security.web.header.writers.StaticHeadersWriter;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.AndRequestMatcher;
import org.springframework.security.web.util.matcher.NegatedRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.stereotype.Component;

/**
 * The two security filter chains (Q-SEC-1, Q-SEC-2, API-C-2), built by {@code SecurityConfig}.
 *
 * <ul>
 *   <li>{@link #statelessChain}: requests with {@code Authorization: Bearer …} (app, scripts, Q-SEC-3) and the app's
 *       token sign-in {@code /api/v1/auth/tokens} and pairing {@code /api/v1/auth/pairing/redeem}. Stateless: never
 *       reads, creates or changes a session, even when a session cookie comes along
 *       ({@link SessionlessRequestFilter}), sets no cookie and needs no CSRF token (there is no ambient credential to
 *       abuse); the session endpoints (sign-in, sign-out) are closed to it
 *       ({@link #SESSION_ENDPOINTS}).
 *       {@link AccessTokenFilter} authenticates valid tokens; a request with any other token stays anonymous, so
 *       public endpoints stay public and every other endpoint answers 401 with
 *       {@code WWW-Authenticate: Bearer error="invalid_token"}.</li>
 *   <li>{@link #sessionChain}: everything else. Session cookie {@value SessionCookies#SESSION_COOKIE}, CSRF protection
 *       with cookie {@value SessionCookies#CSRF_COOKIE} and header {@value SessionCookies#CSRF_HEADER} for every
 *       state-changing request, the sign-in included.</li>
 * </ul>
 * Both authorise alike: the health check is open, {@code /api} and the APK download are decided by
 * {@link EndpointAccess} (access annotation of the controller method, pending password change), the API documentation
 * needs a user without pending password change, the files of the web UI are open ({@link #webUiRequests()}),
 * everything else is denied.
 */
@Component
public class ApiSecurity {

    /** Authentication scheme of token requests (RFC 6750), compared ignoring case. */
    private static final String BEARER_SCHEME = "bearer";
    private static final String API = "/api/**";
    private static final String CONTENT_SECURITY_POLICY = "Content-Security-Policy";
    private static final String REFERRER_POLICY = "Referrer-Policy";
    private static final String CROSS_ORIGIN_OPENER_POLICY = "Cross-Origin-Opener-Policy";
    private static final String ERROR_PAGE = "/error";
    private static final String[] HEALTH = {"/actuator/health/**"};
    private static final String[] API_DOCUMENTATION = {"/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html"};
    /**
     * Endpoints that start or end a web session: never served to token requests (403 {@code SESSION_REQUIRED} with a
     * valid token, 401 without), the one place of this rule.
     */
    static final List<String> SESSION_ENDPOINTS = List.of(AuthController.LOGIN_PATH, AuthController.LOGOUT_PATH);
    /**
     * Public endpoints of the app that the stateless chain serves without bearer token: the token sign-in and the
     * redeeming of a pairing code. No session, no cookie, no CSRF token.
     */
    static final List<String> STATELESS_PUBLIC_ENDPOINTS = List.of(AuthController.TOKENS_PATH,
            PairingController.REDEEM_PATH);
    /** W01.1, Q-SEC-1: the APK download; its controller method is public ({@code @PublicEndpoint}). */
    private static final RequestMatcher APP_DOWNLOAD = readRequests(WebDelivery.APP_DOWNLOAD_PATH);
    /** E3, Q-SEC-1: requests for the web UI (see {@link #webUiRequests()}). */
    private static final RequestMatcher WEB_UI = webUiRequests();

    private final EndpointAccess endpointAccess;
    private final SecurityProblems problems;
    private final SessionUserContextRepository sessionUsers;
    private final CsrfTokens csrfTokens;
    private final AccessTokenService accessTokens;

    public ApiSecurity(EndpointAccess endpointAccess, SecurityProblems problems,
            SessionUserContextRepository sessionUsers, CsrfTokens csrfTokens, AccessTokenService accessTokens) {
        this.endpointAccess = endpointAccess;
        this.problems = problems;
        this.sessionUsers = sessionUsers;
        this.csrfTokens = csrfTokens;
        this.accessTokens = accessTokens;
    }

    /** Requests that carry a bearer token: scheme {@code Bearer} (any case), with or without token. */
    static boolean isBearerTokenRequest(HttpServletRequest request) {
        return bearerToken(request).isPresent();
    }

    /**
     * The token of {@code Authorization: Bearer <token>} without surrounding white space (empty text when the scheme
     * comes without token); empty when the request has no bearer credentials.
     */
    static Optional<String> bearerToken(HttpServletRequest request) {
        String authorization = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (authorization == null) {
            return Optional.empty();
        }
        String[] schemeAndToken = authorization.strip().split("\\s+", 2);
        if (!schemeAndToken[0].toLowerCase(Locale.ROOT).equals(BEARER_SCHEME)) {
            return Optional.empty();
        }
        return Optional.of(schemeAndToken.length > 1 ? schemeAndToken[1] : "");
    }

    public SecurityFilterChain statelessChain(HttpSecurity http) throws Exception {
        List<RequestMatcher> publicStateless = STATELESS_PUBLIC_ENDPOINTS.stream()
                .<RequestMatcher>map(PathPatternRequestMatcher.withDefaults()::matcher).toList();
        RequestMatcher statelessRequests = request -> isBearerTokenRequest(request)
                || publicStateless.stream().anyMatch(matcher -> matcher.matches(request));
        RequestAttributeSecurityContextRepository contexts = new RequestAttributeSecurityContextRepository();
        common(http.securityMatcher(statelessRequests), true)
                .securityContext(context -> context.securityContextRepository(contexts))
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .csrf(AbstractHttpConfigurer::disable)
                .addFilterBefore(new SessionlessRequestFilter(), SecurityContextHolderFilter.class)
                .addFilterAt(new AccessTokenFilter(accessTokens, contexts), BasicAuthenticationFilter.class);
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
                .headers(headers -> headers.addHeaderWriter(webUiHeaders()))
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
            requests.requestMatchers(SESSION_ENDPOINTS.toArray(String[]::new)).access(EndpointAccess.sessionRequired());
        }
        requests.requestMatchers(API).access(endpointAccess)
                .requestMatchers(API_DOCUMENTATION).access(userWithoutPendingPasswordChange())
                .requestMatchers(APP_DOWNLOAD).access(endpointAccess)
                .requestMatchers(WEB_UI).access(endpointAccess.staticContentOnly())
                .anyRequest().denyAll();
    }

    /**
     * E3, Q-SEC-1: the web UI is public, the sign-in page must load without a session; it holds no data, every datum
     * comes from {@code /api}. {@code GET} and {@code HEAD} of every path outside {@link WebDelivery#EXCLUDED_PATTERNS}
     * (the routes of the single-page application are not known here). Matched like Spring MVC matches, so that no
     * spelling of an excluded path slips through.
     */
    static RequestMatcher webUiRequests() {
        RequestMatcher excluded = new OrRequestMatcher(WebDelivery.EXCLUDED_PATTERNS.stream()
                .<RequestMatcher>map(PathPatternRequestMatcher.withDefaults()::matcher).toList());
        return new AndRequestMatcher(readMethods(), new NegatedRequestMatcher(excluded));
    }

    private static RequestMatcher readRequests(String path) {
        return new AndRequestMatcher(readMethods(), PathPatternRequestMatcher.withDefaults().matcher(path));
    }

    private static RequestMatcher readMethods() {
        return request -> HttpMethod.GET.matches(request.getMethod()) || HttpMethod.HEAD.matches(request.getMethod());
    }

    /** Content security, referrer and cross-origin opener policy of the web UI's pages and files (E3). */
    private static DelegatingRequestMatcherHeaderWriter webUiHeaders() {
        return new DelegatingRequestMatcherHeaderWriter(WEB_UI, new StaticHeadersWriter(List.of(
                new Header(CONTENT_SECURITY_POLICY, WebDelivery.CONTENT_SECURITY_POLICY),
                new Header(REFERRER_POLICY, WebDelivery.REFERRER_POLICY),
                new Header(CROSS_ORIGIN_OPENER_POLICY, WebDelivery.CROSS_ORIGIN_OPENER_POLICY))));
    }

    /** Signed in and not obliged to change the password first (W01.3). */
    static AuthorizationManager<RequestAuthorizationContext> userWithoutPendingPasswordChange() {
        return (authentication, context) -> new AuthorizationDecision(EndpointAccess.isReady(authentication.get()));
    }
}
