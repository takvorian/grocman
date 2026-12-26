package de.tiktak.grocman.barcode.domain;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/**
 * Keeps the requests to a family of services below its limit and leaves it alone after it said "too much" (FM-BC-3,
 * D34 (c)). In memory: after a restart the count starts anew.
 */
@Component
public class RequestBudget {

    private static final Duration WINDOW = Duration.ofMinutes(1);

    private final Clock clock;
    private final Map<String, Usage> families = new ConcurrentHashMap<>();

    RequestBudget(Clock clock) {
        this.clock = clock;
    }

    /**
     * Takes one request from the budget of the family.
     *
     * @param perMinute the limit; 0 for none
     * @return {@code false}: do not ask now
     */
    boolean take(String family, int perMinute) {
        return families.computeIfAbsent(family, name -> new Usage()).take(clock.instant(), perMinute);
    }

    /** No request to the family for this long. */
    void pause(String family, Duration duration) {
        families.computeIfAbsent(family, name -> new Usage()).pauseUntil(clock.instant().plus(duration));
    }

    private static final class Usage {

        private final Deque<Instant> requests = new ArrayDeque<>();
        private Instant pausedUntil = Instant.MIN;

        synchronized boolean take(Instant now, int perMinute) {
            if (now.isBefore(pausedUntil)) {
                return false;
            }
            Instant start = now.minus(WINDOW);
            while (!requests.isEmpty() && !requests.getFirst().isAfter(start)) {
                requests.removeFirst();
            }
            if (perMinute > 0 && requests.size() >= perMinute) {
                return false;
            }
            requests.addLast(now);
            return true;
        }

        synchronized void pauseUntil(Instant end) {
            pausedUntil = end;
        }
    }
}
