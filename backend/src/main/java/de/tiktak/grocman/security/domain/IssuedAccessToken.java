package de.tiktak.grocman.security.domain;

/**
 * A token just created (Q-SEC-3): the only moment its text exists outside the client.
 *
 * @param token the token in clear text; shown once, never stored or logged
 * @param info what is stored about it
 * @param userId the owner
 */
public record IssuedAccessToken(String token, AccessTokenInfo info, long userId) {

    /** Never prints the token (logs, exception messages). */
    @Override
    public String toString() {
        return "IssuedAccessToken[token=***, info=" + info + ", userId=" + userId + "]";
    }
}
