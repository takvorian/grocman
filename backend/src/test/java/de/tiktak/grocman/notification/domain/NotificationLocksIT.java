package de.tiktak.grocman.notification.domain;

import static de.tiktak.grocman.notification.domain.NotificationFixture.TODAY;
import static de.tiktak.grocman.stock.api.StockClient.body;
import static de.tiktak.grocman.stock.api.StockClient.id;
import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.masterdata.persistence.ProductRepository;
import de.tiktak.grocman.notification.persistence.NotificationReadRepository;
import de.tiktak.grocman.notification.persistence.NotificationRepository;
import de.tiktak.grocman.security.domain.AuthenticatedUser;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.stock.api.StockClient;
import de.tiktak.grocman.stock.persistence.StockEntryRepository;
import de.tiktak.grocman.testsupport.HeldTransactions;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.MutableClockConfiguration;
import de.tiktak.grocman.testsupport.TestUsers;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.JsonNode;

/**
 * FM-N-1: a run locks neither products nor stock entries, not even through a foreign key, and waits for none. Every
 * test holds one side open until the other one has ended, or until the database reports that it waits: then it fails.
 */
@IntegrationTest
@Import({MutableClockConfiguration.class, NotificationTestData.class, NotificationFixture.class})
class NotificationLocksIT {

    @Autowired
    private NotificationFixture fixture;
    @Autowired
    private NotificationRun run;
    @Autowired
    private NotificationRepository notifications;
    @Autowired
    private ProductRepository products;
    @Autowired
    private StockEntryRepository entries;
    @Autowired
    private PlatformTransactionManager transactionManager;
    @Autowired
    private NotificationService service;
    @Autowired
    private NotificationReadRepository reads;
    @Autowired
    private TestUsers users;

    private StockClient stock;

    @BeforeEach
    void setUp() {
        stock = fixture.stock();
        fixture.reset();
    }

    /** Something that may throw what a request throws. */
    private interface Action {
        void run() throws Exception;
    }

    private static void perform(Action action) {
        try {
            action.run();
        } catch (Exception failed) {
            throw new IllegalStateException(failed);
        }
    }

