package de.tiktak.grocman.security.api;

import de.tiktak.grocman.common.api.NameLength;
import de.tiktak.grocman.security.domain.AccessToken;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Body of {@code POST /api/v1/auth/tokens}: the app's sign-in (API-AUTH, A01.1, Q-SEC-3).
 *
 * @param deviceName name of the token, shown in the list of tokens (free text, at most 100 characters)
 */
public record TokenSignInRequest(@NotNull @Size(max = LoginRequest.USERNAME_MAX_LENGTH) String username,
        @NotNull String password, @Schema(maxLength = AccessToken.NAME_MAX_LENGTH, description = NameLength.RULE)
        @NotNull String deviceName) {

    /** Never prints the password (logs, exception messages). */
    @Override
    public String toString() {
        return "TokenSignInRequest[username=" + username + ", password=***, deviceName=" + deviceName + "]";
    }
}
