package de.tiktak.grocman.common.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.MutableClock;
import de.tiktak.grocman.testsupport.TestItem;
import de.tiktak.grocman.testsupport.TestItemRepository;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Optional;
import java.util.TimeZone;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Base entity on every database (Q-QA-4): sequence ids, audit columns (Q-SEC-10), optimistic locking (Q-NF-2) and
 * the column types of the table conventions (DECIMAL(15,4), DATE, DATETIME(6) for Instant).
 * Also proves that the default {@link Clock} and {@link CurrentUserProvider} beans can be replaced.
 * The Gradle test tasks run in the JVM time zone {@code Europe/Berlin}; IDE runs need {@code -Duser.timezone=Europe/Berlin}.
 */
@IntegrationTest
class BaseEntityIT {

    private static final Instant START = Instant.parse("2026-12-18T09:00:00.123456Z");
    private static final AtomicReference<Long> CURRENT_USER = new AtomicReference<>();

    @Autowired
    private TestItemRepository repository;

    @Autowired
    private MutableClock clock;

    @Autowired
    private JdbcTemplate jdbc;

    @AfterEach
    void resetUser() {
        CURRENT_USER.set(null);
    }

    @TestConfiguration
    static class ReplacedDefaults {

        @Bean
        MutableClock testClock() {
            return new MutableClock(START);
        }

        /** Primary: the security module declares its own provider (the signed-in user). */
        @Bean
        @Primary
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

    @Test // L1: stored wall-clock values are UTC whatever the JVM time zone (tests run in Europe/Berlin)
    void storedValues_areUtcWallClock() {
        assertThat(TimeZone.getDefault().getID()).isEqualTo("Europe/Berlin");
        Instant instant = Instant.parse("2026-07-01T22:30:00.123456Z");
        LocalDate date = LocalDate.of(2026, 7, 2);
        Instant now = clock.instant();
        TestItem item = repository.saveAndFlush(new TestItem(uniqueName(), null, date, instant));

        Map<String, Object> row = jdbc.queryForMap(
                "SELECT happened_at, best_before, created_at FROM test_item WHERE id = ?", item.getId());
        assertThat(toLocalDateTime(row.get("happened_at")))
                .isEqualTo(LocalDateTime.of(2026, 7, 1, 22, 30, 0, 123_456_000));
        assertThat(toLocalDateTime(row.get("created_at"))).isEqualTo(LocalDateTime.ofInstant(now, ZoneOffset.UTC));
        assertThat(String.valueOf(row.get("best_before"))).isEqualTo("2026-07-02");
    }

    @Test // L4: the creation columns cannot be overwritten by merging a detached instance
    void creationColumns_surviveMergeOfDetachedInstance() {
        CURRENT_USER.set(11L);
        TestItem item = repository.saveAndFlush(newItem());
        Instant createdAt = item.getCreatedAt();
        CURRENT_USER.set(12L);
        TestItem detached = repository.findById(item.getId()).orElseThrow();
        ReflectionTestUtils.setField(detached, "createdAt", null);
        ReflectionTestUtils.setField(detached, "createdBy", null);
        detached.setName("merged-" + UUID.randomUUID());
        repository.saveAndFlush(detached);

        TestItem reloaded = repository.findById(item.getId()).orElseThrow();
        assertThat(reloaded.getCreatedAt()).isEqualTo(createdAt);
        assertThat(reloaded.getCreatedBy()).isEqualTo(11L);
        assertThat(reloaded.getUpdatedBy()).isEqualTo(12L);
    }

    /** Drivers return TIMESTAMP columns as {@code java.sql.Timestamp} or {@code LocalDateTime}; both without zone. */
    private static LocalDateTime toLocalDateTime(Object value) {
        return value instanceof Timestamp timestamp ? timestamp.toLocalDateTime() : (LocalDateTime) value;
    }

    private static TestItem newItem() {
        return new TestItem(uniqueName(), BigDecimal.ONE, null, null);
    }

    private static String uniqueName() {
        return "entity-" + UUID.randomUUID();
    }
}
