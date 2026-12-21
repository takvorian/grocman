package de.tiktak.grocman.masterdata.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import de.tiktak.grocman.common.error.ConflictException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.NotFoundException;
import de.tiktak.grocman.masterdata.persistence.StoreProductGroupOrderRepository;
import de.tiktak.grocman.testsupport.IntegrationTest;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Races between two transactions, made deterministic: the first one does its change and keeps its transaction open
 * for {@link #HOLD}, while the second one runs into it. On H2, MariaDB and PostgreSQL.
 */
@IntegrationTest
@Import(TestRecordUses.class)
class MasterDataRacesIT {

    /** How long the first transaction stays open after its change; well below the store lock's timeout. */
    private static final Duration HOLD = Duration.ofMillis(1000);
    private static final long WAIT_SECONDS = 30;
    private static final String H2_URL = "jdbc:h2:";

    @Value("${spring.datasource.url}")
    private String datasourceUrl;

    @Autowired
    private StoreService stores;

    @Autowired
    private ProductGroupService groups;

    @Autowired
    private ProductGroupOrderService orders;

    @Autowired
    private StoreProductGroupOrderRepository groupOrders;

    @Autowired
    private StateService states;

    @Autowired
    private ActionService actions;

    @Autowired
    private TransactionTemplate transaction;

    private static String unique(String prefix) {
        return prefix + " " + UUID.randomUUID();
    }

    @Test // FM-L-3: a save of a store's order waits for the store's deletion (store lock first) and then finds it gone
    void orderSave_waitsForTheDeletionOfItsStore() throws Exception {
        StoreView store = createStore();
        List<RecordVersion> order = currentOrder(store.id());

        try (ExecutorService executor = Executors.newSingleThreadExecutor()) {
            Future<?> deletion = holdOpen(executor, () -> stores.delete(store.id(), store.version()));

            assertThatThrownBy(() -> orders.save(store.id(), order)).isInstanceOf(NotFoundException.class);
            deletion.get(WAIT_SECONDS, TimeUnit.SECONDS);
        }
        assertThat(groupOrders.findByStoreId(store.id())).isEmpty();
    }

    @Test // FM-L-3: the deletion of a store waits for a running save of its order and then deletes the new rows too
    void storeDeletion_waitsForARunningOrderSave() throws Exception {
        StoreView store = createStore();
        List<RecordVersion> order = currentOrder(store.id());

        try (ExecutorService executor = Executors.newSingleThreadExecutor()) {
            Future<?> save = holdOpen(executor, () -> orders.save(store.id(), order));

            stores.delete(store.id(), store.version());
            save.get(WAIT_SECONDS, TimeUnit.SECONDS);
        }
        assertThat(groupOrders.findByStoreId(store.id())).isEmpty();
        assertThatThrownBy(() -> stores.get(store.id())).isInstanceOf(NotFoundException.class);
    }

    /**
     * FM-ST-1: a state chosen by an action saved meanwhile is kept by its foreign key and answers STATE_IN_USE. Not on
     * H2: its foreign key does not see the other transaction's uncommitted action and lets the deletion pass; MariaDB
     * and PostgreSQL make the deletion wait for that transaction and then refuse it.
     */
    @Test
    void stateDeletion_racingWithANewAction_isStateInUse() throws Exception {
        assumeFalse(datasourceUrl.startsWith(H2_URL), "H2 does not lock the referenced row of a foreign key");
        StateView state = states.create(new StateDraft(unique("frozen"), "#AACCFF", true));

        try (ExecutorService executor = Executors.newSingleThreadExecutor()) {
            Future<?> creation = holdOpen(executor,
                    () -> actions.create(new ActionDraft(unique("Freeze"), ActionIcon.FREEZE, state.id(), true)));

            assertThatThrownBy(() -> states.delete(state.id(), state.version()))
                    .isInstanceOfSatisfying(ConflictException.class,
                            conflict -> assertThat(conflict.getCode()).isEqualTo(ErrorCodes.STATE_IN_USE));
            creation.get(WAIT_SECONDS, TimeUnit.SECONDS);
        }
        assertThat(states.get(state.id()).uses().of(RecordUse.STATE_ACTIONS)).isEqualTo(1);
    }

    @Test // FM-ST-1: a use that no counter reports (a module that forgot its counter) is caught by the foreign key
    void uncountedUse_isStateInUse() {
        StateView state = states.create(new StateDraft(unique("thawed"), "#AACCFF", true));
        actions.create(new ActionDraft(unique("Thaw"), ActionIcon.THAW, state.id(), true));
        // a counter that undercounts by one: the counts say "unused"
        TestRecordUses.use(RecordUse.STATE_TRANSITIONS, state.id(), -1);
        try {
            assertThat(states.get(state.id()).uses().total()).isZero();

            assertThatThrownBy(() -> states.delete(state.id(), state.version()))
                    .isInstanceOfSatisfying(ConflictException.class,
                            conflict -> assertThat(conflict.getCode()).isEqualTo(ErrorCodes.STATE_IN_USE));
        } finally {
            TestRecordUses.use(RecordUse.STATE_TRANSITIONS, state.id(), 0);
        }
        assertThat(states.get(state.id()).uses().of(RecordUse.STATE_ACTIONS)).isEqualTo(1);
    }

    /**
     * Runs {@code change} in a transaction of its own on {@code executor} and returns once the change is done (and
     * flushed); the transaction commits {@link #HOLD} later.
     */
    private Future<?> holdOpen(ExecutorService executor, Runnable change) throws InterruptedException {
        CountDownLatch changed = new CountDownLatch(1);
        Future<?> running = executor.submit(() -> transaction.executeWithoutResult(status -> {
            change.run();
            changed.countDown();
            sleep(HOLD);
        }));
        if (!changed.await(WAIT_SECONDS, TimeUnit.SECONDS)) {
            throw new IllegalStateException("The first transaction did not get to its change");
        }
        return running;
    }

    private StoreView createStore() {
        groups.create(new ProductGroupDraft(unique("Dairy"), null, true));
        groups.create(new ProductGroupDraft(unique("Bakery"), null, true));
        return stores.create(new StoreDraft(unique("Corner shop"), null, "#336699", null, true));
    }

    /** Every group in reverse default order, as unplaced entries (the store has no own order yet). */
    private List<RecordVersion> currentOrder(long storeId) {
        return orders.effectiveOrder(storeId).groups().reversed().stream()
                .map(position -> new RecordVersion(position.group().id(), null)).toList();
    }

    private static void sleep(Duration duration) {
        try {
            Thread.sleep(duration);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(interrupted);
        }
    }
}
