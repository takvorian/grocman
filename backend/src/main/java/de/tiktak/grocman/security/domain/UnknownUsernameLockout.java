package de.tiktak.grocman.security.domain;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * Failed sign-ins with user names that do not exist (W01.2): counted and locked by exactly the rules of
 * {@link LoginState}, so that the answers do not reveal whether a name exists. Thread-safe.
 *
 * <p>Memory is bounded: at most {@value #MAX_ENTRIES} names, the one whose last counted failure is oldest dropped
 * first; a name whose key cannot belong to a user ({@link Usernames#isValidKey}) is held as a fixed-size SHA-256
 * digest, every other key has at most {@code UniqueNames.KEY_MAX_LENGTH} characters. Entries are kept in the order of
 * their last counted failure, and an entry expires {@link LoginState#LOCK_DURATION} after it, so expired entries are
 * removed from the oldest end only, without scanning the rest.
 *
 * <p>Known limits (accepted; the lock-out of existing users is in the database and not affected):
 * <ul>
 *   <li>Flooding with about {@value #MAX_ENTRIES} distinct unknown names within {@link LoginState#LOCK_DURATION}
 *       evicts older entries and so resets their counts and locks.</li>
 *   <li>Kept in memory only: after a restart the counts and locks of unknown names are gone, while those of existing
 *       users remain; a restart therefore tells which locked names exist.</li>
 * </ul>
 */
@Component
class UnknownUsernameLockout {

    /** Most user names tracked at the same time. */
    static final int MAX_ENTRIES = 10_000;
    /** Prefix of digested keys; never part of a valid user-name key. */
    private static final String DIGEST_PREFIX = "#";
    private static final String DIGEST_ALGORITHM = "SHA-256";

    private final int maxEntries;
    private final LinkedHashMap<String, LoginState> states = new LinkedHashMap<>();

    UnknownUsernameLockout() {
        this(MAX_ENTRIES);
    }

    UnknownUsernameLockout(int maxEntries) {
        this.maxEntries = maxEntries;
    }

    /** Time left of the lock of {@code normalizedName}; zero when not locked. */
    synchronized Duration remainingLock(String normalizedName, Instant now) {
        forgetExpired(now);
        LoginState state = states.get(trackingKey(normalizedName));
        return state == null ? Duration.ZERO : state.remainingLock(now);
    }

    /** Like {@code LoginAttemptRecorder.recordFailure}: the remaining lock after this attempt. */
    synchronized Duration recordFailure(String normalizedName, Instant now) {
        forgetExpired(now);
        String key = trackingKey(normalizedName);
        LoginState state = states.computeIfAbsent(key, name -> new LoginState());
        if (!state.isLocked(now)) {
            state.recordFailure(now);
            states.remove(key); // to the young end: the order of the last counted failure
            states.put(key, state);
            if (states.size() > maxEntries) {
                states.pollFirstEntry();
            }
        }
        return state.remainingLock(now);
    }

    synchronized int size() {
        return states.size();
    }

    /** The key under which a name is tracked: the name key itself, or a digest when it cannot be a user's key. */
    static String trackingKey(String normalizedName) {
        if (Usernames.isValidKey(normalizedName)) {
            return normalizedName;
        }
        try {
            byte[] digest = MessageDigest.getInstance(DIGEST_ALGORITHM)
                    .digest(normalizedName.getBytes(StandardCharsets.UTF_8));
            return DIGEST_PREFIX + HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException missing) {
            throw new IllegalStateException(DIGEST_ALGORITHM + " is required by every Java platform", missing);
        }
    }

    private void forgetExpired(Instant now) {
        Iterator<Map.Entry<String, LoginState>> oldestFirst = states.entrySet().iterator();
        while (oldestFirst.hasNext() && oldestFirst.next().getValue().isForgettable(now)) {
            oldestFirst.remove();
        }
    }
}
