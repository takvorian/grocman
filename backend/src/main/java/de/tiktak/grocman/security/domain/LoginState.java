package de.tiktak.grocman.security.domain;

import de.tiktak.grocman.common.domain.BaseEntity;
import de.tiktak.grocman.common.domain.TimePrecision;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

/**
 * Sign-in state of one user (Q-SEC-4): consecutive failed attempts, lock and last sign-in. A table of its own so that
 * sign-ins neither change the audit columns of the user nor conflict with an administrator editing the user.
 */
@Entity
public class LoginState extends BaseEntity {

    /** Q-SEC-4: this many consecutive failures lock the sign-in. */
    public static final int MAX_FAILED_ATTEMPTS = 5;
    /** Q-SEC-4: duration of the lock. */
    public static final Duration LOCK_DURATION = Duration.ofMinutes(5);

    @Column(nullable = false, unique = true)
    private Long userAccountId;

    @Column(nullable = false)
    private int failedAttempts;

    private Instant lockedUntil;

    private Instant lastLoginAt;

    protected LoginState() {
    }

    public LoginState(long userAccountId) {
        this.userAccountId = userAccountId;
    }

    public long getUserAccountId() {
        return userAccountId;
    }

    public int getFailedAttempts() {
        return failedAttempts;
    }

    public Optional<Instant> getLastLoginAt() {
        return Optional.ofNullable(lastLoginAt);
    }

    public boolean isLocked(Instant now) {
        return lockedUntil != null && now.isBefore(lockedUntil);
    }

    /** Time left until the lock ends; zero when not locked. */
    public Duration remainingLock(Instant now) {
        return isLocked(now) ? Duration.between(now, lockedUntil) : Duration.ZERO;
    }

    /**
     * Counts a failed attempt. The {@value #MAX_FAILED_ATTEMPTS}th consecutive one locks the sign-in for
     * {@link #LOCK_DURATION} and starts the count anew, so that after the lock again five attempts are possible.
     * Must not be called while locked: attempts during a lock are rejected without counting.
     */
    void recordFailure(Instant now) {
        failedAttempts++;
        if (failedAttempts >= MAX_FAILED_ATTEMPTS) {
            failedAttempts = 0;
            lockedUntil = TimePrecision.toStored(now.plus(LOCK_DURATION));
        }
    }

    /** A correct password: the count starts anew; {@code signIn} also records the time of the sign-in. */
    void recordSuccess(Instant now, boolean signIn) {
        failedAttempts = 0;
        lockedUntil = null;
        if (signIn) {
            lastLoginAt = TimePrecision.toStored(now);
        }
    }
}
