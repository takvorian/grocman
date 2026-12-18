package de.tiktak.grocman.security.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

/** Q-SEC-4: counting failures, lock and reset. */
class LoginStateTest {

    private static final Instant NOW = Instant.parse("2026-12-18T10:00:00Z");

    @Test
    void fifthFailure_locksForFiveMinutesAndRestartsTheCount() {
        LoginState state = new LoginState(7L);
        for (int attempt = 1; attempt < LoginState.MAX_FAILED_ATTEMPTS; attempt++) {
            state.recordFailure(NOW);
        }
        assertThat(state.isLocked(NOW)).isFalse();
        assertThat(state.getFailedAttempts()).isEqualTo(4);
        assertThat(state.remainingLock(NOW)).isZero();

        state.recordFailure(NOW);

        assertThat(state.isLocked(NOW)).isTrue();
        assertThat(state.getFailedAttempts()).isZero();
        assertThat(state.remainingLock(NOW.plusSeconds(60))).isEqualTo(Duration.ofMinutes(4));
        assertThat(state.isLocked(NOW.plus(LoginState.LOCK_DURATION))).isFalse();
        assertThat(state.getUserAccountId()).isEqualTo(7L);
    }

    @Test
    void success_resetsCountAndLockAndRecordsTheSignIn() {
        LoginState state = new LoginState(7L);
        state.recordFailure(NOW);

        state.recordSuccess(NOW, false);
        assertThat(state.getFailedAttempts()).isZero();
        assertThat(state.getLastLoginAt()).isEmpty();

        state.recordSuccess(NOW.plusSeconds(1), true);
        assertThat(state.getLastLoginAt()).contains(NOW.plusSeconds(1));
        assertThat(state.isLocked(NOW)).isFalse();
    }

    @Test // failures more than the lock duration apart are not added up
    void oldFailures_areForgotten() {
        LoginState state = new LoginState(7L);
        for (int attempt = 1; attempt < LoginState.MAX_FAILED_ATTEMPTS; attempt++) {
            state.recordFailure(NOW);
        }
        assertThat(state.isForgettable(NOW)).isFalse();

        state.recordFailure(NOW.plus(LoginState.LOCK_DURATION));

        assertThat(state.getFailedAttempts()).isEqualTo(1);
        assertThat(state.isLocked(NOW.plus(LoginState.LOCK_DURATION))).isFalse();
        assertThat(state.isForgettable(NOW.plus(LoginState.LOCK_DURATION.multipliedBy(2)))).isTrue();
    }
}
