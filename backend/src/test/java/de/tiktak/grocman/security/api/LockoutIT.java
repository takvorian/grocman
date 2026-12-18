package de.tiktak.grocman.security.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.security.domain.CredentialService;
import de.tiktak.grocman.security.domain.InvalidCredentialsException;
import de.tiktak.grocman.security.domain.LoginLockedException;
import de.tiktak.grocman.security.domain.LoginState;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.MutableClock;
import de.tiktak.grocman.testsupport.TestSession;
import de.tiktak.grocman.testsupport.TestUsers;
import de.tiktak.grocman.testsupport.TestUsers.CreatedUser;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** Lock-out after failed sign-ins (Q-SEC-4, W01.2), with a clock the test moves. */
@IntegrationTest
class LockoutIT {

    private static final String LOGIN = "/api/v1/auth/login";
    private static final String WRONG = "wrong-password";
    private static final int PARALLEL_ATTEMPTS = 8;
    /** More than the 10 connections of the default pool. */
    private static final int PARALLEL_PASSWORD_CHANGES = 16;

    @Autowired
    private MockMvc mvc;

    @Autowired
    private TestUsers users;

    @Autowired
    private MutableClock clock;

    @Autowired
    private CredentialService credentials;

    @TestConfiguration
    static class TestClock {

        @Bean
        MutableClock testClock() {
            return new MutableClock(Instant.parse("2026-12-18T10:00:00Z"));
        }
    }

    @Test // Q-SEC-4, W01.2: five failures lock for five minutes, also against the correct password
    void fiveFailures_lockTheSignInForFiveMinutes() throws Exception {
        CreatedUser user = users.createUser(false);
        for (int attempt = 1; attempt < 5; attempt++) {
            login(user.username(), WRONG).andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value(ErrorCodes.INVALID_CREDENTIALS));
        }

        login(user.username(), WRONG).andExpect(status().isTooManyRequests())
                .andExpect(header().string(HttpHeaders.RETRY_AFTER, "300"))
                .andExpect(jsonPath("$.code").value(ErrorCodes.LOGIN_LOCKED))
                .andExpect(jsonPath("$.detail").value(
                        "Too many failed sign-in attempts. Sign-in is locked for a few minutes."));
        clock.advance(Duration.ofSeconds(119).plusMillis(500));
        login(user.username(), TestUsers.PASSWORD).andExpect(status().isTooManyRequests())
                .andExpect(header().string(HttpHeaders.RETRY_AFTER, "181"));
        login(user.username(), WRONG).andExpect(status().isTooManyRequests());

