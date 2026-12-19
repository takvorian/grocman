package de.tiktak.grocman.security.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.security.persistence.RoleRepository;
import de.tiktak.grocman.security.persistence.UserAccountRepository;
import de.tiktak.grocman.testsupport.AccessProbeController;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.TestItemController;
import de.tiktak.grocman.testsupport.TestSession;
import de.tiktak.grocman.testsupport.TestToken;
import de.tiktak.grocman.testsupport.TestUsers;
import de.tiktak.grocman.testsupport.TestUsers.CreatedUser;
import de.tiktak.grocman.testsupport.UnannotatedProbeController;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.session.FindByIndexNameSessionRepository;
import org.springframework.session.Session;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.support.TransactionTemplate;

/** Requests authenticated with a personal access token (API-C-2, Q-SEC-3, A01.2) through the real filter chain. */
@IntegrationTest
@Import({AccessProbeController.class, TestItemController.class, UnannotatedProbeController.class})
class BearerAuthenticationIT {

    private static final String STOCK = "/api/v1/test-access/stock";
    private static final String PUBLIC = "/api/v1/test-access/public";
    private static final String ME = "/api/v1/me";
    private static final String CHALLENGE = "Bearer error=\"invalid_token\"";
    /** Well-formed, but never issued. */
    private static final String UNKNOWN_TOKEN = "gms_" + "A".repeat(43);

    @Autowired
    private MockMvc mvc;

    @Autowired
    private TestUsers users;

    @Autowired
    private UserAccountRepository userRepository;

    @Autowired
    private RoleRepository roleRepository;

    @Autowired
    private TransactionTemplate transactions;

    @Autowired
    private FindByIndexNameSessionRepository<? extends Session> sessions;

