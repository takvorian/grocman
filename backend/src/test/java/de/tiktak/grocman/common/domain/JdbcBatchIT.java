package de.tiktak.grocman.common.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.tiktak.grocman.common.error.ConflictException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.RejectedChanges;
import de.tiktak.grocman.testsupport.TestItem;
import de.tiktak.grocman.testsupport.TestItemRepository;
import jakarta.persistence.EntityManagerFactory;
import java.math.BigDecimal;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.hibernate.engine.spi.SessionFactoryImplementor;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Hibernate sends the changes of many rows in JDBC batches ({@code hibernate.jdbc.batch_size} in
 * {@code application.yaml}). What a single row relies on must hold for every row of a batch too: a version checked for
 * nothing would overwrite the change of somebody else without a word (Q-NF-2), and a rejected row must still name its
 * constraint. An update of Hibernate or of a driver could change either unnoticed.
 */
@IntegrationTest
class JdbcBatchIT {

    private static final String NAME_CONSTRAINT = "uk_test_item_name";
    private static final String PARENT_CONSTRAINT = "fk_test_item_parent";

    /** The place of the row that is refused among the rows of several batches. */
    private enum Place {
        FIRST, MIDDLE, LAST;

        int among(int rows) {
            return switch (this) {
                case FIRST -> 0;
                case MIDDLE -> rows / 2;
                case LAST -> rows - 1;
            };
        }
    }

    @Autowired
    private TestItemRepository repository;
    @Autowired
    private EntityManagerFactory entityManagerFactory;
    @Autowired
    private PlatformTransactionManager transactionManager;

    private int batchSize;
    /** Two full batches and a last one with several rows, whatever the batch size. */
    private int rows;
    /** Sees what others commit meanwhile, so that only the version tells that a row was changed. */
    private TransactionTemplate transaction;

    @BeforeEach
    void setUp() {
        batchSize = entityManagerFactory.unwrap(SessionFactoryImplementor.class).getSessionFactoryOptions()
                .getJdbcBatchSize();
        assertThat(batchSize).as("hibernate.jdbc.batch_size").isGreaterThan(1);
        rows = 2 * batchSize + 2;
        transaction = new TransactionTemplate(transactionManager);
        transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
    }

    private static TestItem item() {
        return new TestItem(uniqueName(), BigDecimal.ONE, null, null);
    }

    private static String uniqueName() {
        return "batch-" + UUID.randomUUID();
    }

    private List<TestItem> items() {
        return Stream.generate(JdbcBatchIT::item).limit(rows).toList();
    }

    /** The ids of stored items, ascending, as the batches go. */
    private List<Long> storedItems() {
        return repository.saveAllAndFlush(items()).stream().map(TestItem::getId).sorted().toList();
    }

    private List<TestItem> read(List<Long> ids) {
        return repository.findAllById(ids).stream().sorted(Comparator.comparing(TestItem::getId)).toList();
    }

    private Map<Long, String> names(List<Long> ids) {
        return read(ids).stream().collect(Collectors.toMap(TestItem::getId, TestItem::getName));
    }

    @Test // Q-NF-1: without batches the other tests would prove nothing
    void changesOfManyRows_goInBatches() {
        List<Long> ids = storedItems();
        Statistics statistics = entityManagerFactory.unwrap(SessionFactoryImplementor.class).getStatistics();
        statistics.setStatisticsEnabled(true);
        try {
            transaction.executeWithoutResult(_ -> {
                List<TestItem> items = read(ids);
                statistics.clear();
                items.forEach(item -> item.setName(uniqueName()));
                repository.flush();
            });
            assertThat(statistics.getEntityUpdateCount()).isEqualTo(rows);
            assertThat(statistics.getPrepareStatementCount()).isLessThan(batchSize);
        } finally {
            statistics.setStatisticsEnabled(false);
        }
    }

    @ParameterizedTest // Q-NF-2: the version of every row of a batch is checked
    @EnumSource(Place.class)
    void staleVersionInABatch_changesNothing(Place place) {
        List<Long> ids = storedItems();
        long stale = ids.get(place.among(rows));
        Map<Long, String> expected = names(ids);
        String bySomebodyElse = uniqueName();
        expected.put(stale, bySomebodyElse);

        assertThatThrownBy(() -> transaction.executeWithoutResult(_ -> {
            List<TestItem> items = read(ids);
            inAnotherTransaction(() -> {
                TestItem changed = repository.findById(stale).orElseThrow();
                changed.setName(bySomebodyElse);
                repository.saveAndFlush(changed);
            });
            items.forEach(item -> item.setName(uniqueName()));
            repository.flush();
        })).isInstanceOf(OptimisticLockingFailureException.class);

        assertThat(names(ids)).isEqualTo(expected);
    }

    private static void inAnotherTransaction(Runnable change) {
        try (ExecutorService executor = Executors.newSingleThreadExecutor()) {
            executor.submit(change).get();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(interrupted);
        } catch (ExecutionException failed) {
            throw new IllegalStateException(failed);
        }
    }

    /** Makes one item violate the constraint. */
    private void violate(TestItem item, String constraint, String takenName) {
        if (constraint.equals(NAME_CONSTRAINT)) {
            item.setName(takenName);
        } else {
            item.setParentId(Long.MAX_VALUE);
        }
    }

    @ParameterizedTest // Q-NF-2: a rejected row in the middle of the updates still names its constraint
    @ValueSource(strings = {NAME_CONSTRAINT, PARENT_CONSTRAINT})
    void violationAmongUpdates_isRecognisedByName(String constraint) {
        String taken = repository.saveAndFlush(item()).getName();
        List<Long> ids = storedItems();
        Map<Long, String> before = names(ids);

        assertRejected(constraint, () -> {
            List<TestItem> items = read(ids);
            items.forEach(item -> item.setName(uniqueName()));
            violate(items.get(Place.MIDDLE.among(rows)), constraint, taken);
            repository.flush();
        });

        assertThat(names(ids)).isEqualTo(before);
    }

    @ParameterizedTest // Q-NF-2: the same for new rows
    @ValueSource(strings = {NAME_CONSTRAINT, PARENT_CONSTRAINT})
    void violationAmongInserts_isRecognisedByName(String constraint) {
        String taken = repository.saveAndFlush(item()).getName();
        long stored = repository.count();

        assertRejected(constraint, () -> {
            List<TestItem> items = items();
            violate(items.get(Place.MIDDLE.among(rows)), constraint, taken);
            repository.saveAllAndFlush(items);
        });

        assertThat(repository.count()).isEqualTo(stored);
    }

    /** Recognised by {@link UniqueViolations}: both by {@code isViolated} and by {@code translate}. */
    private void assertRejected(String constraint, Runnable change) {
        RejectedChanges.assertViolates(() -> transaction.executeWithoutResult(_ -> change.run()), constraint);
        assertThatThrownBy(() -> UniqueViolations.translate(() -> transaction.execute(_ -> {
            change.run();
            return true;
        }), constraint, () -> new ConflictException(ErrorCodes.NAME_NOT_UNIQUE)))
                .isInstanceOf(ConflictException.class);
    }
}
