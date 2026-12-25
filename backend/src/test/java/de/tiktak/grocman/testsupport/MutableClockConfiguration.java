package de.tiktak.grocman.testsupport;

import java.time.Instant;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

/**
 * Replaces the clock of the application by a {@link MutableClock}. Test classes that import it share one cached Spring
 * context, where a nested configuration would give each of them its own; every test sets the time it needs first.
 */
@TestConfiguration
public class MutableClockConfiguration {

    private static final Instant START = Instant.parse("2026-01-01T12:00:00Z");

    @Bean
    MutableClock testClock() {
        return new MutableClock(START);
    }
}
