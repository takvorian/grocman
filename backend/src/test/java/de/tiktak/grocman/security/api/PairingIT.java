package de.tiktak.grocman.security.api;

import static de.tiktak.grocman.testsupport.JsonAssertions.absent;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.security.domain.PairingService;
import de.tiktak.grocman.security.domain.UserAccount;
import de.tiktak.grocman.security.persistence.PairingCodeRepository;
import de.tiktak.grocman.security.persistence.UserAccountRepository;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.TestSession;
import de.tiktak.grocman.testsupport.TestToken;
import de.tiktak.grocman.testsupport.TestUsers;
import de.tiktak.grocman.testsupport.TestUsers.CreatedUser;
import jakarta.servlet.http.Cookie;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The app's sign-in from a QR code (API-AUTH {@code /auth/pairing}, A01.1, D5, Q-SEC-3) on every database. */
@IntegrationTest
class PairingIT {

    private static final String PAIRING = "/api/v1/auth/pairing";
    private static final String REDEEM = PAIRING + "/redeem";
    private static final String ME = "/api/v1/me";
    private static final String USERS = "/api/v1/users/";
    private static final int RACES = 5;
    private static final int PASSWORD_RACES = 10;

    @Autowired
    private MockMvc mvc;

    @Autowired
    private TestUsers users;

    @Autowired
    private JsonMapper json;

    @Autowired
    private Clock clock;

    @Autowired
    private UserAccountRepository accounts;

    @Autowired
    private PairingCodeRepository pairingCodes;

    @Autowired
    private PairingService pairingService;

    @Autowired
    private TransactionTemplate transactions;

    @Test // A01.1, Q-SEC-3: a code from the web session is redeemed once for a token of the same user
    void redeem_issuesATokenOnce() throws Exception {
        CreatedUser user = users.createUser(false, Permission.STOCK_READ);
        TestSession session = users.login(user.username(), TestUsers.PASSWORD, false);
        Instant before = clock.instant();

        JsonNode pairing = json.readTree(mvc.perform(post(PAIRING).with(session)).andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(org.hamcrest.Matchers.matchesPattern("gmp_[A-Za-z0-9_-]{43}")))
                .andReturn().getResponse().getContentAsString());
        assertThat(Instant.parse(pairing.get("expiresAt").asString()))
                .isBetween(before.plus(PairingService.VALIDITY).minusSeconds(1),
                        clock.instant().plus(PairingService.VALIDITY));