        clock.advance(Duration.ofSeconds(180));
        login(user.username(), TestUsers.PASSWORD).andExpect(status().isTooManyRequests())
                .andExpect(header().string(HttpHeaders.RETRY_AFTER, "1"));
        clock.advance(Duration.ofMillis(500));
        login(user.username(), TestUsers.PASSWORD).andExpect(status().isOk());
    }

    @Test // Q-SEC-4: only consecutive failures count; a success resets the count
    void success_resetsTheCount() throws Exception {
        CreatedUser user = users.createUser(false);
        for (int attempt = 1; attempt < 5; attempt++) {
            login(user.username(), WRONG).andExpect(status().isUnauthorized());
        }
        login(user.username(), TestUsers.PASSWORD).andExpect(status().isOk());

        for (int attempt = 1; attempt < 5; attempt++) {
            login(user.username(), WRONG).andExpect(status().isUnauthorized());
        }
        login(user.username(), TestUsers.PASSWORD).andExpect(status().isOk());
    }

    @Test // Q-SEC-4: after a lock the user has five attempts again
    void afterTheLock_fiveAttemptsAgain() throws Exception {
        CreatedUser user = users.createUser(false);
        for (int attempt = 1; attempt <= 5; attempt++) {
            login(user.username(), WRONG);
        }
        clock.advance(Duration.ofMinutes(5));

        for (int attempt = 1; attempt < 5; attempt++) {
            login(user.username(), WRONG).andExpect(status().isUnauthorized());
        }
        login(user.username(), WRONG).andExpect(status().isTooManyRequests());
    }

    @Test // W01.2: an unknown user name behaves exactly like an existing one (no user enumeration)
    void unknownAndKnownNames_areIndistinguishable() throws Exception {
        CreatedUser user = users.createUser(false);
        String unknown = "nobody-" + user.username().substring(5);

        assertThat(attemptSequence(unknown)).isEqualTo(attemptSequence(user.username()));
    }

    /** Six wrong attempts, a pause shorter than the lock, one after the lock and five after a long pause. */
    private List<String> attemptSequence(String username) throws Exception {
        List<String> observed = new java.util.ArrayList<>();
        for (int attempt = 1; attempt <= 6; attempt++) {
            observed.add(observe(login(username, WRONG)));
        }
        clock.advance(Duration.ofSeconds(100));
        observed.add(observe(login(username, WRONG)));
        clock.advance(LoginState.LOCK_DURATION);
        for (int attempt = 1; attempt <= 3; attempt++) {
            observed.add(observe(login(username, WRONG)));
        }
        clock.advance(LoginState.LOCK_DURATION);
        for (int attempt = 1; attempt <= 5; attempt++) {
            observed.add(observe(login(username, WRONG)));
        }
        clock.advance(LoginState.LOCK_DURATION);
        return observed;
    }

    private static String observe(ResultActions result) {
        var response = result.andReturn().getResponse();
        try {
            return response.getStatus() + " " + response.getHeader(HttpHeaders.RETRY_AFTER) + " "
                    + response.getContentAsString();
        } catch (java.io.UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }

    @Test // Q-SEC-4: parallel wrong password changes (more than the connection pool) are counted, nothing stalls
    void parallelWrongPasswordChanges_areCountedWithoutStall() throws Exception {
        CreatedUser user = users.createUser(false);
        TestSession session = users.login(user.username(), TestUsers.PASSWORD, false);
        CountDownLatch start = new CountDownLatch(1);
        Callable<Integer> attempt = () -> {
            start.await();
            return changePassword(session, WRONG).andReturn().getResponse().getStatus();
        };

        List<Integer> statuses;
        try (ExecutorService executor = Executors.newFixedThreadPool(PARALLEL_PASSWORD_CHANGES)) {
            List<Future<Integer>> futures = IntStream.range(0, PARALLEL_PASSWORD_CHANGES)
                    .mapToObj(index -> executor.submit(attempt)).toList();
            start.countDown();
            statuses = futures.stream().map(LockoutIT::outcome).toList();
        }

        assertThat(statuses).filteredOn(status -> status == 400).hasSize(4);
        assertThat(statuses).filteredOn(status -> status == 429).hasSize(PARALLEL_PASSWORD_CHANGES - 4);
    }

    @Test // Q-SEC-4: a wrong current password in the password change counts towards the lock
    void wrongCurrentPassword_countsTowardsTheLock() throws Exception {
        CreatedUser user = users.createUser(false);
        TestSession session = users.login(user.username(), TestUsers.PASSWORD, false);
        for (int attempt = 1; attempt < 5; attempt++) {
            changePassword(session, WRONG).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_WRONG_PASSWORD));
        }

        changePassword(session, WRONG).andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value(ErrorCodes.LOGIN_LOCKED));
        changePassword(session, TestUsers.PASSWORD).andExpect(status().isTooManyRequests());
        login(user.username(), TestUsers.PASSWORD).andExpect(status().isTooManyRequests());
    }

    @Test // Q-SEC-4: parallel wrong attempts are counted one by one: exactly four are answered before the lock
    void parallelFailures_loseNoCount() throws Exception {
        CreatedUser user = users.createUser(false);
        CountDownLatch start = new CountDownLatch(1);
        Callable<String> attempt = () -> {
            start.await();
            try {
                credentials.authenticate(user.username(), WRONG);
                return "SIGNED_IN";
            } catch (InvalidCredentialsException e) {
                return e.getCode();
            } catch (LoginLockedException e) {
                return e.getCode();
            }
        };

        List<String> outcomes;
        try (ExecutorService executor = Executors.newFixedThreadPool(PARALLEL_ATTEMPTS)) {
            List<Future<String>> futures = IntStream.range(0, PARALLEL_ATTEMPTS)
                    .mapToObj(index -> executor.submit(attempt)).toList();
            start.countDown();
            outcomes = futures.stream().map(LockoutIT::outcome).toList();
        }

        assertThat(outcomes).filteredOn(ErrorCodes.INVALID_CREDENTIALS::equals).hasSize(4);
        assertThat(outcomes).filteredOn(ErrorCodes.LOGIN_LOCKED::equals).hasSize(PARALLEL_ATTEMPTS - 4);
        login(user.username(), TestUsers.PASSWORD).andExpect(status().isTooManyRequests());
    }

    private static <T> T outcome(Future<T> future) {
        try {
            return future.get();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private ResultActions login(String username, String password) throws Exception {
        return mvc.perform(post(LOGIN).with(users.anonymous()).contentType(MediaType.APPLICATION_JSON)
                .content(users.loginBody(username, password, false)));
    }

    private ResultActions changePassword(TestSession session, String current) throws Exception {
        return mvc.perform(put("/api/v1/me/password").with(session).contentType(MediaType.APPLICATION_JSON)
                .content("{\"currentPassword\":\"" + current + "\",\"newPassword\":\"another-password\"}"));
    }
}
