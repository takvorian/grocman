package de.tiktak.grocman.security.domain;

import java.io.Serial;
import org.springframework.security.authentication.AbstractAuthenticationToken;

/**
 * A request authenticated with a personal access token (Q-SEC-3, API-C-2): the same {@link AuthenticatedUser} and
 * authorities as a web session of that user, plus the id of the token, so that {@code GET /me/tokens} can mark it and
 * endpoints can require a web session ({@link AuthenticatedEndpoint#sessionOnly()}). Holds no credentials.
 */
public final class AccessTokenAuthentication extends AbstractAuthenticationToken {

    @Serial
    private static final long serialVersionUID = 1L;

    /** Never serialised: authentications of token requests live only for the request (stateless). */
    private final transient AuthenticatedUser user;
    private final long tokenId;

    public AccessTokenAuthentication(AuthenticatedUser user, long tokenId) {
        super(user.authorities());
        this.user = user;
        this.tokenId = tokenId;
        setAuthenticated(true);
    }

    @Override
    public AuthenticatedUser getPrincipal() {
        return user;
    }

    /** No credentials: the token is never kept in memory beyond the authentication. */
    @Override
    public Object getCredentials() {
        return "";
    }

    public long getTokenId() {
        return tokenId;
    }
}
