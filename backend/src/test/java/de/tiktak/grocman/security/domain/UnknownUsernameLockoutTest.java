package de.tiktak.grocman.security.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

/** W01.2: unknown user names are locked like existing ones; the memory stays bounded. */
class UnknownUsernameLockoutTest {

    private static final Instant NOW = Instant.parse("2026-12-18T10:00:00Z");

    @Test
    void fiveFailures_lockForFiveMinutes() {
        UnknownUsernameLockout lockout = new UnknownUsernameLockout();
        for (int attempt = 1; attempt < LoginState.MAX_FAILED_ATTEMPTS; attempt++) {
            assertThat(lockout.recordFailure("nobody", NOW)).isZero();
        }

        assertThat(lockout.recordFailure("nobody", NOW)).isEqualTo(LoginState.LOCK_DURATION);
        assertThat(lockout.remainingLock("nobody", NOW.plusSeconds(60))).isEqualTo(Duration.ofMinutes(4));
        assertThat(lockout.recordFailure("nobody", NOW.plusSeconds(60))).isEqualTo(Duration.ofMinutes(4));
        assertThat(lockout.remainingLock("somebody-else", NOW)).isZero();
    }

    @Test
    void expiredEntries_areForgotten() {
        UnknownUsernameLockout lockout = new UnknownUsernameLockout();
        lockout.recordFailure("a", NOW);
        lockout.recordFailure("b", NOW.plusSeconds(200));

        assertThat(lockout.remainingLock("x", NOW.plus(LoginState.LOCK_DURATION))).isZero();
        assertThat(lockout.size()).isEqualTo(1);
    }

    @Test
    void theLeastRecentlyUsedName_isDroppedWhenFull() {
        UnknownUsernameLockout lockout = new UnknownUsernameLockout(2);
        lockout.recordFailure("a", NOW);
        lockout.recordFailure("b", NOW);
        lockout.recordFailure("a", NOW);

        lockout.recordFailure("c", NOW);

        assertThat(lockout.size()).isEqualTo(2);
        for (int attempt = 1; attempt < LoginState.MAX_FAILED_ATTEMPTS - 2; attempt++) {
            lockout.recordFailure("a", NOW);
        }
        assertThat(lockout.recordFailure("a", NOW)).as("a kept its two earlier failures").isPositive();
    }

    @Test // keys that cannot be a user's are held as a fixed-size digest, so an entry stays small
    void invalidKeys_areDigested() {
        String huge = "{fdfa}".repeat(1_000);
        assertThat(UnknownUsernameLockout.trackingKey(huge)).hasSize(65).startsWith("#")
                .isEqualTo(UnknownUsernameLockout.trackingKey(huge))
                .isNotEqualTo(UnknownUsernameLockout.trackingKey(huge + "x"));
        assertThat(UnknownUsernameLockout.trackingKey("nobody")).isEqualTo("nobody");

        UnknownUsernameLockout lockout = new UnknownUsernameLockout();
        for (int attempt = 1; attempt < LoginState.MAX_FAILED_ATTEMPTS; attempt++) {
            lockout.recordFailure(huge, NOW);
        }
        assertThat(lockout.recordFailure(huge, NOW)).isEqualTo(LoginState.LOCK_DURATION);
    }

    @Test // expiry removes from the oldest end: a younger failure keeps its entry, an older one is gone
    void expiry_followsTheOrderOfTheLastFailure() {
        UnknownUsernameLockout lockout = new UnknownUsernameLockout();
        lockout.recordFailure("a", NOW);
        lockout.recordFailure("b", NOW.plusSeconds(100));
        lockout.recordFailure("a", NOW.plusSeconds(200)); // a is now the youngest

        assertThat(lockout.remainingLock("x", NOW.plusSeconds(100).plus(LoginState.LOCK_DURATION))).isZero();
        assertThat(lockout.size()).as("only b expired").isEqualTo(1);
        assertThat(lockout.remainingLock("x", NOW.plusSeconds(200).plus(LoginState.LOCK_DURATION))).isZero();
        assertThat(lockout.size()).isZero();
    }
}
