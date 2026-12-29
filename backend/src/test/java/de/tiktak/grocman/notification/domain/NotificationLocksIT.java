package de.tiktak.grocman.notification.domain;

import static de.tiktak.grocman.notification.domain.NotificationFixture.TODAY;
import static de.tiktak.grocman.stock.api.StockClient.body;
import static de.tiktak.grocman.stock.api.StockClient.id;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import de.tiktak.grocman.masterdata.persistence.ProductRepository;
import de.tiktak.grocman.notification.persistence.NotificationReadRepository;
import de.tiktak.grocman.notification.persistence.NotificationRepository;
import de.tiktak.grocman.security.domain.AuthenticatedUser;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.security.domain.UserAdministrationService;
import de.tiktak.grocman.security.domain.UserDirectory;
import de.tiktak.grocman.security.persistence.UserAccountRepository;
import de.tiktak.grocman.stock.api.StockClient;
import de.tiktak.grocman.stock.persistence.StockEntryRepository;
import de.tiktak.grocman.testsupport.HeldTransactions;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.MutableClockConfiguration;
import de.tiktak.grocman.testsupport.TestDatabaseInitializer;
import de.tiktak.grocman.testsupport.TestUsers;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.JsonNode;

/**
 * FM-N-1: a run locks neither products nor stock entries, not even through a foreign key, and waits for none. A test
 * holds one side open until the other one has ended, or until the database reports that it waits. Below that, what
 * marking as read (W00.5) runs into: bookings, the clean-up and the deletion of its user.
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
    @Autowired
    private NotificationCleanUp cleanUp;
    @Autowired
    private UserDirectory directory;
    @Autowired
    private UserAdministrationService administration;
    @Autowired
    private UserAccountRepository accounts;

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
        assertThat(race(first, second, rest)).as("ended while the other transaction was open").isTrue();
    }

    /** @return whether {@code second} ended without waiting for the first transaction */
    private boolean race(Action first, Action second, Action rest) throws Exception {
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
        return endedFirst.get();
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

    // --- marking as read beside other transactions of the same user or about the same notifications ---------------

    /** Notifications resolved so long ago that the clean-up removes them, the last one first. */
    private List<Long> resolvedLongAgo(int count) {
        List<Notification> old = new ArrayList<>();
        for (int index = 0; index < count; index++) {
            Notification one = new Notification(new NotificationEvent(NotificationType.EXPIRED, 1L,
                    5_000_000_000L + index));
            one.resolve(NotificationFixture.NOW.minus(NotificationCleanUp.RETENTION)
                    .minus(Duration.ofDays(1L + index)));
            old.add(one);
        }
        return notifications.saveAllAndFlush(old).stream().map(Notification::getId).sorted().toList();
    }

    @Test // W00.5, FM-N: the one resolved last was reported first; clean-up and marks go through both in one order
    void cleanUp_besideMarksOfWhatItRemoves() throws Exception {
        assumeSeesForeignKeysOfOthers();
        List<Long> old = resolvedLongAgo(2);
        long user = users.existing(Permission.STOCK_READ).id();

        race(() -> markRead(user, old.getFirst()), cleanUp::run, () -> markRead(user, old.getLast()));

        assertThat(notifications.findExistingIds(old)).as("the clean-up did not fail").isEmpty();
        assertThat(reads.findReadIds(user, old)).isEmpty();
    }

    @Test // W00.5, FM-N, D70: the clean-up has the user and comes to the notifications: the mark waits holding none
    void mark_besideACleanUpThatHasTheUser() throws Exception {
        List<Long> old = resolvedLongAgo(2);
        AuthenticatedUser user = users.existing(Permission.STOCK_READ);
        reads.saveAndFlush(NotificationFixture.read(old.getFirst(), user.id()));
        List<Integer> answers = new ArrayList<>();

        race(() -> assertThat(directory.lock(user.id())).isTrue(),
                () -> answers.add(status(readAll(user, old))), cleanUp::run);

        assertThat(answers).containsExactly(204);
        assertThat(notifications.findExistingIds(old)).isEmpty();
    }

    @Test // W00.5: removed between reading and writing: the others are marked; asked for alone it is not found
    void mark_whileANotificationIsBeingRemoved() throws Exception {
        assumeSeesForeignKeysOfOthers();
        AuthenticatedUser user = users.existing(Permission.STOCK_READ);
        List<Long> old = resolvedLongAgo(3);
        List<Integer> answers = new ArrayList<>();

        race(() -> notifications.removeById(old.getFirst()), () -> answers.add(status(readAll(user, old))), () -> { });
        race(() -> notifications.removeById(old.getLast()),
                () -> answers.add(status(readOne(users.existing(Permission.STOCK_READ), old.getLast()))), () -> { });

        assertThat(answers).containsExactly(204, 404);
        assertThat(reads.findReadIds(user.id(), old)).as("the mark of the last went with it")
                .containsExactly(old.get(1));
    }

    @Test // W00.5, D70: three requests of one user: the other two end one after the other, each in the way once
    void mark_whileTwoOthersMarkTheSame() throws Exception {
        assumeSeesForeignKeysOfOthers(); // nor does H2 share the lock of the user
        List<Long> old = resolvedLongAgo(2);
        AuthenticatedUser user = users.existing(Permission.STOCK_READ);
        List<Integer> answers = new ArrayList<>();
        HeldTransactions held = HeldTransactions.readCommitted(transactionManager);

        held.race(() -> reads.saveAndFlush(NotificationFixture.read(old.getLast(), user.id())),
                () -> perform(() -> held.race(
                        () -> reads.saveAndFlush(NotificationFixture.read(old.getFirst(), user.id())),
                        () -> perform(() -> answers.add(status(readAll(user, old)))))));

        assertThat(answers).containsExactly(204);
        assertThat(reads.findReadIds(user.id(), old)).containsExactlyInAnyOrderElementsOf(old);
    }

    @Test // W00.5, FM-BK-6, D70: another transaction refers to the user, as a running booking does: no mark waits for it
    void mark_besideATransactionThatRefersToTheUser() throws Exception {
        List<Long> old = resolvedLongAgo(3);
        AuthenticatedUser user = users.existing(Permission.STOCK_READ);
        List<Integer> answers = new ArrayList<>();

        assertDoesNotWait(() -> reads.saveAndFlush(NotificationFixture.read(old.getFirst(), user.id())), () -> {
            answers.add(status(readOne(user, old.get(1))));
            answers.add(status(readAll(user, old.subList(1, 3))));
        }, () -> { });

        assertThat(answers).containsExactly(204, 204);
        assertThat(reads.findReadIds(user.id(), old)).containsExactlyInAnyOrderElementsOf(old);
    }

    @Test // W00.5, FM-BK-6, D70: nor does a booking of the user wait for their marks, or fail because of them
    void booking_besideMarksOfTheSameUser() throws Exception {
        JsonNode product = stock.product();
        fixture.buyToChill(product);
        long reported = fixture.only(product).getId();
        AuthenticatedUser user = users.existing(Permission.STOCK_READ, Permission.STOCK_BOOK);

        assertDoesNotWait(() -> markRead(user.id(), reported), () -> stock.expect(stock.post(
                "/api/v1/stock/consumptions", body("lines", List.of(body("productId", id(product), "amount", 1,
                        "unit", "g"))), StockClient.newKey(), TestUsers.as(user)), 200), () -> { });

        assertThat(reads.findReadIds(user.id(), List.of(reported))).containsExactly(reported);
    }

    @Test // W00.5, W24.4: the user is deleted while the request waits: asked to try again, as a booking is
    void mark_whileItsUserIsBeingDeleted() throws Exception {
        List<Long> old = resolvedLongAgo(2);
        for (boolean several : List.of(true, false)) {
            AuthenticatedUser user = users.existing(Permission.STOCK_READ);
            reads.saveAndFlush(NotificationFixture.read(old.getFirst(), user.id()));

            boolean waited = !race(() -> delete(user), () -> stock.assertProblem(several ? readAll(user, old)
                    : readOne(user, old.getLast()), 409, "CONCURRENT_MODIFICATION"), () -> { });

            assertThat(waited).isTrue();
            assertThat(reads.findReadIds(user.id(), old)).isEmpty();
        }
    }

    @Test // W00.5, W24.4: the other way round the deletion waits and takes the marks along
    void deletionOfTheUser_besideTheirMarks() throws Exception {
        List<Long> old = resolvedLongAgo(2);
        long user = users.existing(Permission.STOCK_READ).id();

        race(() -> markRead(user, old.getFirst()), () -> administration.delete(user, versionOf(user)),
                () -> markRead(user, old.getLast()));

        assertThat(accounts.existsById(user)).isFalse();
        assertThat(reads.findReadIds(user, old)).isEmpty();
    }

    /** H2 checks a foreign key without seeing what another transaction has not committed yet. */
    private static void assumeSeesForeignKeysOfOthers() {
        assumeFalse("h2".equals(System.getProperty(TestDatabaseInitializer.DATABASE_PROPERTY, "h2")),
                "H2 does not see the other change");
    }

    private void delete(AuthenticatedUser user) {
        administration.delete(user.id(), versionOf(user.id()));
    }

    private long versionOf(long user) {
        return accounts.findById(user).orElseThrow().getVersion();
    }

    private ResultActions readAll(AuthenticatedUser user, List<Long> ids) throws Exception {
        return stock.post("/api/v1/notifications/read", body("ids", ids), null, TestUsers.as(user));
    }

    private ResultActions readOne(AuthenticatedUser user, long id) throws Exception {
        return stock.post("/api/v1/notifications/" + id + "/read", body(), null, TestUsers.as(user));
    }

    private static int status(ResultActions answer) {
        return answer.andReturn().getResponse().getStatus();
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
