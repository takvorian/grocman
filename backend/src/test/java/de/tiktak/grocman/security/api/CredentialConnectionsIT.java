package de.tiktak.grocman.security.api;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.TestSession;
import de.tiktak.grocman.testsupport.TestUsers;
import de.tiktak.grocman.testsupport.TestUsers.CreatedUser;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * Q-SEC-4, API-AUTH: no request of the sign-in and password paths holds one database connection while it waits for
 * another. With a pool of one connection such a request would wait for itself and fail after the timeout.
 */
@IntegrationTest
@TestPropertySource(properties = {"spring.datasource.hikari.maximum-pool-size=1",
        "spring.datasource.hikari.connection-timeout=1000"})
class CredentialConnectionsIT {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private TestUsers users;

    @Test // Q-SEC-4: sign-in failure and success, password change wrong and right, with one connection
    void signInAndPasswordChange_needOneConnectionAtATime() throws Exception {
        CreatedUser user = users.createUser(false);

        login(user.username(), "wrong-password").andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(ErrorCodes.INVALID_CREDENTIALS));
        login("nobody-" + user.username().substring(0, 20), "wrong-password").andExpect(status().isUnauthorized());
        TestSession session = users.login(user.username(), TestUsers.PASSWORD, false);
        changePassword(session, "wrong-password").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_WRONG_PASSWORD));
        changePassword(session, TestUsers.PASSWORD).andExpect(status().isNoContent());
    }

    private ResultActions login(String username, String password) throws Exception {
        return mvc.perform(post("/api/v1/auth/login").with(users.anonymous()).contentType(MediaType.APPLICATION_JSON)
                .content(users.loginBody(username, password, false)));
    }

    private ResultActions changePassword(TestSession session, String current) throws Exception {
        return mvc.perform(put("/api/v1/me/password").with(session).contentType(MediaType.APPLICATION_JSON)
                .content("{\"currentPassword\":\"" + current + "\",\"newPassword\":\"another-password\"}"));
    }
}
