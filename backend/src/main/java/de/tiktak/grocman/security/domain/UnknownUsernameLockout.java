package de.tiktak.grocman.security.domain;

import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * Failed sign-ins with user names that do not exist (W01.2): counted and locked by exactly the rules of
 * {@link LoginState}, so that the answers do not reveal whether a name exists. Kept in memory only: at most
 * {@value #MAX_ENTRIES} names (the least recently used is dropped first); a name is forgotten once neither a lock nor
 * a counted failure is left. Thread-safe.
 */
@Component
class UnknownUsernameLockout {

    /** Most user names tracked at the same time. */
    static final int MAX_ENTRIES = 10_000;

    private final Map<String, LoginState> states;

    UnknownUsernameLockout() {
        this(MAX_ENTRIES);
    }

    UnknownUsernameLockout(int maxEntries) {
        this.states = new LinkedHashMap<>(16, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<String, LoginState> eldest) {
                return size() > maxEntries;
            }
        };
    }

    /** Time left of the lock of {@code normalizedName}; zero when not locked. */
    synchronized Duration remainingLock(String normalizedName, Instant now) {
        forgetExpired(now);
        LoginState state = states.get(normalizedName);
        return state == null ? Duration.ZERO : state.remainingLock(now);
    }

    /** Like {@code LoginAttemptRecorder.recordFailure}: the remaining lock after this attempt. */
    synchronized Duration recordFailure(String normalizedName, Instant now) {
        forgetExpired(now);
        LoginState state = states.computeIfAbsent(normalizedName, name -> new LoginState());
        if (!state.isLocked(now)) {
            state.recordFailure(now);
        }
        return state.remainingLock(now);
    }

    synchronized int size() {
        return states.size();
    }

    private void forgetExpired(Instant now) {
        states.values().removeIf(state -> state.isForgettable(now));
    }
}
