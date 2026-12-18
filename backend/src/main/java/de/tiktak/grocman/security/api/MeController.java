package de.tiktak.grocman.security.api;

import de.tiktak.grocman.security.domain.AuthenticatedEndpoint;
import de.tiktak.grocman.security.domain.CurrentUser;
import de.tiktak.grocman.security.domain.UserAccountService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The signed-in user: profile, permissions, password (API-AUTH, W01.3). */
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

    @PutMapping("/password")
    @AuthenticatedEndpoint(allowPendingPasswordChange = true)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Change the own password",
            description = "Clears a pending password change, ends all other sessions of the user and renews the "
                    + "session id. A wrong current password is a field error WRONG_PASSWORD and counts as failed "
                    + "sign-in (Q-SEC-4).")
    public void changePassword(@Valid @RequestBody PasswordChangeRequest request, HttpServletRequest httpRequest) {
        long userId = currentUser.require().id();
        accounts.changeOwnPassword(userId, request.currentPassword(), request.newPassword());
        webSessions.renewAfterPasswordChange(httpRequest, userId);
    }
}
