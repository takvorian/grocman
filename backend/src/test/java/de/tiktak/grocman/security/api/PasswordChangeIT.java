package de.tiktak.grocman.security.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.security.persistence.UserAccountRepository;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.TestSession;
import de.tiktak.grocman.testsupport.TestUsers;
import de.tiktak.grocman.testsupport.TestUsers.CreatedUser;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.session.FindByIndexNameSessionRepository;
import org.springframework.session.Session;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import tools.jackson.databind.json.JsonMapper;

/** Change of the own password (API-AUTH {@code PUT /me/password}, W01.3, Q-SEC-4, Q-SEC-8). */
@IntegrationTest
class PasswordChangeIT {

    private static final String PASSWORD = "/api/v1/me/password";
    private static final String NEW_PASSWORD = "a-new-long-password";
    /** As many as the review used to show two winners. */
    private static final int PARALLEL_CHANGES = 8;

    @Autowired
    private MockMvc mvc;

    @Autowired
    private TestUsers users;

    @Autowired
    private JsonMapper json;

    @Autowired
    private UserAccountRepository userRepository;

    @Autowired
    private FindByIndexNameSessionRepository<? extends Session> sessions;

    @Test // W01.3: the forced change clears the flag and opens the application; other sessions end, the id is renewed
    void forcedChange_opensTheApplication() throws Exception {
        CreatedUser user = users.createUser(true, Permission.STOCK_READ);
        TestSession session = users.login(user.username(), TestUsers.PASSWORD, false);
        TestSession other = users.login(user.username(), TestUsers.PASSWORD, false);
        TestSession otherUser = users.loginWithPermissions();
        mvc.perform(get("/api/v1/system/info").with(session)).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCodes.PASSWORD_CHANGE_REQUIRED));

        MockHttpServletResponse response = change(session, TestUsers.PASSWORD, NEW_PASSWORD)
                .andExpect(status().isNoContent()).andReturn().getResponse();

        String renewedId = response.getCookie(TestSession.SESSION_COOKIE).getValue();
        assertThat(renewedId).isNotEqualTo(session.sessionId());
        TestSession renewed = session.withSessionId(renewedId);
        mvc.perform(get("/api/v1/me").with(renewed)).andExpect(status().isOk())
                .andExpect(jsonPath("$.mustChangePassword").value(false));
        mvc.perform(get("/api/v1/system/info").with(renewed)).andExpect(status().isOk());
        mvc.perform(get("/api/v1/me").with(session)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/me").with(other)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/me").with(otherUser)).andExpect(status().isOk());
        assertThat(sessions.findByPrincipalName(Long.toString(user.id()))).hasSize(1);
        users.login(user.username(), NEW_PASSWORD, false);
        assertThat(userRepository.findById(user.id()).orElseThrow().getPasswordHash()).hasValueSatisfying(
                hash -> assertThat(hash).startsWith("{bcrypt}").doesNotContain(NEW_PASSWORD));
    }

    @Test // W01.3: a remembered session stays persistent after the renewal of its id
    void rememberedSession_staysPersistent() throws Exception {
        CreatedUser user = users.createUser(false);
        TestSession session = users.login(user.username(), TestUsers.PASSWORD, true);

        MockHttpServletResponse response = change(session, TestUsers.PASSWORD, NEW_PASSWORD)
                .andExpect(status().isNoContent()).andReturn().getResponse();

        assertThat(LoginIT.setCookie(response, TestSession.SESSION_COOKIE)).contains("Max-Age=2592000"); // 30 days
    }

    @Test // Q-SEC-4: a wrong current password is a field error in the request language
    void wrongCurrentPassword_isFieldError() throws Exception {
        TestSession session = users.loginWithPermissions();

        change(session, "not-my-password", NEW_PASSWORD).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ErrorCodes.VALIDATION_FAILED))
                .andExpect(jsonPath("$.errors[0].field").value("currentPassword"))
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_WRONG_PASSWORD));
    }

    @Test // Q-SEC-4: the password rules apply to the new password; the old one keeps working
    void newPassword_mustFollowTheRules() throws Exception {
        CreatedUser user = users.createUser(false);
        TestSession session = users.login(user.username(), TestUsers.PASSWORD, false);

        change(session, TestUsers.PASSWORD, "short").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("newPassword"))
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_PASSWORD_TOO_SHORT))
                .andExpect(jsonPath("$.errors[0].message").value("The password must have at least 8 characters."));
        change(session, TestUsers.PASSWORD, "ä".repeat(37)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_PASSWORD_TOO_LONG));
        change(session, TestUsers.PASSWORD, user.username().toUpperCase(java.util.Locale.ROOT))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[*].code", contains(ErrorCodes.FIELD_PASSWORD_EQUALS_USERNAME)));
        change(session, TestUsers.PASSWORD, TestUsers.PASSWORD).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_PASSWORD_UNCHANGED));
        mvc.perform(put(PASSWORD).with(session).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());

        mvc.perform(get("/api/v1/me").with(session)).andExpect(status().isOk());
        users.login(user.username(), TestUsers.PASSWORD, false);
    }

    @Test // Q-SEC-2: the password change needs the CSRF token and a session
    void passwordChange_needsCsrfAndSession() throws Exception {
        TestSession session = users.loginWithPermissions();

        change(session.withoutCsrfHeader(), TestUsers.PASSWORD, NEW_PASSWORD).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCodes.CSRF_TOKEN_INVALID));
        change(users.anonymous(), TestUsers.PASSWORD, NEW_PASSWORD).andExpect(status().isUnauthorized());
    }

    @Test // N4, Q-NF-2: parallel changes from one session: exactly one wins, the others never get 500
    void parallelChanges_exactlyOneWins() throws Exception {
        CreatedUser user = users.createUser(false);
        TestSession session = users.login(user.username(), TestUsers.PASSWORD, false);
        java.util.concurrent.CountDownLatch start = new java.util.concurrent.CountDownLatch(1);
        java.util.List<Integer> statuses;
        try (java.util.concurrent.ExecutorService executor = java.util.concurrent.Executors.newFixedThreadPool(
                PARALLEL_CHANGES)) {
            java.util.List<java.util.concurrent.Future<Integer>> futures = java.util.stream.IntStream
                    .range(0, PARALLEL_CHANGES).mapToObj(index -> executor.submit(() -> {
                        start.await();
                        return change(session, TestUsers.PASSWORD, NEW_PASSWORD + index).andReturn().getResponse()
                                .getStatus();
                    })).toList();
            start.countDown();
            statuses = new java.util.ArrayList<>();
            for (java.util.concurrent.Future<Integer> future : futures) {
                statuses.add(future.get());
            }
        }

        assertThat(statuses).filteredOn(status -> status == 204).hasSize(1);
        // 409: lost the race; 400: checked against the new password; 429: such wrong passwords reached the lock;
        // 401: started after the session id was renewed
        assertThat(statuses).as(statuses.toString()).allMatch(
                status -> List.of(204, 409, 400, 429, 401).contains(status), "204, 409, 400, 429 or 401");
    }

    private ResultActions change(RequestPostProcessor session, String current, String next) throws Exception {
        return mvc.perform(put(PASSWORD).with(session).header(HttpHeaders.ACCEPT_LANGUAGE, "en")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(new Body(current, next))));
    }

    private record Body(String currentPassword, String newPassword) {
    }
}
