package de.tiktak.grocman.security.api;

import de.tiktak.grocman.common.domain.OptimisticLocking;
import de.tiktak.grocman.security.domain.AuthenticatedEndpoint;
import de.tiktak.grocman.security.domain.CurrentUser;
import de.tiktak.grocman.security.domain.UserAccountService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The signed-in user: profile, permissions, password (API-AUTH, W01.3, W23.5); with a session or an access token. */
@RestController
@RequestMapping("/api/v1/me")
@Tag(name = "auth")
public class MeController {

    private final CurrentUser currentUser;
    private final UserAccountService accounts;
    private final WebSessions webSessions;
    private final MeMapper mapper;

    public MeController(CurrentUser currentUser, UserAccountService accounts, WebSessions webSessions,
            MeMapper mapper) {
        this.currentUser = currentUser;
        this.accounts = accounts;
        this.webSessions = webSessions;
        this.mapper = mapper;
    }

    @GetMapping
    @AuthenticatedEndpoint(allowPendingPasswordChange = true)
    @Operation(summary = "The signed-in user with roles, effective permissions and pending password change")
    public MeResponse me() {
        return mapper.toResponse(accounts.profile(currentUser.require().id()));
    }

    @PatchMapping
    @AuthenticatedEndpoint
    @Operation(summary = "Change the own display name, e-mail address and language",
            description = "Partial update: an absent property stays unchanged, null clears it (display name: 400 "
                    + "NOT_NULL), a value sets it. Needs the version from GET /me as field version or header "
                    + "If-Match; 409 CONCURRENT_MODIFICATION when the user changed meanwhile. The language must be "
                    + "one of the languages texts exist in (400 LANGUAGE_NOT_SUPPORTED). Answers the changed user.")
    public MeResponse updateProfile(@Valid @RequestBody ProfileUpdateRequest request,
            @RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch) {
        long version = OptimisticLocking.requestedVersion(request.version(), ifMatch);
        return mapper.toResponse(accounts.updateOwnProfile(currentUser.require().id(), version,
                mapper.toChanges(request)));
    }

    /** Q-SEC-3: the user's access tokens stay valid, so that a password change does not sign out every device. */
    @PutMapping("/password")
    @AuthenticatedEndpoint(allowPendingPasswordChange = true)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Change the own password",
            description = "Clears a pending password change, ends all other web sessions of the user (with an "
                    + "access token: all of them) and renews the session id. The user's access tokens stay valid; "
                    + "they are revoked one by one (DELETE /me/tokens/{id}). A wrong current password is a field "
                    + "error WRONG_PASSWORD and counts as failed sign-in (Q-SEC-4).")
    public void changePassword(@Valid @RequestBody PasswordChangeRequest request, HttpServletRequest httpRequest) {
        long userId = currentUser.require().id();
        int generation = accounts.changeOwnPassword(userId, request.currentPassword(), request.newPassword());
        webSessions.renewAfterPasswordChange(httpRequest, userId, generation);
    }
}
