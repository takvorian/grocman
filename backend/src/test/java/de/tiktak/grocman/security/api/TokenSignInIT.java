package de.tiktak.grocman.security.api;

import static de.tiktak.grocman.testsupport.JsonAssertions.absent;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.security.domain.AccessToken;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.security.persistence.AccessTokenRepository;
import de.tiktak.grocman.security.persistence.LoginStateRepository;
import de.tiktak.grocman.security.persistence.UserAccountRepository;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.TestSession;
import de.tiktak.grocman.testsupport.TestToken;
import de.tiktak.grocman.testsupport.TestUsers;
import de.tiktak.grocman.testsupport.TestUsers.CreatedUser;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.session.FindByIndexNameSessionRepository;
import org.springframework.session.Session;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The app's sign-in with a personal access token (Q-SEC-3, API-AUTH {@code POST /auth/tokens}, A01.1). */
@IntegrationTest
@ExtendWith(OutputCaptureExtension.class)
class TokenSignInIT {

    private static final String TOKENS = "/api/v1/auth/tokens";
    private static final String LOGIN = "/api/v1/auth/login";
    private static final String ME = "/api/v1/me";
    private static final String SYSTEM_INFO = "/api/v1/system/info";
    private static final String DEVICE = "Pixel of Anna";
    private static final String TOKEN_FORMAT = "gms_[A-Za-z0-9_-]{43}";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private TestUsers users;

    @Autowired
    private JsonMapper json;

    @Autowired
    private AccessTokenRepository tokens;

    @Autowired
    private UserAccountRepository userRepository;

    @Autowired
    private LoginStateRepository loginStates;

    @Autowired
    private TransactionTemplate transactions;

    @Autowired
    private FindByIndexNameSessionRepository<? extends Session> sessions;

