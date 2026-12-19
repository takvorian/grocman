package de.tiktak.grocman.security.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

/** The access token entity (Q-SEC-3). */
class AccessTokenTest {

    /** A clock with nanoseconds, as on Linux. */
    private static final Clock NANO_CLOCK = Clock.fixed(Instant.parse("2026-12-19T10:15:30.123456789Z"),
            ZoneOffset.UTC);

    @Test // Q-SEC-3: "last used" is kept with the stored precision, so memory, database and response agree
    void recordUse_truncatesToMicroseconds() {
        AccessToken token = new AccessToken(1L, "Phone", AccessTokenSecrets.hash(AccessTokenSecrets.generate()), null);

        token.recordUse(NANO_CLOCK.instant());

        assertThat(token.getLastUsedAt()).contains(Instant.parse("2026-12-19T10:15:30.123456Z"));
        assertThat(token.isLastUseDue(NANO_CLOCK.instant())).isFalse();
    }
}
