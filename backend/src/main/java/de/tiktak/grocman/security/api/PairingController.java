package de.tiktak.grocman.security.api;

import de.tiktak.grocman.security.domain.AuthenticatedEndpoint;
import de.tiktak.grocman.security.domain.CurrentUser;
import de.tiktak.grocman.security.domain.IssuedAccessToken;
import de.tiktak.grocman.security.domain.IssuedPairingCode;
import de.tiktak.grocman.security.domain.PairingService;
import de.tiktak.grocman.security.domain.PublicEndpoint;
import de.tiktak.grocman.security.domain.UserAccountService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * The app's sign-in from a QR code of the web profile (API-AUTH {@code /auth/pairing}, A01.1, D5, W23.5). The QR code
 * holds {@value #QR_CONTENT_FORMAT}; the web draws it, the app reads it (M4).
 */
@RestController
@RequestMapping(PairingController.BASE_PATH)
@Tag(name = "auth")
public class PairingController {

    static final String BASE_PATH = AuthController.BASE_PATH + "/pairing";
    /** Served by the stateless filter chain (ApiSecurity), without session and CSRF token. */
    static final String REDEEM_PATH = BASE_PATH + "/redeem";
    /** Content of the QR code; {@code server} is the percent-encoded base URL of the server as the browser sees it. */
    static final String QR_CONTENT_FORMAT = "grocman:pair?code=<code>&server=<server>";

    private final CurrentUser currentUser;
    private final PairingService pairing;
    private final UserAccountService accounts;
    private final MeMapper mapper;
    private final AccessTokenMapper tokenMapper;

    public PairingController(CurrentUser currentUser, PairingService pairing, UserAccountService accounts,
            MeMapper mapper, AccessTokenMapper tokenMapper) {
        this.currentUser = currentUser;
        this.pairing = pairing;
        this.accounts = accounts;
        this.mapper = mapper;
        this.tokenMapper = tokenMapper;
    }

    @PostMapping
    @AuthenticatedEndpoint(sessionOnly = true)
    @Operation(summary = "Create a one-time pairing code for the own account, to sign the app in from a QR code",
            description = "Only with a web session (with an access token 403 SESSION_REQUIRED) and not before a "
                    + "forced password change. The code is shown only in this answer, valid for five minutes and "
                    + "redeemable once (POST /auth/pairing/redeem); a new code invalidates the earlier ones. The web "
                    + "shows it as QR code with the content '" + QR_CONTENT_FORMAT + "', where <code> is the code "
                    + "and <server> the percent-encoded base URL of the server as the browser sees it (e.g. "
                    + "grocman:pair?code=gmp_...&server=https%3A%2F%2Fgrocman.example.org). 401 UNAUTHENTICATED "
                    + "when the session was ended meanwhile (password set or removed, user deactivated).")
    public PairingCodeResponse createPairingCode(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        IssuedPairingCode issued = pairing.create(currentUser.require().id(),
                session == null ? 0 : WebSessions.generation(session));
        return new PairingCodeResponse(issued.code(), issued.expiresAt());
    }

    /**
     * Like the token sign-in: needs no CSRF token, because the request carries no ambient credential; never creates
     * or touches a web session and sets no cookie.
     */
    @PostMapping("/redeem")
    @PublicEndpoint
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Redeem a pairing code for a personal access token (app)",
            description = "Same answer as POST /auth/tokens: the token is shown only in this answer and does not "
                    + "expire; DELETE /me/tokens/{id} revokes it. The device name is checked first (400, the code "
                    + "stays valid). A malformed, unknown, used or expired code and a code of a user who is inactive "
                    + "by now are all 401 PAIRING_CODE_INVALID. A user who must change the password gets a token "
                    + "too (user.mustChangePassword), which opens only the endpoints allowed before the change. No "
                    + "CSRF token needed; no session, no cookie.")
    public ResponseEntity<TokenSignInResponse> redeemPairingCode(@Valid @RequestBody PairingRedeemRequest request) {
        // Like the token sign-in: never on behalf of a user still signed in with this client.
        SecurityContextHolder.clearContext();
        IssuedAccessToken issued = pairing.redeem(request.code(), request.deviceName());
        TokenSignInResponse body = new TokenSignInResponse(issued.token(), tokenMapper.toResponse(issued.info()),
                mapper.toResponse(accounts.profile(issued.userId())));
        return ResponseEntity.created(OwnTokensController.location(issued.info().id())).body(body);
    }
}
