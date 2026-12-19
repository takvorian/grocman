package de.tiktak.grocman.testsupport;

import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/**
 * A client signed in with a personal access token (Q-SEC-3), like the app: every request carries
 * {@code Authorization: Bearer <token>} and nothing else (no cookie, no CSRF header). Use as
 * {@code mvc.perform(get(...).with(token))}.
 *
 * @param userId the user the token belongs to
 * @param tokenId id of the token (for {@code DELETE /me/tokens/{id}})
 * @param token the token in clear text
 */
public record TestToken(long userId, long tokenId, String token) implements RequestPostProcessor {

    @Override
    public MockHttpServletRequest postProcessRequest(MockHttpServletRequest request) {
        request.addHeader(HttpHeaders.AUTHORIZATION, "Bearer " + token);
        return request;
    }
}
