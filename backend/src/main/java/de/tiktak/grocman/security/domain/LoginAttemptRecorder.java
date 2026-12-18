package de.tiktak.grocman.security.domain;

import de.tiktak.grocman.security.persistence.LoginStateRepository;
import de.tiktak.grocman.security.persistence.UserAccountRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Records the outcome of a password check in {@link LoginState} (Q-SEC-4). Each call runs in a transaction of its own
 * that commits even when the caller then fails, and locks the row, so that concurrent attempts are counted one after
 * the other and no increment is lost. Used only by {@link CredentialService}, which runs outside any transaction, so
 * that no request holds a second connection while waiting for this one.
 */
@Service
class LoginAttemptRecorder {

    private static final Logger LOG = LoggerFactory.getLogger(LoginAttemptRecorder.class);

    private final LoginStateRepository states;
    private final UserAccountRepository users;
    private final Clock clock;

    LoginAttemptRecorder(LoginStateRepository states, UserAccountRepository users, Clock clock) {
        this.states = states;
        this.users = users;
        this.clock = clock;
    }

    /**
     * Counts a failed attempt unless the sign-in is locked already.
     *
     * @return the remaining lock, {@link Duration#ZERO} when the sign-in is not locked after this attempt
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Duration recordFailure(long userId) {
        LoginState state = lockedState(userId);
        Instant now = clock.instant();
        if (!state.isLocked(now)) {
            state.recordFailure(now);
            if (state.isLocked(now)) {
                LOG.info("Sign-in of user {} locked for {} after {} failed attempts", userId,
                        LoginState.LOCK_DURATION, LoginState.MAX_FAILED_ATTEMPTS);
            }
        }
        return state.remainingLock(now);
    }

    /**
     * Records a correct password unless the sign-in has been locked meanwhile by concurrent failures.
     *
     * @param signIn whether this is a sign-in (sets the last sign-in) or only a check of the current password
     * @param upgradedHash new hash of the password when its stored hash uses an outdated format, else {@code null}
     * @return the remaining lock; {@link Duration#ZERO} when the attempt counts as success
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Duration recordSuccess(long userId, boolean signIn, @Nullable String upgradedHash) {
        LoginState state = lockedState(userId);
        Instant now = clock.instant();
        if (state.isLocked(now)) {
            return state.remainingLock(now);
        }
        state.recordSuccess(now, signIn);
        if (upgradedHash != null) {
            users.findById(userId).ifPresent(user -> user.upgradePasswordHash(upgradedHash));
        }
        return Duration.ZERO;
    }

    private LoginState lockedState(long userId) {
        return states.findForUpdateByUserAccountId(userId)
                .orElseThrow(() -> new IllegalStateException("User " + userId + " has no login state"));
    }
}
