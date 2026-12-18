package de.tiktak.grocman.security.api;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.TestSession;
import de.tiktak.grocman.testsupport.TestUsers;
import de.tiktak.grocman.testsupport.TestUsers.CreatedUser;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/**
 * D6, Q-SEC-2: idle timeout of 12 hours, 30 days with "stay signed in". The test moves the last access of the stored
 * session back (Spring Session checks the expiry against the system clock).
 */
@IntegrationTest
class SessionExpiryIT {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private TestUsers users;

    @Autowired
    private JdbcTemplate jdbc;

    @Test // D6: after 13 idle hours a normal session has expired, a remembered one has not
    void thirteenIdleHours_endOnlyTheNormalSession() throws Exception {
        CreatedUser user = users.createUser(false);
        TestSession normal = users.login(user.username(), TestUsers.PASSWORD, false);
        TestSession remembered = users.login(user.username(), TestUsers.PASSWORD, true);

        idle(normal, Duration.ofHours(11));
        mvc.perform(get("/api/v1/me").with(normal)).andExpect(status().isOk());
        idle(normal, Duration.ofHours(13));
        idle(remembered, Duration.ofHours(13));

        mvc.perform(get("/api/v1/me").with(normal)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/me").with(remembered)).andExpect(status().isOk());
    }

    @Test // Q-SEC-2: a remembered session expires after 30 idle days
    void thirtyOneIdleDays_endARememberedSession() throws Exception {
        CreatedUser user = users.createUser(false);
        TestSession remembered = users.login(user.username(), TestUsers.PASSWORD, true);

        idle(remembered, Duration.ofDays(29));
        mvc.perform(get("/api/v1/me").with(remembered)).andExpect(status().isOk());
        idle(remembered, Duration.ofDays(31));
        mvc.perform(get("/api/v1/me").with(remembered)).andExpect(status().isUnauthorized());
    }

    private void idle(TestSession session, Duration idle) {
        String sessionId = LoginIT.sessionId(session);
        long lastAccess = Instant.now().minus(idle).toEpochMilli();
        Integer maxInactiveSeconds = jdbc.queryForObject(
                "SELECT MAX_INACTIVE_INTERVAL FROM SPRING_SESSION WHERE SESSION_ID = ?", Integer.class, sessionId);
        // The expiry as Spring Session computes it, so that its cleanup job (every minute) never deletes a session
        // that the test still expects to be alive.
        long expiry = lastAccess + Duration.ofSeconds(maxInactiveSeconds).toMillis();
        int updated = jdbc.update("UPDATE SPRING_SESSION SET LAST_ACCESS_TIME = ?, EXPIRY_TIME = ? WHERE SESSION_ID = ?",
                lastAccess, expiry, sessionId);
        if (updated != 1) {
            throw new IllegalStateException("Session not found");
        }
    }
}
