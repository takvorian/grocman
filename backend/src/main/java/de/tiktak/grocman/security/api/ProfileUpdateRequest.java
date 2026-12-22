package de.tiktak.grocman.security.api;

import de.tiktak.grocman.common.api.NameLength;
import de.tiktak.grocman.common.api.Patch;
import de.tiktak.grocman.common.validation.StorableText;
import de.tiktak.grocman.security.domain.UserAccount;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.jspecify.annotations.Nullable;

/**
 * Body of {@code PATCH /api/v1/me} (API-AUTH, W23.5): absent properties stay unchanged, {@code null} clears.
 *
 * @param displayName display name (free text, at most 100 characters); cannot be cleared
 * @param email e-mail address; {@code null} clears it
 * @param language preferred language, one of the languages texts exist in (e.g. {@code de}); {@code null} clears it
 * @param version the version read with {@code GET /me}, or header {@code If-Match} (API-C-6)
 */
public record ProfileUpdateRequest(
        @Schema(maxLength = UserAccount.DISPLAY_NAME_MAX_LENGTH, description = NameLength.RULE)
        Patch<@NotNull String> displayName,
        Patch<@Email @Size(max = UserAccount.EMAIL_MAX_LENGTH) @StorableText String> email,
        Patch<@Size(max = UserAccount.LANGUAGE_MAX_LENGTH) String> language,
        @Nullable Long version) {
}
