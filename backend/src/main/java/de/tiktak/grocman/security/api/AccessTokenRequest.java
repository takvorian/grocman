package de.tiktak.grocman.security.api;

import jakarta.validation.constraints.NotNull;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

/**
 * Body of {@code POST /api/v1/me/tokens}: a token for a script (API-AUTH, W23.5, W24.2).
 *
 * @param name name of the token (free text, at most 100 characters)
 * @param expiresAt end of validity, in the future; absent or {@code null} for a token that does not expire
 */
public record AccessTokenRequest(@NotNull String name, @Nullable Instant expiresAt) {
}
