package de.tiktak.grocman.security.api;

import static de.tiktak.grocman.testsupport.JsonAssertions.absent;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.security.domain.AccessToken;
import de.tiktak.grocman.security.domain.AccessTokenService;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.TestSession;
import de.tiktak.grocman.testsupport.TestToken;
import de.tiktak.grocman.testsupport.TestUsers;
import de.tiktak.grocman.testsupport.TestUsers.CreatedUser;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The user's own personal access tokens (API-AUTH {@code /me/tokens}, Q-SEC-3, W23.5, W24.2, A01.2). */
@IntegrationTest
class OwnTokensIT {

    private static final String TOKENS = "/api/v1/me/tokens";
    private static final String ME = "/api/v1/me";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private TestUsers users;

    @Autowired
    private JsonMapper json;

    @Autowired
    private Clock clock;

    @Autowired
    private AccessTokenService tokenService;

    @Test // W23.5, W24.2: the list shows the own tokens with name, dates and "current", never the token or its hash
    void list_showsTheOwnTokens() throws Exception {
        CreatedUser user = users.createUser(false);
        TestToken phone = users.signInWithToken(user.username(), TestUsers.PASSWORD);
        TestToken tablet = users.signInWithToken(user.username(), TestUsers.PASSWORD);
        users.tokenWithPermissions(); // another user's token is not listed

        mvc.perform(get(TOKENS).with(phone)).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[*].id", contains((int) phone.tokenId(), (int) tablet.tokenId())))
                .andExpect(jsonPath("$.content[*].current", contains(true, false)))
                .andExpect(jsonPath("$.content[0].name").value("Test device"))
                .andExpect(jsonPath("$.content[0].createdAt").exists())
                .andExpect(jsonPath("$.content[0].lastUsedAt").exists())
                .andExpect(absent("$.content[1]", "lastUsedAt"))
                .andExpect(absent("$.content[0]", "token"))
                .andExpect(absent("$.content[0]", "tokenHash"));
        TestSession session = users.login(user.username(), TestUsers.PASSWORD, false);
        mvc.perform(get(TOKENS).with(session).param("sort", "id,desc")).andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].id", contains((int) tablet.tokenId(), (int) phone.tokenId())))
                .andExpect(jsonPath("$.content[*].current", contains(false, false)));
        mvc.perform(get(TOKENS).with(session).param("sort", "tokenHash")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_NOT_SORTABLE));
    }

    @Test // W24.2, Q-SEC-3: a token created in a web session is shown once and works as bearer token
    void create_withASession_issuesAToken() throws Exception {
        TestSession session = users.loginWithPermissions();
        Instant expiry = clock.instant().plus(Duration.ofDays(30)).plusNanos(123_456_789);

        MockHttpServletResponse response = create(session, "{\"name\":\"  Backup script \",\"expiresAt\":\""
                + expiry + "\"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.token").value(org.hamcrest.Matchers.startsWith("gms_")))
                .andExpect(jsonPath("$.accessToken.name").value("Backup script"))
                .andExpect(jsonPath("$.accessToken.expiresAt").value(
                        expiry.truncatedTo(java.time.temporal.ChronoUnit.MICROS).toString()))
                .andReturn().getResponse();

        JsonNode body = json.readTree(response.getContentAsString());
        assertThat(response.getHeader(HttpHeaders.LOCATION))
                .isEqualTo(TOKENS + "/" + body.get("accessToken").get("id").asLong());
        mvc.perform(get(ME).header(HttpHeaders.AUTHORIZATION, "Bearer " + body.get("token").asString()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.id").value(session.userId()));
        create(session, "{\"name\":\"Forever\"}").andExpect(status().isCreated())
                .andExpect(absent("$.accessToken", "expiresAt"));
    }

    @Test // Q-SEC-3: a token cannot create tokens (they would outlive its revocation)
    void create_withAToken_isForbidden() throws Exception {
        TestToken token = users.tokenWithPermissions();

        create(token, "{\"name\":\"Minted\"}").andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCodes.SESSION_REQUIRED));
        mvc.perform(get(TOKENS).with(token)).andExpect(jsonPath("$.totalElements").value(1));
    }

    @Test // W24.2: name and expiry are checked
    void create_withInvalidInput_isAFieldError() throws Exception {
        TestSession session = users.loginWithPermissions();

        create(session, "{\"name\":\" \"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("name"))
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_REQUIRED));
        create(session, "{\"name\":\"" + "x".repeat(AccessToken.NAME_MAX_LENGTH + 1) + "\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_NAME_TOO_LONG));
        create(session, "{\"name\":\"Old\",\"expiresAt\":\"" + clock.instant().minusSeconds(1) + "\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("expiresAt"))
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_NOT_IN_FUTURE))
                .andExpect(jsonPath("$.errors[0].message").value("The point in time must lie in the future."));
        create(session, "{\"expiresAt\":null}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("name"));
        create(session, "{\"name\":\"Script\",\"expiresAt\":\"tomorrow\"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("expiresAt"));
        mvc.perform(get(TOKENS).with(session)).andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test // W24.2, API-C-1: an expiry beyond what every database stores is a field error, the same on all of them
    void create_withExpiryBeyondTheStorableRange_isAFieldError() throws Exception {
        TestSession session = users.loginWithPermissions();

        for (String expiry : new String[] {"+999999999-12-31T23:59:59Z", "+10000-01-01T00:00:00Z"}) {
            create(session, "{\"name\":\"Far\",\"expiresAt\":\"" + expiry + "\"}")
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors.length()").value(1))
                    .andExpect(jsonPath("$.errors[0].field").value("expiresAt"))
                    .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_INVALID));
        }
        create(session, "{\"name\":\"Last\",\"expiresAt\":\"9999-12-31T23:59:59.999999Z\"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.accessToken.expiresAt").value("9999-12-31T23:59:59.999999Z"));
        mvc.perform(get(TOKENS).with(session)).andExpect(jsonPath("$.totalElements").value(1));
    }

    @Test // Q-SEC-3: the user administration can revoke all tokens of a user (before deleting it); others stay valid
    void revokeAllOf_revokesOnlyTheTokensOfThatUser() throws Exception {
        CreatedUser user = users.createUser(false);
        TestToken phone = users.signInWithToken(user.username(), TestUsers.PASSWORD);
        TestToken tablet = users.signInWithToken(user.username(), TestUsers.PASSWORD);
        TestToken other = users.tokenWithPermissions();

        assertThat(tokenService.revokeAllOf(user.id())).isEqualTo(2);

        mvc.perform(get(ME).with(phone)).andExpect(status().isUnauthorized());
        mvc.perform(get(ME).with(tablet)).andExpect(status().isUnauthorized());
        mvc.perform(get(ME).with(other)).andExpect(status().isOk());
        assertThat(tokenService.revokeAllOf(user.id())).isZero();
    }

    @Test // A01.2: revoking the token of the request signs the app out; the next request is 401
    void revoke_theCurrentToken_signsOut() throws Exception {
        CreatedUser user = users.createUser(false);
        TestToken token = users.signInWithToken(user.username(), TestUsers.PASSWORD);
        TestToken other = users.signInWithToken(user.username(), TestUsers.PASSWORD);

        mvc.perform(delete(TOKENS + "/" + token.tokenId()).with(token)).andExpect(status().isNoContent());

        mvc.perform(get(ME).with(token)).andExpect(status().isUnauthorized())
                .andExpect(header().exists(HttpHeaders.WWW_AUTHENTICATE));
        mvc.perform(get(TOKENS).with(other)).andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].id", contains((int) other.tokenId())));
    }

    @Test // W23.5: a web session revokes any own token; a token of another user or an unknown id is 404
    void revoke_onlyOwnTokens() throws Exception {
        CreatedUser user = users.createUser(false);
        TestToken own = users.signInWithToken(user.username(), TestUsers.PASSWORD);
        TestSession session = users.login(user.username(), TestUsers.PASSWORD, false);
        TestToken foreign = users.tokenWithPermissions();

        mvc.perform(delete(TOKENS + "/" + foreign.tokenId()).with(session)).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(ErrorCodes.NOT_FOUND));
        mvc.perform(delete(TOKENS + "/" + foreign.tokenId()).with(own)).andExpect(status().isNotFound());
        mvc.perform(get(ME).with(foreign)).andExpect(status().isOk());

        mvc.perform(delete(TOKENS + "/" + own.tokenId()).with(session)).andExpect(status().isNoContent());
        mvc.perform(get(ME).with(own)).andExpect(status().isUnauthorized());
        mvc.perform(delete(TOKENS + "/" + own.tokenId()).with(session)).andExpect(status().isNotFound());
        mvc.perform(delete(TOKENS + "/" + own.tokenId()).with(session.withoutCsrfHeader()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCodes.CSRF_TOKEN_INVALID));
    }

    @Test // W01.3: before the forced password change the app can still sign out, but not list or create tokens
    void pendingPasswordChange_allowsOnlySigningOut() throws Exception {
        CreatedUser user = users.createUser(true);
        TestToken token = users.signInWithToken(user.username(), TestUsers.PASSWORD);

        mvc.perform(get(TOKENS).with(token)).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCodes.PASSWORD_CHANGE_REQUIRED));
        TestSession session = users.login(user.username(), TestUsers.PASSWORD, false);
        create(session, "{\"name\":\"Script\"}").andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCodes.PASSWORD_CHANGE_REQUIRED));
        mvc.perform(delete(TOKENS + "/" + token.tokenId()).with(token)).andExpect(status().isNoContent());
    }

    @Test // Q-SEC-1: without sign-in nothing is listed, created or revoked
    void anonymous_isRejected() throws Exception {
        TestSession anonymous = users.anonymous();

        mvc.perform(get(TOKENS)).andExpect(status().isUnauthorized());
        create(anonymous, "{\"name\":\"Script\"}").andExpect(status().isUnauthorized());
        mvc.perform(delete(TOKENS + "/1").with(anonymous)).andExpect(status().isUnauthorized());
    }

    @Test // W24.2: tokens are listed in pages
    void list_isPaged() throws Exception {
        CreatedUser user = users.createUser(false);
        TestToken first = users.signInWithToken(user.username(), TestUsers.PASSWORD);
        TestToken second = users.signInWithToken(user.username(), TestUsers.PASSWORD);

        mvc.perform(get(TOKENS).with(first).param("size", "1").param("page", "1")).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[*].id", containsInAnyOrder((int) second.tokenId())));
    }

    private ResultActions create(RequestPostProcessor client, String body) throws Exception {
        return mvc.perform(post(TOKENS).with(client).contentType(MediaType.APPLICATION_JSON).content(body));
    }
}
