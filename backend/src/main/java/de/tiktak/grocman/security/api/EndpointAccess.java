package de.tiktak.grocman.security.api;

import de.tiktak.grocman.security.domain.AccessTokenAuthentication;
import de.tiktak.grocman.security.domain.AuthenticatedEndpoint;
import de.tiktak.grocman.security.domain.AuthenticatedUser;
import de.tiktak.grocman.security.domain.PublicEndpoint;
import de.tiktak.grocman.security.domain.RequiresPermission;
import java.io.Serial;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.authentication.AuthenticationTrustResolver;
import org.springframework.security.authentication.AuthenticationTrustResolverImpl;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.authorization.AuthorizationManager;
import org.springframework.security.authorization.AuthorizationResult;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;

/**
 * Access to {@code /api} in the filter chain (Q-SEC-1, W01.3), in addition to method security:
 * <ul>
 *   <li>a method of the application's own controllers without exactly one access annotation is denied (programming
 *       error that ArchitectureTest catches at build time; logged at ERROR once per method, and only for signed-in
 *       users, so that anonymous clients cannot fill the log);</li>
 *   <li>handlers of the framework or of libraries (for example the one answering {@code OPTIONS}) carry no access
 *       annotation: they follow the rule for requests without handler;</li>
 *   <li>{@link PublicEndpoint} is open;</li>
 *   <li>everything else needs a signed-in user, and while the password change is pending only the methods marked
 *       {@code @AuthenticatedEndpoint(allowPendingPasswordChange = true)} are allowed;</li>
 *   <li>{@code sessionOnly = true} (of {@code @AuthenticatedEndpoint} or {@code @RequiresPermission}) denies
 *       requests authenticated with an access token with
 *       {@link SessionRequired}, answered as 403 {@code SESSION_REQUIRED} (Q-SEC-3); the stateless chain does the same
 *       for the session endpoints ({@link #sessionRequired()}). Method security does not repeat this check.</li>
 * </ul>
 * A request that no controller method matches needs a signed-in user without pending password change; Spring MVC then
 * answers 404 or 405.
 */
@Component
public class EndpointAccess implements AuthorizationManager<RequestAuthorizationContext> {

    private static final Logger LOG = LoggerFactory.getLogger(EndpointAccess.class);
    private static final AuthenticationTrustResolver TRUST_RESOLVER = new AuthenticationTrustResolverImpl();
    private static final List<Class<? extends java.lang.annotation.Annotation>> ACCESS_ANNOTATIONS = List.of(
            RequiresPermission.class, AuthenticatedEndpoint.class, PublicEndpoint.class);

    /** Controllers of the application; the rule of exactly one access annotation applies to them. */
    private static final String APPLICATION_PACKAGE = "de.tiktak.grocman.";

    private final HandlerMethods handlerMethods;
    /** Methods already reported as missing an access annotation: one ERROR line each, not one per request. */
    private final Set<Method> reportedMethods = ConcurrentHashMap.newKeySet();

    public EndpointAccess(HandlerMethods handlerMethods) {
        this.handlerMethods = handlerMethods;
    }

    @Override
    public AuthorizationResult authorize(Supplier<? extends Authentication> authentication,
            RequestAuthorizationContext context) {
        Optional<HandlerMethod> handler = handlerMethods.find(context.getRequest());
        return handler.map(method -> decide(method, authentication.get()))
                .orElseGet(() -> new AuthorizationDecision(isReady(authentication.get())));
    }

    private AuthorizationResult decide(HandlerMethod method, Authentication authentication) {
        boolean allowed = allows(method, authentication);
        if (allowed && isSessionOnly(method) && authentication instanceof AccessTokenAuthentication) {
            return new SessionRequired();
        }
        return new AuthorizationDecision(allowed);
    }

    /** {@code sessionOnly} of {@link AuthenticatedEndpoint} or {@link RequiresPermission}. */
    static boolean isSessionOnly(HandlerMethod method) {
        AuthenticatedEndpoint authenticated = method.getMethodAnnotation(AuthenticatedEndpoint.class);
        RequiresPermission permission = method.getMethodAnnotation(RequiresPermission.class);
        return authenticated != null && authenticated.sessionOnly() || permission != null && permission.sessionOnly();
    }

    private boolean allows(HandlerMethod method, Authentication authentication) {
        if (!method.getBeanType().getName().startsWith(APPLICATION_PACKAGE)) {
            return isReady(authentication);
        }
        long rules = ACCESS_ANNOTATIONS.stream().filter(method::hasMethodAnnotation).count();
        if (rules != 1) {
            if (isSignedIn(authentication) && reportedMethods.add(method.getMethod())) {
                LOG.error("Denied {}: an endpoint needs exactly one of @RequiresPermission, @AuthenticatedEndpoint, "
                        + "@PublicEndpoint, it has {}", method, rules);
            }
            return false;
        }
        if (method.hasMethodAnnotation(PublicEndpoint.class)) {
            return true;
        }
        AuthenticatedEndpoint authenticated = method.getMethodAnnotation(AuthenticatedEndpoint.class);
        boolean allowsPendingChange = authenticated != null && authenticated.allowPendingPasswordChange();
        return allowsPendingChange ? isSignedIn(authentication) : isReady(authentication);
    }

    /**
     * For endpoints that only a web session may call, in the stateless chain (sign-in, sign-out): 403
     * {@code SESSION_REQUIRED} with a valid access token, 401 without one.
     */
    static AuthorizationManager<RequestAuthorizationContext> sessionRequired() {
        return (authentication, context) -> authentication.get() instanceof AccessTokenAuthentication
                ? new SessionRequired()
                : new AuthorizationDecision(false);
    }

    /**
     * E3: for the rule of the web UI, which opens static files only. A request that a controller method handles is
     * denied, so that a controller ever mapped outside {@code /api} stays closed instead of becoming public.
     */
    AuthorizationManager<RequestAuthorizationContext> staticContentOnly() {
        return (authentication, context) -> new AuthorizationDecision(
                handlerMethods.find(context.getRequest()).isEmpty());
    }

    /** Signed in and not obliged to change the password first (W01.3). */
    static boolean isReady(Authentication authentication) {
        return isSignedIn(authentication) && authentication.getAuthorities().stream()
                .noneMatch(authority -> AuthenticatedUser.PASSWORD_CHANGE_PENDING.equals(authority.getAuthority()));
    }

    private static boolean isSignedIn(Authentication authentication) {
        return TRUST_RESOLVER.isAuthenticated(authentication);
    }

    /** Denied because the endpoint needs a web session and the request came with an access token. */
    static final class SessionRequired extends AuthorizationDecision {

        @Serial
        private static final long serialVersionUID = 1L;

        SessionRequired() {
            super(false);
        }
    }
}
