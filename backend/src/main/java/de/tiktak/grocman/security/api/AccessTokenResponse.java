package de.tiktak.grocman.security.api;

import java.time.Instant;
import org.jspecify.annotations.Nullable;

/**
 * A personal access token as listed (API-AUTH {@code GET /me/tokens}, W23.5, W24.2); never the token itself.
 *
 * @param name device or script name
 * @param lastUsedAt last use, recorded at most every five minutes; absent when never used
 * @param expiresAt end of validity; absent when the token does not expire
 * @param current whether this is the token of the current request
 */
public record AccessTokenResponse(Long id, String name, Instant createdAt, @Nullable Instant lastUsedAt,
        @Nullable Instant expiresAt, Boolean current) {
}
