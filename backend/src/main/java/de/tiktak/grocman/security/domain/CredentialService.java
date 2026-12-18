package de.tiktak.grocman.security.domain;

import de.tiktak.grocman.security.persistence.LoginStateRepository;
import de.tiktak.grocman.security.persistence.UserAccountRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Checks user name and password with lock-out (Q-SEC-4, W01.2): the one place for it, used by the web sign-in, the
 * password change and the token sign-in of the app.
 *
 * <ul>
 *   <li>Unknown user, wrong password, inactive user and user without password all end in the same
 *       {@link InvalidCredentialsException}; every path computes one password hash, so the response time does not
 *       tell them apart.</li>
 *   <li>{@value LoginState#MAX_FAILED_ATTEMPTS} failures (each within {@link LoginState#LOCK_DURATION} of the
 *       previous one) lock the sign-in for {@link LoginState#LOCK_DURATION}: {@link LoginLockedException}, also for a
 *       correct password during the lock. A success resets the count. Unknown user names are counted and locked the
 *       same way ({@link UnknownUsernameLockout}), so the answers never reveal whether a name exists.</li>
 *   <li>Accepted risk: whoever knows a user name can keep that user from signing in by repeated wrong attempts;
 *       sessions already open are not affected.</li>
 *   <li>Must be called outside a transaction ({@link IllegalStateException} otherwise): attempts are recorded in
 *       transactions of their own that commit even when the caller fails, and an outer transaction would hold a
 *       second database connection meanwhile.</li>
 * </ul>
 */
@Service
public class CredentialService {

    /** Hashed once at start-up; checked against when there is no real hash, to spend the same time. */
    private static final String TIMING_PASSWORD = "timing-equaliser";

    private final UserAccountRepository users;
    private final LoginStateRepository states;
    private final LoginAttemptRecorder recorder;
    private final UnknownUsernameLockout unknownNames;
    private final PasswordEncoder encoder;
    private final Clock clock;
    private final String timingHash;

    CredentialService(UserAccountRepository users, LoginStateRepository states, LoginAttemptRecorder recorder,
            UnknownUsernameLockout unknownNames, PasswordEncoder encoder, Clock clock) {
        this.users = users;
        this.states = states;
        this.recorder = recorder;
        this.unknownNames = unknownNames;
        this.encoder = encoder;
        this.clock = clock;
        this.timingHash = encoder.encode(TIMING_PASSWORD);
    }

    /**
     * Signs a user in.
     *
     * @return the id of the user
     * @throws InvalidCredentialsException 401 for any wrong input
     * @throws LoginLockedException 429 while the sign-in is locked (also when this attempt locked it)
     */
    public long authenticate(String username, String password) {
        requireNoTransaction();
        String normalizedName = Usernames.normalize(username);
        Optional<UserAccount> user = Usernames.isValidKey(normalizedName)
                ? users.findByNormalizedUsername(normalizedName)
                : Optional.empty(); // cannot be a user: never handed to a collation
        if (user.isEmpty()) {
            throw rejectUnknown(normalizedName, password);
        }
        check(user.get(), password, true);
        return user.get().getId();
    }

    /**
     * Checks the password of a signed-in user (password change); failures count towards the lock like sign-ins.
     *
     * @throws InvalidCredentialsException when the password is wrong
     * @throws LoginLockedException while the sign-in is locked
     */
    public void verifyPassword(long userId, String password) {
        verifyPassword(users.findById(userId).orElseThrow(InvalidCredentialsException::new), password);
    }

    /**
     * Checks the password against exactly this state of the user, so that the caller can save a change with the
     * version that was checked (a concurrent change then fails with an optimistic lock, 409).
     */
    void verifyPassword(UserAccount user, String password) {
        requireNoTransaction();
        check(user, password, false);
    }

    /** Same steps and answers as for an existing user with a wrong password. */
    private RuntimeException rejectUnknown(String normalizedName, String password) {
        Duration remaining = unknownNames.remainingLock(normalizedName, clock.instant());
        if (!remaining.isZero()) {
            return new LoginLockedException(remaining);
        }
        spendHashingTime(password);
        Duration lock = unknownNames.recordFailure(normalizedName, clock.instant());
        return lock.isZero() ? new InvalidCredentialsException() : new LoginLockedException(lock);
    }

    private void check(UserAccount user, String password, boolean signIn) {
        LoginState state = loginState(user.getId());
        Instant now = clock.instant();
        if (state.isLocked(now)) {
            throw new LoginLockedException(state.remainingLock(now));
        }
        if (!passwordMatches(user, password) || !user.isActive()) {
            Duration lock = recorder.recordFailure(user.getId());
            throw lock.isZero() ? new InvalidCredentialsException() : new LoginLockedException(lock);
        }
        Duration lock = recorder.recordSuccess(user.getId(), signIn, signIn ? upgradedHash(user, password) : null);
        if (!lock.isZero()) {
            throw new LoginLockedException(lock);
        }
    }

    /** The login state, created on demand (also when two requests create it at the same time). */
    private LoginState loginState(long userId) {
        return states.findByUserAccountId(userId).orElseGet(() -> {
            try {
                return states.saveAndFlush(new LoginState(userId));
            } catch (DataIntegrityViolationException createdConcurrently) {
                return states.findByUserAccountId(userId).orElseThrow(() -> createdConcurrently);
            }
        });
    }

    private static void requireNoTransaction() {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("CredentialService must be called outside a transaction");
        }
    }

    private boolean passwordMatches(UserAccount user, String password) {
        Optional<String> hash = user.getPasswordHash();
        if (hash.isEmpty() || !PasswordPolicy.fitsHashInput(password)) {
            spendHashingTime(password);
            return false;
        }
        return encoder.matches(password, hash.get());
    }

    private void spendHashingTime(String password) {
        encoder.matches(PasswordPolicy.fitsHashInput(password) ? password : TIMING_PASSWORD, timingHash);
    }

    private @Nullable String upgradedHash(UserAccount user, String password) {
        return user.getPasswordHash().filter(encoder::upgradeEncoding).map(hash -> encoder.encode(password))
                .orElse(null);
    }
}
