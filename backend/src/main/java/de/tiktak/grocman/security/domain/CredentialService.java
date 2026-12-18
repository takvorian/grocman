package de.tiktak.grocman.security.domain;

import de.tiktak.grocman.security.persistence.LoginStateRepository;
import de.tiktak.grocman.security.persistence.UserAccountRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

/**
 * Checks user name and password with lock-out (Q-SEC-4, W01.2): the one place for it, used by the web sign-in, the
 * password change and the token sign-in of the app.
 *
 * <ul>
 *   <li>Unknown user, wrong password, inactive user and user without password all end in the same
 *       {@link InvalidCredentialsException}; every path computes one password hash, so the response time does not
 *       tell them apart.</li>
 *   <li>{@value LoginState#MAX_FAILED_ATTEMPTS} consecutive failures lock the user's sign-in for
 *       {@link LoginState#LOCK_DURATION}: {@link LoginLockedException}, also for a correct password during the
 *       lock. A success resets the count.</li>
 * </ul>
 */
@Service
public class CredentialService {

    /** Hashed once at start-up; checked against when there is no real hash, to spend the same time. */
    private static final String TIMING_PASSWORD = "timing-equaliser";

    private final UserAccountRepository users;
    private final LoginStateRepository states;
    private final LoginAttemptRecorder recorder;
    private final PasswordEncoder encoder;
    private final Clock clock;
    private final String timingHash;

    CredentialService(UserAccountRepository users, LoginStateRepository states, LoginAttemptRecorder recorder,
            PasswordEncoder encoder, Clock clock) {
        this.users = users;
        this.states = states;
        this.recorder = recorder;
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
        Optional<UserAccount> user = users.findByNormalizedUsername(Usernames.normalize(username));
        if (user.isEmpty()) {
            spendHashingTime(password);
            throw new InvalidCredentialsException();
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
        check(users.findById(userId).orElseThrow(InvalidCredentialsException::new), password, false);
    }

    private void check(UserAccount user, String password, boolean signIn) {
        LoginState state = states.findByUserAccountId(user.getId())
                .orElseThrow(() -> new IllegalStateException("User " + user.getId() + " has no login state"));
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
