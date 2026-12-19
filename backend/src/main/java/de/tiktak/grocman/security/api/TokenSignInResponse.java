package de.tiktak.grocman.security.api;

/**
 * Answer of the app's sign-in (API-AUTH {@code POST /auth/tokens}, A01.1).
 *
 * @param token the personal access token, shown only in this answer; send it as {@code Authorization: Bearer <token>}
 * @param accessToken what is stored about the token
 * @param user the signed-in user; {@code mustChangePassword} says whether the password must be changed first (W01.3)
 */
public record TokenSignInResponse(String token, AccessTokenResponse accessToken, MeResponse user) {

    /** Never prints the token (logs, exception messages). */
    @Override
    public String toString() {
        return "TokenSignInResponse[token=***, accessToken=" + accessToken + ", user=" + user + "]";
    }
}
