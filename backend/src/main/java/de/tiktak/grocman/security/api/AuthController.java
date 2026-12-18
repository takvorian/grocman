package de.tiktak.grocman.security.api;

import de.tiktak.grocman.security.domain.AuthenticatedEndpoint;
import de.tiktak.grocman.security.domain.CredentialService;
import de.tiktak.grocman.security.domain.PublicEndpoint;
import de.tiktak.grocman.security.domain.UserAccountService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Web sign-in and sign-out (API-AUTH, Q-SEC-2, W01). */
@RestController
@RequestMapping(AuthController.BASE_PATH)
@Tag(name = "auth")
public class AuthController {

    static final String BASE_PATH = "/api/v1/auth";
    /** Sign-in and sign-out: session endpoints, closed to token requests (ApiSecurity). */
    static final String LOGIN_PATH = BASE_PATH + "/login";
    static final String LOGOUT_PATH = BASE_PATH + "/logout";

    private final CredentialService credentials;
    private final UserAccountService accounts;
    private final WebSessions webSessions;
    private final MeMapper mapper;

    public AuthController(CredentialService credentials, UserAccountService accounts, WebSessions webSessions,
            MeMapper mapper) {
        this.credentials = credentials;
        this.accounts = accounts;
        this.webSessions = webSessions;
        this.mapper = mapper;
    }

    @PostMapping("/login")
    @PublicEndpoint
    @Operation(summary = "Sign in with user name and password; starts a web session (cookie GROCMAN_SESSION)",
            description = "Needs the CSRF token like every state-changing request; the answer carries a new token "
                    + "(cookie XSRF-TOKEN). 401 INVALID_CREDENTIALS for any wrong input, 429 LOGIN_LOCKED with "
                    + "Retry-After after five failures (Q-SEC-4). Not available with a bearer token.")
    public MeResponse login(@Valid @RequestBody LoginRequest request, HttpServletRequest httpRequest,
            HttpServletResponse httpResponse) {
        // A sign-in is never done on behalf of a user still signed in with this browser: attempts are system changes.
        SecurityContextHolder.clearContext();
        long userId = credentials.authenticate(request.username(), request.password());
        webSessions.start(httpRequest, httpResponse, userId, Boolean.TRUE.equals(request.rememberMe()));
        return mapper.toResponse(accounts.profile(userId));
    }

    @PostMapping("/logout")
    @AuthenticatedEndpoint(allowPendingPasswordChange = true)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Sign out: ends the web session and clears its cookie",
            description = "The answer carries a new CSRF token (cookie XSRF-TOKEN). Not available with a bearer token.")
    public void logout(HttpServletRequest httpRequest, HttpServletResponse httpResponse) {
        webSessions.end(httpRequest, httpResponse);
    }
}