    @Test // API-C-2, Q-SEC-5: a token acts as its user; permissions are checked as for a session; no CSRF token needed
    void token_actsAsItsUserWithItsPermissions() throws Exception {
        TestToken reader = users.tokenWithPermissions(Permission.STOCK_READ);

        mvc.perform(get(STOCK).with(reader)).andExpect(status().isOk())
                .andExpect(content().string(AccessProbeController.OK));
        mvc.perform(get(ME).with(reader)).andExpect(status().isOk()).andExpect(jsonPath("$.id").value(reader.userId()))
                .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE));
        mvc.perform(post(STOCK).with(reader).header(HttpHeaders.ACCEPT_LANGUAGE, "de"))
                .andExpect(status().isForbidden())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value(ErrorCodes.FORBIDDEN))
                .andExpect(header().doesNotExist(HttpHeaders.WWW_AUTHENTICATE));
        TestToken booker = users.tokenWithPermissions(Permission.STOCK_BOOK);
        mvc.perform(post(STOCK).with(booker)).andExpect(status().isOk());
    }

    @Test // API-C-2, Q-SEC-3: unknown, malformed and revoked tokens all get the same 401 with the RFC 6750 challenge
    void invalidTokens_areRejectedAlike() throws Exception {
        TestToken revoked = users.tokenWithPermissions(Permission.STOCK_READ);
        mvc.perform(delete("/api/v1/me/tokens/" + revoked.tokenId()).with(revoked))
                .andExpect(status().isNoContent());

        List<String> answers = new java.util.ArrayList<>();
        for (String authorization : new String[] {"Bearer " + revoked.token(), "Bearer " + UNKNOWN_TOKEN,
                "Bearer junk", "Bearer ", "Bearer", "bearer " + UNKNOWN_TOKEN, "BEARER  " + UNKNOWN_TOKEN + " ",
                "Bearer " + revoked.token() + "x"}) {
            answers.add(mvc.perform(get(STOCK).header(HttpHeaders.AUTHORIZATION, authorization))
                    .andExpect(status().isUnauthorized())
                    .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                    .andExpect(jsonPath("$.code").value(ErrorCodes.UNAUTHENTICATED))
                    .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, CHALLENGE))
                    .andReturn().getResponse().getContentAsString());
        }
        assertThat(answers).allMatch(answer -> answer.equals(answers.getFirst()));
    }

    @Test // Q-SEC-1: public endpoints stay public whatever token comes along; a valid token is used there too
    void publicEndpoints_stayPublic() throws Exception {
        TestToken valid = users.tokenWithPermissions();
        RequestPostProcessor invalid = request -> {
            request.addHeader(HttpHeaders.AUTHORIZATION, "Bearer " + UNKNOWN_TOKEN);
            return request;
        };

        for (RequestPostProcessor client : List.of(valid, invalid)) {
            mvc.perform(get(PUBLIC).with(client)).andExpect(status().isOk());
            mvc.perform(post(PUBLIC).with(client)).andExpect(status().isOk()); // no CSRF token
            mvc.perform(get("/actuator/health").with(client)).andExpect(status().isOk());
        }
    }

    @Test // Q-SEC-6: deactivating the user rejects the token at once; reactivating makes it work again
    void deactivatedUser_isRejected() throws Exception {
        TestToken token = users.tokenWithPermissions(Permission.STOCK_READ);

        transactions.executeWithoutResult(status -> userRepository.findById(token.userId()).orElseThrow()
                .setActive(false));
        mvc.perform(get(STOCK).with(token)).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(ErrorCodes.UNAUTHENTICATED))
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, CHALLENGE));

        transactions.executeWithoutResult(status -> userRepository.findById(token.userId()).orElseThrow()
                .setActive(true));
        mvc.perform(get(STOCK).with(token)).andExpect(status().isOk());
    }

    @Test // Q-SEC-6: permission changes of the user's role take effect with the next request
    void roleChanges_takeEffectImmediately() throws Exception {
        TestToken token = users.tokenWithPermissions(Permission.STOCK_READ);
        long roleId = transactions.execute(status -> userRepository.findById(token.userId()).orElseThrow()
                .getRoles().iterator().next().getId());

        transactions.executeWithoutResult(status -> roleRepository.findById(roleId).orElseThrow()
                .setPermissions(Set.of()));
        mvc.perform(get(STOCK).with(token)).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCodes.FORBIDDEN));

        transactions.executeWithoutResult(status -> roleRepository.findById(roleId).orElseThrow()
                .setPermissions(Set.of(Permission.STOCK_READ, Permission.STOCK_BOOK)));
        mvc.perform(post(STOCK).with(token)).andExpect(status().isOk());
    }

    @Test // Q-SEC-2, Q-SEC-3: the session endpoints stay closed to token requests: 403 with a valid token, 401 else
    void sessionEndpoints_areClosedToTokens() throws Exception {
        CreatedUser user = users.createUser(false);
        TestToken token = users.signInWithToken(user.username(), TestUsers.PASSWORD);
        String loginBody = users.loginBody(user.username(), TestUsers.PASSWORD, false);

        mvc.perform(post("/api/v1/auth/login").with(token).contentType(MediaType.APPLICATION_JSON).content(loginBody))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCodes.SESSION_REQUIRED))
                .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE));
        mvc.perform(post("/api/v1/auth/logout").with(token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCodes.SESSION_REQUIRED));
        for (String path : new String[] {"/api/v1/auth/login", "/api/v1/auth/logout"}) {
            mvc.perform(post(path).header(HttpHeaders.AUTHORIZATION, "Bearer " + UNKNOWN_TOKEN)
                            .contentType(MediaType.APPLICATION_JSON).content(loginBody))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value(ErrorCodes.UNAUTHENTICATED))
                    .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, CHALLENGE))
                    .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE));
        }
    }

    @Test // Q-SEC-2, API-C-2: a bearer request never reads the session cookie that comes along
    void bearerRequest_ignoresTheSessionCookie() throws Exception {
        TestToken token = users.tokenWithPermissions();
        TestSession otherUser = users.loginWithPermissions(Permission.STOCK_READ);

        mvc.perform(get(ME).with(otherUser).with(token)).andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(token.userId()))
                .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE));
        mvc.perform(get(STOCK).with(otherUser).with(token)).andExpect(status().isForbidden());
        mvc.perform(get(STOCK).with(otherUser)).andExpect(status().isOk());
    }

    @Test // Q-SEC-3: a password change with a token ends every web session of the user and keeps every token
    void passwordChangeWithAToken_endsTheSessionsAndKeepsTheTokens() throws Exception {
        CreatedUser user = users.createUser(false);
        TestToken token = users.signInWithToken(user.username(), TestUsers.PASSWORD);
        TestToken second = users.signInWithToken(user.username(), TestUsers.PASSWORD);
        TestSession session = users.login(user.username(), TestUsers.PASSWORD, false);

        mvc.perform(put(ME + "/password").with(session).with(token).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"" + TestUsers.PASSWORD
                                + "\",\"newPassword\":\"a-new-long-password\"}"))
                .andExpect(status().isNoContent())
                .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE));

        mvc.perform(get(ME).with(session)).andExpect(status().isUnauthorized());
        assertThat(sessions.findByPrincipalName(Long.toString(user.id()))).isEmpty();
        mvc.perform(get(ME).with(token)).andExpect(status().isOk());
        mvc.perform(get(ME).with(second)).andExpect(status().isOk());
    }
}
