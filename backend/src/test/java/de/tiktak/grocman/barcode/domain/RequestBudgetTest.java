package de.tiktak.grocman.barcode.domain;

import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.testsupport.MutableClock;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

/** FM-BC-3, D34 (c): the limits of the services are respected. */
class RequestBudgetTest {

    private final MutableClock clock = new MutableClock(Instant.parse("2026-12-23T10:00:00Z"));
    private final RequestBudget budget = new RequestBudget(clock);

    @Test
    void aFamily_hasItsRequestsPerMinute() {
        assertThat(budget.take("a", 2)).isTrue();
        clock.advance(Duration.ofSeconds(40));
        assertThat(budget.take("a", 2)).isTrue();
        assertThat(budget.take("a", 2)).isFalse();
        assertThat(budget.take("b", 2)).isTrue();

        clock.advance(Duration.ofSeconds(20)); // a minute after the first
        assertThat(budget.take("a", 2)).isTrue();
        assertThat(budget.take("a", 2)).isFalse();
    }

    @Test
    void withoutLimit_everyRequestIsAllowed() {
        for (int request = 0; request < 100; request++) {
            assertThat(budget.take("a", 0)).isTrue();
        }
    }

    @Test
    void aPausedFamily_isLeftAlone() {
        budget.pause("a", Duration.ofMinutes(5));

        clock.advance(Duration.ofSeconds(299));
        assertThat(budget.take("a", 0)).isFalse();
        clock.advance(Duration.ofSeconds(1));
        assertThat(budget.take("a", 0)).isTrue();
    }
}