        MockHttpServletResponse response = redeem(pairing.get("code").asString(), " Pixel 9 ")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.token").value(org.hamcrest.Matchers.startsWith("gms_")))
                .andExpect(jsonPath("$.accessToken.name").value("Pixel 9"))
                .andExpect(absent("$.accessToken", "expiresAt"))
                .andExpect(jsonPath("$.user.id").value(user.id()))
                .andExpect(jsonPath("$.user.permissions[0]").value("STOCK_READ"))
                .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE))
                .andReturn().getResponse();
        JsonNode body = json.readTree(response.getContentAsString());
        assertThat(response.getHeader(HttpHeaders.LOCATION))
                .isEqualTo("/api/v1/me/tokens/" + body.get("accessToken").get("id").asLong());
        mvc.perform(get(ME).header(HttpHeaders.AUTHORIZATION, "Bearer " + body.get("token").asString()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.id").value(user.id()));

        invalid(redeem(pairing.get("code").asString(), "Second phone"));
    }

    @Test // A01.1: a new code invalidates the earlier one
    void newCode_replacesTheEarlierOne() throws Exception {
        TestSession session = users.loginWithPermissions();
        String first = code(session);
        String second = code(session);

        invalid(redeem(first, "Phone"));
        redeem(second, "Phone").andExpect(status().isCreated());
    }

    @Test // A01.1: every failure is the same 401; the device name is checked before the code is consumed
    void invalidInput_isRejectedWithoutConsumingTheCode() throws Exception {
        TestSession session = users.loginWithPermissions();
        String code = code(session);

        redeem(code, " ").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("deviceName"));
        redeem(code, "x".repeat(101)).andExpect(status().isBadRequest());
        String problem = invalid(redeem("gmp_" + "A".repeat(43), "Phone"));
        assertThat(invalid(redeem("not a code", "Phone"))).isEqualTo(problem);
        assertThat(invalid(redeem("gms_" + code.substring(4), "Phone"))).isEqualTo(problem);
        mvc.perform(post(REDEEM).contentType(MediaType.APPLICATION_JSON).content("{\"code\":\"" + code + "\"}"))
                .andExpect(status().isBadRequest());
        redeem(code, "Phone").andExpect(status().isCreated());
    }

    @Test // A01.1: deactivating deletes the user's codes: they do not come back with the reactivation
    void deactivation_deletesTheCodes() throws Exception {
        CreatedUser user = users.createUser(false);
        String code = code(users.login(user.username(), TestUsers.PASSWORD, false));

        patchUser(user.id(), "{\"active\":false,\"version\":" + version(user.id()) + "}");
        invalid(redeem(code, "Phone"));
        patchUser(user.id(), "{\"active\":true,\"version\":" + version(user.id()) + "}");
        invalid(redeem(code, "Phone"));
    }

    @Test // A01.1, W24.1: an administrator setting the password deletes the user's codes
    void passwordSetByAnAdministrator_deletesTheCodes() throws Exception {
        CreatedUser user = users.createUser(false);
        String code = code(users.login(user.username(), TestUsers.PASSWORD, false));

        mvc.perform(put(USERS + user.id() + "/password").with(userAdministrator())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"password\":\"temporary-password\",\"version\":" + version(user.id()) + "}"))
                .andExpect(status().isOk());

        invalid(redeem(code, "Phone"));
    }

    @Test // A01.1, W24.1: an administrator removing the password deletes the user's codes
    void passwordRemovedByAnAdministrator_deletesTheCodes() throws Exception {
        CreatedUser user = users.createUser(false);
        String code = code(users.login(user.username(), TestUsers.PASSWORD, false));

        mvc.perform(delete(USERS + user.id() + "/password").with(userAdministrator())
                .header(HttpHeaders.IF_MATCH, Long.toString(version(user.id())))).andExpect(status().isOk());

        invalid(redeem(code, "Phone"));
    }

    @Test // A01.1, W01.3: the user's own password change deletes the user's codes
    void ownPasswordChange_deletesTheCodes() throws Exception {
        CreatedUser user = users.createUser(false);
        TestSession session = users.login(user.username(), TestUsers.PASSWORD, false);
        String code = code(session);

        mvc.perform(put(ME + "/password").with(session).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("currentPassword", TestUsers.PASSWORD,
                                "newPassword", "a-completely-new-password"))))
                .andExpect(status().is2xxSuccessful());

        invalid(redeem(code, "Phone"));
    }

    @Test // A01.1, W01.3: a pending password change carries over to the token
    void pendingPasswordChange_limitsTheToken() throws Exception {
        CreatedUser user = users.createUser(false, Permission.USER_ADMIN);
        String code = code(users.login(user.username(), TestUsers.PASSWORD, false));
        // Through the API a code cannot outlive a password set by an administrator; the flag is set directly here to
        // show that the token would still be limited.
        UserAccount account = accounts.findById(user.id()).orElseThrow();
        account.setPassword(account.getPasswordHash().orElseThrow(), true);
        accounts.save(account);

        String token = json.readTree(redeem(code, "Phone").andExpect(status().isCreated())
                .andExpect(jsonPath("$.user.mustChangePassword").value(true))
                .andReturn().getResponse().getContentAsString()).get("token").asString();
        mvc.perform(get("/api/v1/users").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCodes.PASSWORD_CHANGE_REQUIRED));
    }

    @Test // A01.1: a failed redeem answers with exactly the headers of a failed token sign-in (no challenge)
    void failedRedeem_hasTheHeadersOfAFailedTokenSignIn() throws Exception {
        MockHttpServletResponse redeem = redeem("gmp_" + "B".repeat(43), "Phone").andReturn().getResponse();
        MockHttpServletResponse signIn = mvc.perform(post("/api/v1/auth/tokens").header(HttpHeaders.ACCEPT_LANGUAGE,
                        "en").contentType(MediaType.APPLICATION_JSON)
                        .content(users.tokenSignInBody("nobody-" + java.util.UUID.randomUUID(), "wrong-password",
                                "Phone")))
                .andReturn().getResponse();

        assertThat(signIn.getStatus()).isEqualTo(401);
        assertThat(redeem.getStatus()).isEqualTo(401);
        assertThat(redeem.getHeaderNames()).containsExactlyInAnyOrderElementsOf(signIn.getHeaderNames());
        for (String name : signIn.getHeaderNames()) {
            if (!name.equalsIgnoreCase(HttpHeaders.CONTENT_LENGTH)) {
                assertThat(redeem.getHeaders(name)).as(name).isEqualTo(signIn.getHeaders(name));
            }
        }
    }

    @Test // A01.1: a code created at the moment an administrator sets the password never survives the change
    void pairingRacingAPasswordChange_leavesNoCode() throws Exception {
        TestSession admin = userAdministrator();
        for (int race = 0; race < PASSWORD_RACES; race++) {
            CreatedUser user = users.createUser(false);
            TestSession session = users.login(user.username(), TestUsers.PASSWORD, false);
            long version = version(user.id());
            CountDownLatch start = new CountDownLatch(1);
            try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
                Future<MockHttpServletResponse> pairingCode = executor.submit(() -> {
                    start.await();
                    return mvc.perform(post(PAIRING).with(session)).andReturn().getResponse();
                });
                Future<Integer> passwordChange = executor.submit(() -> {
                    start.await();
                    return mvc.perform(put(USERS + user.id() + "/password").with(admin)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"password\":\"temporary-password\",\"version\":" + version + "}"))
                            .andReturn().getResponse().getStatus();
                });
                start.countDown();
                MockHttpServletResponse pairingResponse = pairingCode.get();
                assertThat(passwordChange.get()).as("password change").isEqualTo(200);
                assertThat(pairingResponse.getStatus()).as("pairing code").isIn(200, 401);
                if (pairingResponse.getStatus() == 200) {
                    invalid(redeem(json.readTree(pairingResponse.getContentAsString()).get("code").asString(),
                            "Phone"));
                }
            }
            assertThat(pairingCodes.findAll()).noneMatch(code -> code.getUserAccountId() == user.id());
        }
    }

    @Test // A01.1: redeeming refuses to join a transaction that is not READ_COMMITTED (the loser would answer 409)
    void redeem_refusesAnOuterTransactionWithOtherIsolation() throws Exception {
        String code = code(users.loginWithPermissions());

        assertThatThrownBy(() -> transactions.executeWithoutResult(status -> pairingService.redeem(code, "Phone")))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("READ_COMMITTED");
        redeem(code, "Phone").andExpect(status().isCreated());
    }

    private TestSession userAdministrator() throws Exception {
        return users.loginWithPermissions(Permission.USER_ADMIN);
    }

    private void patchUser(long id, String body) throws Exception {
        mvc.perform(patch(USERS + id).with(userAdministrator()).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk());
    }

    private long version(long id) throws Exception {
        return json.readTree(mvc.perform(get(USERS + id).with(userAdministrator())).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString()).get("version").asLong();
    }

    @Test // A01.1, D5, Q-SEC-3: only a web session creates codes: not a token, not before the password change
    void create_needsAReadyWebSession() throws Exception {
        TestToken token = users.tokenWithPermissions();
        mvc.perform(post(PAIRING).with(token)).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCodes.SESSION_REQUIRED));
        mvc.perform(post(PAIRING).with(users.anonymous())).andExpect(status().isUnauthorized());
        CreatedUser pending = users.createUser(true);
        TestSession session = users.login(pending.username(), TestUsers.PASSWORD, false);
        mvc.perform(post(PAIRING).with(session)).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCodes.PASSWORD_CHANGE_REQUIRED));
        mvc.perform(post(PAIRING).with(users.loginWithPermissions().withoutCsrfHeader()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCodes.CSRF_TOKEN_INVALID));
    }

    @Test // Q-SEC-2: redeeming is stateless: a session cookie that comes along is ignored, no CSRF token needed
    void redeem_ignoresASessionCookie() throws Exception {
        TestSession session = users.loginWithPermissions();
        String code = code(session);

        mvc.perform(post(REDEEM).cookie(new Cookie(TestSession.SESSION_COOKIE, session.sessionId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("code", code, "deviceName", "Phone"))))
                .andExpect(status().isCreated())
                .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE));
        mvc.perform(get(ME).with(session)).andExpect(status().isOk());
    }

    @Test // A01.1: a code works exactly once, also when redeemed twice at the same moment
    void parallelRedeems_issueExactlyOneToken() throws Exception {
        TestSession session = users.loginWithPermissions();
        for (int race = 0; race < RACES; race++) {
            String code = code(session);
            CountDownLatch start = new CountDownLatch(1);
            List<Integer> statuses = new ArrayList<>();
            try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
                List<Future<Integer>> futures = new ArrayList<>();
                for (int i = 0; i < 2; i++) {
                    futures.add(executor.submit(() -> {
                        start.await();
                        return redeem(code, "Phone").andReturn().getResponse().getStatus();
                    }));
                }
                start.countDown();
                for (Future<Integer> future : futures) {
                    statuses.add(future.get());
                }
            }
            assertThat(statuses).as(statuses.toString()).containsExactlyInAnyOrder(201, 401);
        }
        mvc.perform(get("/api/v1/me/tokens").with(session)).andExpect(jsonPath("$.totalElements").value(RACES));
    }

    private String code(TestSession session) throws Exception {
        return json.readTree(mvc.perform(post(PAIRING).with(session)).andExpect(status().isOk()).andReturn()
                .getResponse().getContentAsString()).get("code").asString();
    }

    private ResultActions redeem(String code, String deviceName) throws Exception {
        return mvc.perform(post(REDEEM).header(HttpHeaders.ACCEPT_LANGUAGE, "en")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("code", code, "deviceName", deviceName))));
    }

    /** Asserts the one answer of every failed redeem and returns it (without the instance). */
    private String invalid(ResultActions result) throws Exception {
        MockHttpServletResponse response = result.andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(ErrorCodes.PAIRING_CODE_INVALID))
                .andExpect(header().doesNotExist(HttpHeaders.WWW_AUTHENTICATE))
                .andReturn().getResponse();
        JsonNode body = json.readTree(response.getContentAsString());
        return body.get("code").asString() + " " + body.get("detail").asString();
    }
}
