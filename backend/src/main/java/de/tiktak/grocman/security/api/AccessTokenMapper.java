package de.tiktak.grocman.security.api;

import de.tiktak.grocman.security.domain.AccessTokenInfo;
import org.springframework.stereotype.Component;

/** Maps {@link AccessTokenInfo} to {@link AccessTokenResponse}. */
@Component
public class AccessTokenMapper {

    public AccessTokenResponse toResponse(AccessTokenInfo token) {
        return new AccessTokenResponse(token.id(), token.name(), token.createdAt(), token.lastUsedAt(),
                token.expiresAt(), token.current());
    }
}
