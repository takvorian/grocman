package de.tiktak.grocman.security.api;

import de.tiktak.grocman.security.domain.AccessTokenService;
import de.tiktak.grocman.security.domain.AuthenticatedEndpoint;
import de.tiktak.grocman.security.domain.CredentialService;
import de.tiktak.grocman.security.domain.IssuedAccessToken;
import de.tiktak.grocman.security.domain.PublicEndpoint;
import de.tiktak.grocman.security.domain.UserAccountService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Web sign-in and sign-out (API-AUTH, Q-SEC-2, W01) and the app's token sign-in (Q-SEC-3, A01.1). */
@RestController
@RequestMapping(AuthController.BASE_PATH)
@Tag(name = "auth")
public class AuthController {

    static final String BASE_PATH = "/api/v1/auth";
    /** Sign-in and sign-out: session endpoints, closed to token requests (ApiSecurity). */
    static final String LOGIN_PATH = BASE_PATH + "/login";
    static final String LOGOUT_PATH = BASE_PATH + "/logout";
    /** The app's sign-in: served by the stateless filter chain (ApiSecurity), without session and CSRF token. */
    static final String TOKENS_PATH = BASE_PATH + "/tokens";

    private final CredentialService credentials;
    private final UserAccountService accounts;
    private final AccessTokenService accessTokens;
    private final WebSessions webSessions;
    private final MeMapper mapper;
    private final AccessTokenMapper tokenMapper;

    public AuthController(CredentialService credentials, UserAccountService accounts, AccessTokenService accessTokens,
            WebSessions webSessions, MeMapper mapper, AccessTokenMapper tokenMapper) {
        this.credentials = credentials;
        this.accounts = accounts;
        this.accessTokens = accessTokens;
        this.webSessions = webSessions;
        this.mapper = mapper;
        this.tokenMapper = tokenMapper;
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

    /**
     * The app's sign-in (A01.1, Q-SEC-3). Needs no CSRF token: the request carries no ambient credential (no cookie is
     * read, a session cookie that comes along is ignored), so a foreign web page cannot make a browser misuse one, and
     * the token is returned only to the caller. Never creates or touches a web session and sets no cookie.
     */
    @PostMapping("/tokens")
    @PublicEndpoint
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Sign in with user name and password and get a personal access token (app)",
            description = "Same checks and answers as POST /auth/login: 401 INVALID_CREDENTIALS for any wrong input "
                    + "(also an inactive user), 429 LOGIN_LOCKED with Retry-After after five failures (Q-SEC-4). "
                    + "The token is shown only in this answer; send it as 'Authorization: Bearer <token>'. It does "
                    + "not expire; DELETE /me/tokens/{id} revokes it. A user who must change the password gets a "
                    + "token too (user.mustChangePassword), which opens only the endpoints allowed before the "
                    + "change. No CSRF token needed; no session, no cookie.")
    public ResponseEntity<TokenSignInResponse> issueToken(@Valid @RequestBody TokenSignInRequest request) {
        // Like the web sign-in: never on behalf of a user still signed in with this client.
        SecurityContextHolder.clearContext();
        IssuedAccessToken issued = accessTokens.signIn(request.username(), request.password(), request.deviceName());
        TokenSignInResponse body = new TokenSignInResponse(issued.token(), tokenMapper.toResponse(issued.info()),
                mapper.toResponse(accounts.profile(issued.userId())));
        return ResponseEntity.created(OwnTokensController.location(issued.info().id())).body(body);
    }

    @PostMapping("/logout")
    @AuthenticatedEndpoint(allowPendingPasswordChange = true, sessionOnly = true)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Sign out: ends the web session and clears its cookie",
            description = "The answer carries a new CSRF token (cookie XSRF-TOKEN). Not available with a bearer token.")
    public void logout(HttpServletRequest httpRequest, HttpServletResponse httpResponse) {
        webSessions.end(httpRequest, httpResponse);
    }
}