    @Test // Q-SEC-3, API-AUTH, A01.1: 201 with the token shown once, its metadata and the user; no cookie at all
    void signIn_issuesAToken(CapturedOutput output) throws Exception {
        CreatedUser user = users.createUser(false, Permission.STOCK_READ);

        MockHttpServletResponse response = signIn(post(TOKENS), user.username(), TestUsers.PASSWORD, DEVICE)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.token").value(org.hamcrest.Matchers.matchesPattern(TOKEN_FORMAT)))
                .andExpect(jsonPath("$.accessToken.name").value(DEVICE))
                .andExpect(jsonPath("$.accessToken.createdAt").exists())
                .andExpect(jsonPath("$.accessToken.current").value(false))
                .andExpect(absent("$.accessToken", "expiresAt"))
                .andExpect(absent("$.accessToken", "lastUsedAt"))
                .andExpect(jsonPath("$.user.id").value(user.id()))
                .andExpect(jsonPath("$.user.mustChangePassword").value(false))
                .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE))
                .andReturn().getResponse();

        JsonNode body = json.readTree(response.getContentAsString());
        String token = body.get("token").asString();
        long tokenId = body.get("accessToken").get("id").asLong();
        assertThat(response.getHeader(HttpHeaders.LOCATION)).isEqualTo("/api/v1/me/tokens/" + tokenId);
        mvc.perform(get(ME).header(HttpHeaders.AUTHORIZATION, "Bearer " + token)).andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(user.id()));
        assertThat(output).doesNotContain(token); // Q-SEC-3: never logged
    }

    @Test // Q-SEC-3: only the SHA-256 hash is stored, never the token
    void signIn_storesOnlyTheHash() throws Exception {
        TestToken token = users.tokenWithPermissions();

        AccessToken stored = tokens.findById(token.tokenId()).orElseThrow();
        String hash = readHash(stored);
        assertThat(hash).isEqualTo(sha256(token.token())).doesNotContain(token.token().substring(4));
        assertThat(stored.toString()).doesNotContain(hash);
        assertThat(stored.getUserAccountId()).isEqualTo(token.userId());
    }

    @Test // Q-SEC-3: two sign-ins give two independent tokens
    void everySignIn_issuesANewToken() throws Exception {
        CreatedUser user = users.createUser(false);

        TestToken first = users.signInWithToken(user.username(), TestUsers.PASSWORD);
        TestToken second = users.signInWithToken(user.username(), TestUsers.PASSWORD);

        assertThat(first.token()).isNotEqualTo(second.token());
        assertThat(first.tokenId()).isNotEqualTo(second.tokenId());
    }

    @Test // Q-SEC-3, Q-SEC-2: no CSRF token needed; a session cookie that comes along is neither used nor touched
    void signIn_needsNoCsrfToken_andIgnoresTheSession() throws Exception {
        CreatedUser user = users.createUser(false);
        TestSession otherUser = users.loginWithPermissions();
        long lastAccess = storedSession(otherUser).getLastAccessedTime().toEpochMilli();

        signIn(post(TOKENS).with(otherUser.withoutCsrfHeader()), user.username(), TestUsers.PASSWORD, DEVICE)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.user.id").value(user.id()))
                .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE));

        assertThat(storedSession(otherUser).getLastAccessedTime().toEpochMilli()).isEqualTo(lastAccess);
        mvc.perform(get(ME).with(otherUser)).andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(otherUser.userId()));
    }

    @Test // Q-SEC-3: a token that comes along does not matter; the token is issued to the user who signs in
    void signIn_withATokenOfAnotherUser_issuesForTheSignedInUser() throws Exception {
        CreatedUser user = users.createUser(false);
        TestToken other = users.tokenWithPermissions();

        signIn(post(TOKENS).with(other), user.username(), TestUsers.PASSWORD, DEVICE)
                .andExpect(status().isCreated()).andExpect(jsonPath("$.user.id").value(user.id()));
        signIn(post(TOKENS).header(HttpHeaders.AUTHORIZATION, "Bearer revoked-or-unknown"), user.username(),
                TestUsers.PASSWORD, DEVICE).andExpect(status().isCreated());
    }

    @Test // Q-SEC-4, W01.2: wrong password, unknown and inactive user all get the same 401 as the web sign-in
    void wrongCredentials_areRejectedLikeTheWebSignIn() throws Exception {
        CreatedUser user = users.createUser(false);
        CreatedUser inactive = users.createUser(false);
        transactions.executeWithoutResult(status -> userRepository.findById(inactive.id()).orElseThrow()
                .setActive(false));

        List<String> answers = new java.util.ArrayList<>();
        for (String[] credentials : new String[][] {{user.username(), "wrong-password"},
                {"nobody-" + user.username(), TestUsers.PASSWORD}, {inactive.username(), TestUsers.PASSWORD}}) {
            answers.add(signIn(post(TOKENS), credentials[0], credentials[1], DEVICE)
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value(ErrorCodes.INVALID_CREDENTIALS))
                    .andExpect(header().doesNotExist(HttpHeaders.WWW_AUTHENTICATE))
                    .andReturn().getResponse().getContentAsString());
        }
        assertThat(answers).allMatch(answer -> answer.equals(answers.getFirst()));
        assertThat(tokens.findByUserAccountId(inactive.id(), org.springframework.data.domain.Pageable.unpaged()))
                .isEmpty();
    }

    @Test // Q-SEC-4: token and web sign-in share the lock-out: five failures lock both for five minutes
    void failures_lockTheTokenSignInLikeTheWebSignIn() throws Exception {
        CreatedUser user = users.createUser(false);
        for (int attempt = 1; attempt < 5; attempt++) {
            mvc.perform(post(LOGIN).with(users.anonymous()).contentType(MediaType.APPLICATION_JSON)
                    .content(users.loginBody(user.username(), "wrong-password", false)))
                    .andExpect(status().isUnauthorized());
        }

        signIn(post(TOKENS), user.username(), "wrong-password", DEVICE).andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value(ErrorCodes.LOGIN_LOCKED))
                .andExpect(header().exists(HttpHeaders.RETRY_AFTER));
        signIn(post(TOKENS), user.username(), TestUsers.PASSWORD, DEVICE).andExpect(status().isTooManyRequests());
    }

    @Test // W01.3, Q-SEC-3: a pending password change gives a token that opens only /me and the password change
    void pendingPasswordChange_givesARestrictedToken() throws Exception {
        CreatedUser user = users.createUser(true, Permission.STOCK_READ);

        MockHttpServletResponse response = signIn(post(TOKENS), user.username(), TestUsers.PASSWORD, DEVICE)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.user.mustChangePassword").value(true))
                .andReturn().getResponse();
        String bearer = "Bearer " + json.readTree(response.getContentAsString()).get("token").asString();

        mvc.perform(get(ME).header(HttpHeaders.AUTHORIZATION, bearer)).andExpect(status().isOk());
        mvc.perform(get(SYSTEM_INFO).header(HttpHeaders.AUTHORIZATION, bearer)).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCodes.PASSWORD_CHANGE_REQUIRED));
        mvc.perform(put(ME + "/password").header(HttpHeaders.AUTHORIZATION, bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"" + TestUsers.PASSWORD
                                + "\",\"newPassword\":\"a-new-long-password\"}"))
                .andExpect(status().isNoContent());
        mvc.perform(get(SYSTEM_INFO).header(HttpHeaders.AUTHORIZATION, bearer)).andExpect(status().isOk());
    }

    @Test // Q-SEC-3: the device name is a free-text name; an invalid one is a field error, not a failed attempt
    void invalidDeviceName_isAFieldError() throws Exception {
        CreatedUser user = users.createUser(false);

        signIn(post(TOKENS), user.username(), "wrong-password", " ").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("deviceName"))
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_REQUIRED));
        signIn(post(TOKENS), user.username(), TestUsers.PASSWORD, "x".repeat(AccessToken.NAME_MAX_LENGTH + 1))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_NAME_TOO_LONG));
        mvc.perform(post(TOKENS).contentType(MediaType.APPLICATION_JSON).content("{\"username\":\"a\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ErrorCodes.VALIDATION_FAILED));
        assertThat(loginStates.findByUserAccountId(user.id()).orElseThrow().getFailedAttempts()).isZero();
    }

    private ResultActions signIn(MockHttpServletRequestBuilder request, String username, String password,
            String deviceName) throws Exception {
        return mvc.perform(request.contentType(MediaType.APPLICATION_JSON)
                .content(users.tokenSignInBody(username, password, deviceName)));
    }

    private Session storedSession(TestSession session) {
        return sessions.findById(LoginIT.sessionId(session));
    }

    private static String readHash(AccessToken token) throws ReflectiveOperationException {
        java.lang.reflect.Field field = AccessToken.class.getDeclaredField("tokenHash");
        field.setAccessible(true);
        return (String) field.get(token);
    }

    private static String sha256(String text) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(text.getBytes(StandardCharsets.UTF_8)));
    }
}