    /**
     * @param first stays open while {@code second} runs
     * @param rest what the first transaction does once the second one has ended or waits for it
     */
    private void assertDoesNotWait(Action first, Action second, Action rest) throws Exception {
        AtomicBoolean ended = new AtomicBoolean();
        AtomicBoolean endedFirst = new AtomicBoolean();
        HeldTransactions.readCommitted(transactionManager).race(() -> {
            perform(first);
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void beforeCommit(boolean readOnly) {
                    endedFirst.set(ended.get());
                    perform(rest);
                }
            });
        }, () -> {
            perform(second);
            ended.set(true);
        });
        assertThat(endedFirst).as("ended while the other transaction was open").isTrue();
    }

    /** Bought, but not followed by its run yet. */
    private JsonNode buyToChill(JsonNode product) throws Exception {
        return stock.purchase("productId", id(product), "amount", 5, "unit", "g", "chillFrom", TODAY.toString())
                .at("/entries/0");
    }

    /** Everything, written to the database: by itself a run writes at the end of its transaction only. */
    private void runAndWrite() {
        run.compareAll();
        notifications.flush();
    }

    private void consumeOne(JsonNode product) throws Exception {
        stock.expect(stock.post("/api/v1/stock/consumptions", body("lines", List.of(body("productId", id(product),
                "amount", 1, "unit", "g"))), StockClient.newKey(), stock.user()), 200);
    }

    @Test // FM-N-1, FM-BK-1: the booking has its product and comes to its entry later: no deadlock, nobody waits
    void run_besideABookingOfTheSameEntry() throws Exception {
        JsonNode product = stock.product();
        JsonNode entry = buyToChill(product);

        assertDoesNotWait(() -> products.findLockedByIdIn(List.of(id(product))), run::compareAll,
                () -> entries.findLockedByIdIn(List.of(id(entry))));

        assertThat(fixture.reported(product)).containsExactly("TO_CHILL");
    }

    @Test // FM-N-1, FM-BK-1: the booking has its product and its entry
    void run_besideABookingThatHoldsTheEntry() throws Exception {
        JsonNode product = stock.product("minStockAmount", 100);
        JsonNode entry = buyToChill(product);

        assertDoesNotWait(() -> {
            products.findLockedByIdIn(List.of(id(product)));
            entries.findLockedByIdIn(List.of(id(entry)));
        }, () -> run.compare(List.of(id(product))), () -> { });

        assertThat(fixture.reported(product)).containsExactlyInAnyOrder("TO_CHILL", "BELOW_MIN");
    }

    @Test // FM-N-1: a long import holds one product: the run reports about all, and bookings of the others go on
    void run_besideAHeldProduct_blocksNoOther() throws Exception {
        JsonNode reported = stock.product();
        JsonNode held = stock.product();
        buyToChill(reported);
        buyToChill(held);

        assertDoesNotWait(() -> products.findLockedByIdIn(List.of(id(held))), () -> {
            run.compareAll();
            consumeOne(reported);
        }, () -> { });

        assertThat(fixture.reported(reported)).containsExactly("TO_CHILL");
        assertThat(fixture.reported(held)).containsExactly("TO_CHILL");
    }

    @Test // FM-N-1: a run that has written, but not ended, holds no product and no entry
    void booking_besideAnOpenRun() throws Exception {
        JsonNode product = stock.product();
        buyToChill(product);
        JsonNode chilled = stock.product();
        JsonNode reported = fixture.buyToChill(chilled);
        stock.expect(stock.post("/api/v1/stock/transfers", body("lines", List.of(body("stockEntryId", id(reported),
                "locationId", id(fixture.location("COOLING"))))), StockClient.newKey(), stock.user()), 200);

        assertDoesNotWait(this::runAndWrite, () -> {
            consumeOne(product);
            consumeOne(chilled);
        }, () -> { });

        assertThat(fixture.reported(product)).containsExactly("TO_CHILL");
        assertThat(fixture.reported(chilled)).containsExactly("-TO_CHILL");
    }

    @Test // W00.5, FM-N-1: marking many as read needs neither the products nor the entries they are about
    void readAll_besideABookingThatHoldsTheEntries() throws Exception {
        JsonNode product = stock.product();
        JsonNode entry = fixture.buyToChill(product);
        long reported = fixture.only(product).getId();
        long user = users.existing(Permission.STOCK_READ).id();

        assertDoesNotWait(() -> {
            products.findLockedByIdIn(List.of(id(product)));
            entries.findLockedByIdIn(List.of(id(entry)));
        }, () -> markRead(user, reported), () -> { });

        assertThat(reads.findReadIds(user, List.of(reported))).containsExactly(reported);
    }

    @Test // W00.5, FM-N-1: marks that are written but not committed yet keep no booking from its entry
    void booking_besideMarksBeingWritten() throws Exception {
        JsonNode product = stock.product();
        fixture.buyToChill(product);
        long reported = fixture.only(product).getId();
        long user = users.existing(Permission.STOCK_READ).id();

        assertDoesNotWait(() -> markRead(user, reported), () -> consumeOne(product), () -> { });

        assertThat(reads.findReadIds(user, List.of(reported))).containsExactly(reported);
    }

    private void markRead(long user, long notification) {
        SecurityContextHolder.getContext().setAuthentication(new TestingAuthenticationToken(new AuthenticatedUser(user,
                "reader", Set.of(Permission.STOCK_READ), false), null));
        try {
            service.markRead(List.of(notification));
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    @Test // FM-N-1: nor does it keep a product from being changed or deleted
    void deletion_besideAnOpenRun() throws Exception {
        JsonNode product = stock.product("minStockAmount", 100);

        assertDoesNotWait(this::runAndWrite, () -> stock.expect(stock.deleteMaster(StockClient.PRODUCTS,
                stock.master(StockClient.PRODUCTS + "/" + id(product))), 204), () -> { });

        assertThat(fixture.reported(product)).containsExactly("BELOW_MIN");
        fixture.runAll();
        assertThat(fixture.reported(product)).containsExactly("-BELOW_MIN");
    }
}
