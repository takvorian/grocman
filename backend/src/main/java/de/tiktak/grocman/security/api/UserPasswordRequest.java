package de.tiktak.grocman.security.api;

import de.tiktak.grocman.security.domain.PasswordPolicy;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import org.jspecify.annotations.Nullable;

/**
 * Body of {@code PUT /api/v1/users/{id}/password} (API-AUTH, W24.1): the administrator sets a new password, which the
 * user must change at the next sign-in. The old password is not needed.
 *
 * @param password the new password: at least 8 characters, at most 72 bytes in UTF-8, not the user name
 * @param version the version read, or header {@code If-Match} (API-C-6)
 */
public record UserPasswordRequest(@Schema(minLength = PasswordPolicy.MIN_LENGTH, maxLength = PasswordPolicy.MAX_BYTES,
        description = PasswordChangeRequest.NEW_PASSWORD_RULES) @NotNull String password, @Nullable Long version) {

    /** Never prints the password (logs, exception messages). */
    @Override
    public String toString() {
        return "UserPasswordRequest[password=***, version=" + version + "]";
    }
}
