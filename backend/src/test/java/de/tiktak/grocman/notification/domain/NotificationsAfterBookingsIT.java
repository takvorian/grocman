package de.tiktak.grocman.notification.domain;

import static de.tiktak.grocman.notification.domain.NotificationFixture.TODAY;
import static de.tiktak.grocman.stock.api.StockClient.body;
import static de.tiktak.grocman.stock.api.StockClient.id;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.doAnswer;

import de.tiktak.grocman.stock.api.StockClient;
import de.tiktak.grocman.stock.domain.StockBooked;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.MutableClockConfiguration;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Import;
import org.springframework.core.Ordered;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.support.TransactionOperations;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.JsonNode;

/** FM-N-1 as in production: every booking is followed at once by a run in the thread of the listener. */
@IntegrationTest
@TestPropertySource(properties = "grocman.notification.after-booking.delay=0s")
@Import({MutableClockConfiguration.class, NotificationTestData.class, NotificationFixture.class})
class NotificationsAfterBookingsIT {

    private static final long WAIT_SECONDS = 30;

    /** @param committed whether the transaction the test looks at had been committed when the run began */
    private record Run(Set<Long> productIds, boolean committed, Thread thread) {
    }

    @Autowired
    private NotificationFixture fixture;
    @Autowired
    private NotificationsAfterBookings afterBookings;
    @Autowired
    private ApplicationEventPublisher events;
    @Autowired
    private TransactionOperations transactions;
    @MockitoSpyBean
    private NotificationRun run;

    private final BlockingQueue<Run> ended = new LinkedBlockingQueue<>();
    private final AtomicBoolean committed = new AtomicBoolean();
    private StockClient stock;

    @BeforeEach
    void setUp() {
        stock = fixture.stock();
        fixture.reset();
        doAnswer(call -> {
            Collection<Long> productIds = call.getArgument(0);
            boolean after = committed.get();
            try {
                return call.callRealMethod();
            } finally {
                ended.add(new Run(Set.copyOf(productIds), after, Thread.currentThread()));
            }
        }).when(run).compare(anyCollection());
    }

    @AfterEach
    void awaitTheLastRun() throws Exception {
        bookAndAwaitRun(stock.product());
    }

    /** For a product never booked before. Runs follow one another, so all before it have ended too. */
    private Run bookAndAwaitRun(JsonNode product) throws Exception {
        buyToChill(product);
        Run next;
        do {
            next = ended.poll(WAIT_SECONDS, TimeUnit.SECONDS);
            assertThat(next).as("run after the booking").isNotNull();
        } while (!next.productIds().contains(id(product)));
        return next;
    }

    private JsonNode buyToChill(JsonNode product) throws Exception {
        return stock.purchase("productId", id(product), "amount", 5, "unit", "g", "chillFrom", TODAY.toString());
    }

    @Test // FM-N-1: the run sees the booking it follows
    void committedBooking_isReportedByItsRun() throws Exception {
        JsonNode product = stock.product();

        Run after = bookAndAwaitRun(product);

        assertThat(after.thread()).isNotSameAs(Thread.currentThread());
        assertThat(fixture.reported(product)).containsExactly("TO_CHILL");
    }

    @Test // FM-N-1, FM-BK-1: what is rolled back is followed by no run
    void rolledBackBooking_causesNoRun() throws Exception {
        long rolledBack = id(stock.product());
        transactions.executeWithoutResult(status -> {
            events.publishEvent(new StockBooked(1, Set.of(rolledBack), Set.of(1L)));
            status.setRollbackOnly();
        });

        JsonNode committedProduct = stock.product();
        buyToChill(committedProduct);

        Run first = ended.poll(WAIT_SECONDS, TimeUnit.SECONDS);
        assertThat(first).isNotNull();
        assertThat(first.productIds()).containsExactly(id(committedProduct));
    }

    @Test // FM-N-1: a run that began before the commit would not see the booking
    void run_beginsAfterTheCommit() throws Exception {
        long product = id(stock.product());
        transactions.executeWithoutResult(_ -> {
            events.publishEvent(new StockBooked(1, Set.of(product), Set.of(1L)));
            TransactionSynchronizationManager.registerSynchronization(new LastBeforeCommit());
        });

        Run first = ended.poll(WAIT_SECONDS, TimeUnit.SECONDS);

        assertThat(first).isNotNull();
        assertThat(first.productIds()).containsExactly(product);
        assertThat(first.committed()).isTrue();
    }

    /** Runs right before the commit what has been noted by then, which must be nothing; then notes the commit. */
    private final class LastBeforeCommit implements TransactionSynchronization {

        @Override
        public int getOrder() {
            return Ordered.LOWEST_PRECEDENCE;
        }

        @Override
        public void beforeCommit(boolean readOnly) {
            afterBookings.runWaiting();
        }

        @Override
        public void afterCommit() {
            committed.set(true);
        }
    }

    @Test // FM-N-1, FM-BK-1: bookings that follow each other closely meet the runs of the ones before; none fails
    void bookingsBesideRuns_allSucceed() throws Exception {
        JsonNode product = stock.product();
        for (int round = 0; round < 20; round++) {
            buyToChill(product);
            buyToChill(product);
            stock.expect(stock.post("/api/v1/stock/consumptions", body("lines", List.of(body("productId",
                    id(product), "amount", 10, "unit", "g"))), StockClient.newKey(), stock.user()), 200);
        }

        buyToChill(product);
        bookAndAwaitRun(stock.product()); // the runs so far may all have been those of earlier bookings

        assertThat(fixture.of(product).stream().filter(Notification::isOpen)).hasSize(1);
    }
}
