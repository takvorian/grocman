package de.tiktak.grocman.security.api;

/**
 * A personal access token just created (API-AUTH {@code POST /me/tokens}, W24.2).
 *
 * @param token the token, shown only in this answer; send it as {@code Authorization: Bearer <token>}
 * @param accessToken what is stored about the token
 */
public record IssuedTokenResponse(String token, AccessTokenResponse accessToken) {

    /** Never prints the token (logs, exception messages). */
    @Override
    public String toString() {
        return "IssuedTokenResponse[token=***, accessToken=" + accessToken + "]";
    }
}
