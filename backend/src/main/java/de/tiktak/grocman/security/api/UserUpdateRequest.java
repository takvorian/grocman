package de.tiktak.grocman.security.api;

import de.tiktak.grocman.common.api.NameLength;
import de.tiktak.grocman.common.api.Patch;
import de.tiktak.grocman.common.validation.StorableText;
import de.tiktak.grocman.security.domain.UserAccount;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * Body of {@code PATCH /api/v1/users/{id}} (API-AUTH, W24.1, W24.4): absent properties stay unchanged, {@code null}
 * clears. The user name cannot be changed; the password has its own endpoints.
 *
 * @param displayName display name (free text, at most 100 characters); cannot be cleared
 * @param email e-mail address; {@code null} clears it
 * @param language preferred language, one of the languages texts exist in; {@code null} clears it
 * @param roleIds the user's roles, at least one
 * @param active {@code false} deactivates the user: web sessions end, access tokens stop working until reactivated
 * @param version the version read, or header {@code If-Match} (API-C-6)
 */
public record UserUpdateRequest(
        @Schema(maxLength = UserAccount.DISPLAY_NAME_MAX_LENGTH, description = NameLength.RULE)
        Patch<@NotNull String> displayName,
        Patch<@Email @Size(max = UserAccount.EMAIL_MAX_LENGTH) @StorableText String> email,
        Patch<@Size(max = UserAccount.LANGUAGE_MAX_LENGTH) String> language,
        Patch<@NotNull @NotEmpty List<@NotNull Long>> roleIds,
        Patch<@NotNull Boolean> active,
        @Nullable Long version) {
}
