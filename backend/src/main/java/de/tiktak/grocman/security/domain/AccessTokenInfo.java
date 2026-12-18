package de.tiktak.grocman.security.domain;

import java.time.Instant;
import org.jspecify.annotations.Nullable;

/**
 * What a user sees of an access token (W23.5, W24.2): never the token or its hash.
 *
 * @param current whether it is the token of the current request
 */
public record AccessTokenInfo(long id, String name, Instant createdAt, @Nullable Instant lastUsedAt,
        @Nullable Instant expiresAt, boolean current) {

    static AccessTokenInfo of(AccessToken token, @Nullable Long currentTokenId) {
        return new AccessTokenInfo(token.getId(), token.getName(), token.getCreatedAt(),
                token.getLastUsedAt().orElse(null), token.getExpiresAt().orElse(null),
                token.getId().equals(currentTokenId));
    }
}
