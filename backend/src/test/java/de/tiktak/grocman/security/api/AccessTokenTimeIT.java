package de.tiktak.grocman.security.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.security.domain.AccessToken;
import de.tiktak.grocman.security.domain.PairingService;
import de.tiktak.grocman.security.persistence.AccessTokenRepository;
import de.tiktak.grocman.security.persistence.PairingCodeRepository;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.MutableClock;
import de.tiktak.grocman.testsupport.TestSession;
import de.tiktak.grocman.testsupport.TestToken;
import de.tiktak.grocman.testsupport.TestUsers;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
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
import tools.jackson.databind.json.JsonMapper;

/**
 * Expiry and "last used" of personal access tokens (Q-SEC-3, A01.2) and the expiry of pairing codes (A01.1) with a test
 * clock, on every database.
 */
@IntegrationTest
class AccessTokenTimeIT {

    private static final String ME = "/api/v1/me";
    private static final int PARALLEL_REQUESTS = 20;

    @Autowired
    private MockMvc mvc;

    @Autowired
    private TestUsers users;

    @Autowired
    private MutableClock clock;

    @Autowired
    private JsonMapper json;

    @Autowired
    private AccessTokenRepository tokens;

    @Autowired
    private PairingCodeRepository pairingCodes;

    @TestConfiguration
    static class TestClock {

        @Bean
        MutableClock testClock() {
            return new MutableClock(Instant.parse("2026-12-18T10:00:00Z"));
        }
    }

    @Test // Q-SEC-3, A01.2: a token is rejected from its expiry on, with the same answer as an unknown token
    void expiredToken_isRejected() throws Exception {
        TestSession session = users.loginWithPermissions();
        Instant expiry = clock.instant().plus(Duration.ofHours(1));
        String token = json.readTree(mvc.perform(post("/api/v1/me/tokens").with(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Nightly\",\"expiresAt\":\"" + expiry + "\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString())
                .get("token").asString();

        clock.advance(Duration.ofHours(1).minusNanos(1_000));
        mvc.perform(get(ME).header(HttpHeaders.AUTHORIZATION, "Bearer " + token)).andExpect(status().isOk());
        clock.advance(Duration.ofNanos(1_000));
        mvc.perform(get(ME).header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(ErrorCodes.UNAUTHENTICATED))
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer error=\"invalid_token\""));
        mvc.perform(get("/api/v1/me/tokens").with(session)).andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].expiresAt").value(expiry.toString()));
    }

    @Test // Q-SEC-3: "last used" is recorded on the first use and then at most every five minutes
    void lastUse_isRecordedAtMostEveryFiveMinutes() throws Exception {
        TestToken token = users.tokenWithPermissions();
        assertThat(stored(token).getLastUsedAt()).isEmpty();

        mvc.perform(get(ME).with(token)).andExpect(status().isOk());
        Instant firstUse = clock.instant();
        long version = stored(token).getVersion();
        assertThat(stored(token).getLastUsedAt()).contains(firstUse);

        clock.advance(AccessToken.LAST_USE_INTERVAL.minusSeconds(1));
        mvc.perform(get(ME).with(token)).andExpect(status().isOk());
        assertThat(stored(token).getLastUsedAt()).contains(firstUse);
        assertThat(stored(token).getVersion()).isEqualTo(version);

        clock.advance(Duration.ofSeconds(1));
        mvc.perform(get(ME).with(token)).andExpect(status().isOk());
        assertThat(stored(token).getLastUsedAt()).contains(clock.instant());
        mvc.perform(get("/api/v1/me/tokens").with(token))
                .andExpect(jsonPath("$.content[0].lastUsedAt").value(clock.instant().toString()));
    }

    @Test // Q-SEC-3: parallel requests with one token all succeed; the use is recorded exactly once
    void parallelRequests_withOneToken_allSucceed() throws Exception {
        TestToken token = users.tokenWithPermissions();
        clock.advance(AccessToken.LAST_USE_INTERVAL);
        long version = stored(token).getVersion();
        CountDownLatch start = new CountDownLatch(1);
        Callable<Integer> request = () -> {
            start.await();
            return mvc.perform(get(ME).with(token)).andReturn().getResponse().getStatus();
        };

        List<Integer> statuses;
        try (ExecutorService executor = Executors.newFixedThreadPool(PARALLEL_REQUESTS)) {
            List<Future<Integer>> futures = IntStream.range(0, PARALLEL_REQUESTS)
                    .mapToObj(index -> executor.submit(request)).toList();
            start.countDown();
            statuses = futures.stream().map(AccessTokenTimeIT::outcome).toList();
        }

        assertThat(statuses).hasSize(PARALLEL_REQUESTS).containsOnly(200);
        assertThat(stored(token).getLastUsedAt()).contains(clock.instant());
        assertThat(stored(token).getVersion()).isEqualTo(version + 1);
    }

    @Test // A01.1: a pairing code is valid for five minutes; expired codes are removed when a code is created
    void pairingCode_expiresAfterFiveMinutes() throws Exception {
        TestSession early = users.loginWithPermissions();
        TestSession late = users.loginWithPermissions();
        String earlyCode = pairingCode(early);
        String lateCode = pairingCode(late);

        clock.advance(PairingService.VALIDITY.minusNanos(1_000));
        redeem(earlyCode).andExpect(status().isCreated());
        clock.advance(Duration.ofNanos(1_000));
        redeem(lateCode).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(ErrorCodes.PAIRING_CODE_INVALID));

        pairingCode(users.loginWithPermissions());
        assertThat(pairingCodes.findAll()).noneMatch(code -> code.getUserAccountId() == late.userId());
    }

    private String pairingCode(TestSession session) throws Exception {
        return json.readTree(mvc.perform(post("/api/v1/auth/pairing").with(session)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString()).get("code").asString();
    }

    private org.springframework.test.web.servlet.ResultActions redeem(String code) throws Exception {
        return mvc.perform(post("/api/v1/auth/pairing/redeem").contentType(MediaType.APPLICATION_JSON)
                .content("{\"code\":\"" + code + "\",\"deviceName\":\"Phone\"}"));
    }

    private AccessToken stored(TestToken token) {
        return tokens.findById(token.tokenId()).orElseThrow();
    }

    private static Integer outcome(Future<Integer> future) {
        try {
            return future.get();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(interrupted);
        } catch (ExecutionException failed) {
            throw new IllegalStateException(failed.getCause());
        }
    }
}
