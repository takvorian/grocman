package de.tiktak.grocman.security.api;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.ProblemResponse;
import de.tiktak.grocman.common.error.ProblemResponseFactory;
import de.tiktak.grocman.security.domain.AuthenticatedUser;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springframework.context.i18n.LocaleContext;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationTrustResolver;
import org.springframework.security.authentication.AuthenticationTrustResolverImpl;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.csrf.CsrfException;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.LocaleResolver;
import tools.jackson.databind.json.JsonMapper;

/**
 * 401 and 403 of the filter chain as problem details (API-C-5) in the language of {@code Accept-Language}, built by
 * the shared {@link ProblemResponseFactory}: never a {@code WWW-Authenticate} challenge, a redirect or a login page.
 * <ul>
 *   <li>no or no longer valid session: 401 {@code UNAUTHENTICATED}</li>
 *   <li>missing or wrong CSRF token: 403 {@code CSRF_TOKEN_INVALID}</li>
 *   <li>the user must change the password first: 403 {@code PASSWORD_CHANGE_REQUIRED} (W01.3)</li>
 *   <li>otherwise: 403 {@code FORBIDDEN}</li>
 * </ul>
 */
@Component
public class SecurityProblems implements AuthenticationEntryPoint, AccessDeniedHandler {

    private static final AuthenticationTrustResolver TRUST_RESOLVER = new AuthenticationTrustResolverImpl();

    private final ProblemResponseFactory problems;
    private final LocaleResolver localeResolver;
    private final JsonMapper json;

    public SecurityProblems(ProblemResponseFactory problems, LocaleResolver localeResolver, JsonMapper json) {
        this.problems = problems;
        this.localeResolver = localeResolver;
        this.json = json;
    }

    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response,
            AuthenticationException authException) throws IOException {
        write(request, response, HttpStatus.UNAUTHORIZED, ErrorCodes.UNAUTHENTICATED);
    }

    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response,
            AccessDeniedException accessDeniedException) throws IOException {
        HttpStatus status = statusFor(accessDeniedException, currentAuthentication());
        write(request, response, status, codeFor(accessDeniedException, currentAuthentication()));
    }

    /** The problem of a denied access inside Spring MVC (method security), see {@link SecurityExceptionHandler}. */
    ResponseEntity<ProblemResponse> problemFor(AccessDeniedException denied, String instance) {
        Authentication authentication = currentAuthentication();
        return problems.problem(statusFor(denied, authentication), codeFor(denied, authentication), List.of(),
                instance);
    }

    /** 401 for an anonymous request, 403 otherwise. */
    static HttpStatus statusFor(AccessDeniedException denied, @Nullable Authentication authentication) {
        boolean anonymous = !(denied instanceof CsrfException) && !isSignedIn(authentication);
        return anonymous ? HttpStatus.UNAUTHORIZED : HttpStatus.FORBIDDEN;
    }

    static String codeFor(AccessDeniedException denied, @Nullable Authentication authentication) {
        if (denied instanceof CsrfException) {
            return ErrorCodes.CSRF_TOKEN_INVALID;
        }
        if (!isSignedIn(authentication)) {
            return ErrorCodes.UNAUTHENTICATED;
        }
        boolean passwordChangePending = authentication.getAuthorities().stream()
                .anyMatch(authority -> AuthenticatedUser.PASSWORD_CHANGE_PENDING.equals(authority.getAuthority()));
        return passwordChangePending ? ErrorCodes.PASSWORD_CHANGE_REQUIRED : ErrorCodes.FORBIDDEN;
    }

    private static boolean isSignedIn(@Nullable Authentication authentication) {
        return TRUST_RESOLVER.isAuthenticated(authentication);
    }

    private static @Nullable Authentication currentAuthentication() {
        return SecurityContextHolder.getContext().getAuthentication();
    }

    /** Filters run before the DispatcherServlet sets the request language: set it for the texts, then restore it. */
    private void write(HttpServletRequest request, HttpServletResponse response, HttpStatus status, String code)
            throws IOException {
        LocaleContext previous = LocaleContextHolder.getLocaleContext();
        LocaleContextHolder.setLocale(localeResolver.resolveLocale(request));
        try {
            ResponseEntity<ProblemResponse> problem = problems.problem(status, code, List.of(),
                    request.getRequestURI());
            response.setStatus(problem.getStatusCode().value());
            problem.getHeaders().forEach((name, values) -> values.forEach(value -> response.addHeader(name, value)));
            json.writeValue(response.getOutputStream(), problem.getBody());
        } finally {
            LocaleContextHolder.setLocaleContext(previous);
        }
    }
}
