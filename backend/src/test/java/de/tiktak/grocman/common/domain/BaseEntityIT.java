package de.tiktak.grocman.common.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.MutableClock;
import de.tiktak.grocman.testsupport.TestItem;
import de.tiktak.grocman.testsupport.TestItemRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.orm.ObjectOptimisticLockingFailureException;

/**
 * Base entity on every database (Q-QA-4): sequence ids, audit columns (Q-SEC-10), optimistic locking (Q-NF-2) and
 * the column types of the table conventions (DECIMAL(15,4), DATE, DATETIME(6) for Instant).
 * Also proves that the default {@link Clock} and {@link CurrentUserProvider} beans can be replaced.
 */
@IntegrationTest
class BaseEntityIT {

    private static final Instant START = Instant.parse("2026-12-18T09:00:00.123456Z");
    private static final AtomicReference<Long> CURRENT_USER = new AtomicReference<>();

    @Autowired
    private TestItemRepository repository;

    @Autowired
    private MutableClock clock;

    @TestConfiguration
    static class ReplacedDefaults {

        @Bean
        MutableClock testClock() {
            return new MutableClock(START);
        }

        @Bean
        CurrentUserProvider testUserProvider() {
            return () -> Optional.ofNullable(CURRENT_USER.get());
        }
    }

    @Test
    void ids_comeFromTheTableSequence() {
        TestItem first = repository.saveAndFlush(newItem());
        TestItem second = repository.saveAndFlush(newItem());

        assertThat(first.getId()).isPositive();
        assertThat(second.getId()).isNotEqualTo(first.getId());
        assertThat(first.getVersion()).isZero();
    }

    @Test
    void auditColumns_areFilledOnInsertAndUpdate() { // Q-SEC-10
        CURRENT_USER.set(7L);
        TestItem item = repository.saveAndFlush(newItem());
        Instant created = clock.instant();

        clock.advance(Duration.ofMinutes(5));
        CURRENT_USER.set(null);
        TestItem loaded = repository.findById(item.getId()).orElseThrow();
        loaded.setName("renamed-" + UUID.randomUUID());
        repository.saveAndFlush(loaded);

        TestItem updated = repository.findById(item.getId()).orElseThrow();
        assertThat(updated.getCreatedAt()).isEqualTo(created);
        assertThat(updated.getCreatedBy()).isEqualTo(7L);
        assertThat(updated.getUpdatedAt()).isEqualTo(created.plus(Duration.ofMinutes(5)));
        assertThat(updated.getUpdatedBy()).isNull();
        assertThat(updated.getVersion()).isEqualTo(1L);
    }

    @Test
    void concurrentUpdate_failsWithOptimisticLock() { // Q-NF-2
        TestItem item = repository.saveAndFlush(newItem());
        TestItem firstCopy = repository.findById(item.getId()).orElseThrow();
        TestItem secondCopy = repository.findById(item.getId()).orElseThrow();

        firstCopy.setName("first-" + UUID.randomUUID());
        repository.saveAndFlush(firstCopy);
        secondCopy.setName("second-" + UUID.randomUUID());

        assertThatThrownBy(() -> repository.saveAndFlush(secondCopy))
                .isInstanceOf(ObjectOptimisticLockingFailureException.class);
    }

    @Test
    void valueTypes_surviveTheRoundTrip() { // FM conventions: DECIMAL(15,4), dates, instants in UTC
        BigDecimal amount = new BigDecimal("99999999999.9999");
        LocalDate dstChange = LocalDate.of(2026, 3, 29);
        Instant instant = Instant.parse("2026-10-25T01:30:45.654321Z");
        TestItem item = repository.saveAndFlush(new TestItem(uniqueName(), amount, dstChange, instant));

        TestItem loaded = repository.findById(item.getId()).orElseThrow();
        assertThat(loaded).isNotSameAs(item);
        assertThat(loaded.getAmount()).isEqualByComparingTo(amount);
        assertThat(loaded.getAmount().scale()).isEqualTo(4);
        assertThat(loaded.getBestBefore()).isEqualTo(dstChange);
        assertThat(loaded.getHappenedAt()).isEqualTo(instant);
        assertThat(loaded.getCreatedAt()).isEqualTo(clock.instant());
    }

    private static TestItem newItem() {
        return new TestItem(uniqueName(), BigDecimal.ONE, null, null);
    }

    private static String uniqueName() {
        return "entity-" + UUID.randomUUID();
    }
}
