package de.tiktak.grocman.security.api;

import de.tiktak.grocman.common.api.NameLength;
import de.tiktak.grocman.common.validation.StorableText;
import de.tiktak.grocman.security.domain.PasswordPolicy;
import de.tiktak.grocman.security.domain.UserAccount;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * Body of {@code POST /api/v1/users} (API-AUTH, W24.1).
 *
 * @param username sign-in name: 3 to 50 characters, letters that reduce to a-z, digits and {@code . _ - @}; unique
 *     ignoring case and accents; cannot be changed later
 * @param displayName display name (free text, at most 100 characters)
 * @param email e-mail address, optional
 * @param language preferred language, one of the languages texts exist in (e.g. {@code de}), optional
 * @param roleIds the user's roles, at least one
 * @param password initial password, to be changed at the first sign-in; absent or {@code null} for a technical user
 *     who cannot sign in with a password and works only with access tokens
 */
public record UserCreateRequest(
        @NotNull @Size(max = LoginRequest.USERNAME_MAX_LENGTH) String username,
        @Schema(maxLength = UserAccount.DISPLAY_NAME_MAX_LENGTH, description = NameLength.RULE)
        @NotNull String displayName,
        @Nullable @Email @Size(max = UserAccount.EMAIL_MAX_LENGTH) @StorableText String email,
        @Nullable @Size(max = UserAccount.LANGUAGE_MAX_LENGTH) String language,
        @NotNull @NotEmpty List<@NotNull Long> roleIds,
        @Schema(minLength = PasswordPolicy.MIN_LENGTH, maxLength = PasswordPolicy.MAX_BYTES,
                description = PasswordChangeRequest.NEW_PASSWORD_RULES) @Nullable String password) {

    /** Never prints the password (logs, exception messages). */
    @Override
    public String toString() {
        return "UserCreateRequest[username=" + username + ", displayName=" + displayName + ", email=" + email
                + ", language=" + language + ", roleIds=" + roleIds + ", password=***]";
    }
}
