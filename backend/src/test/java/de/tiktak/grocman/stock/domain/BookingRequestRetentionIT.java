package de.tiktak.grocman.stock.domain;

import static de.tiktak.grocman.stock.api.StockClient.PURCHASES;
import static de.tiktak.grocman.stock.api.StockClient.body;
import static de.tiktak.grocman.stock.api.StockClient.id;
import static de.tiktak.grocman.stock.api.StockClient.newKey;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;

import de.tiktak.grocman.common.error.NotFoundException;
import de.tiktak.grocman.masterdata.domain.UnitService;
import de.tiktak.grocman.security.domain.UserAdministrationService;
import de.tiktak.grocman.security.domain.UserDirectory;
import de.tiktak.grocman.stock.api.StockClient;
import de.tiktak.grocman.stock.persistence.IdempotencyRecordRepository;
import de.tiktak.grocman.testsupport.HeldTransactions;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.MutableClock;
import de.tiktak.grocman.testsupport.MutableClockConfiguration;
import de.tiktak.grocman.testsupport.ParallelRequests;
import de.tiktak.grocman.testsupport.TestUsers;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Limit;
import org.springframework.scheduling.config.FixedDelayTask;
import org.springframework.scheduling.config.ScheduledTask;
import org.springframework.scheduling.config.ScheduledTaskHolder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/** What depends on the time of a booking request: how long its answer is kept (FM-BK-6), and FM-BK-5. */
@IntegrationTest
@Import(MutableClockConfiguration.class)
class BookingRequestRetentionIT {

    private static final Instant START = Instant.parse("2027-01-01T12:00:00Z");

    @Autowired
    private MockMvc mvc;
    @Autowired
    private JsonMapper json;
    @Autowired
    private UnitService units;
    @Autowired
    private TestUsers users;
    @Autowired
    private MutableClock clock;
    @Autowired
    private IdempotencyRecordRepository keys;
    @Autowired
    private BookingRequests requests;
    @Autowired
    private IdempotencyCleanUp cleanUp;
    @Autowired
    private List<ScheduledTaskHolder> scheduledTasks;
    @Autowired
    private UserDirectory directory;
    @Autowired
    private UserAdministrationService administration;
    @Autowired
    private PlatformTransactionManager transactionManager;

    private StockClient stock;
    private Map<String, Object> request;

    @BeforeEach
    void setUp() throws Exception {
        clock.advance(Duration.between(clock.instant(), START));
        cleanUp.run(); // records of other tests
        stock = new StockClient(mvc, json, units, users);
        request = body("lines", List.of(body("productId", id(stock.product()), "amount", 1, "unit", "g")));
    }

    private boolean isKept(String key) {
        return keys.findByUserIdAndRequestKey(stock.userId(), key).isPresent();
    }

    private void book(String key) throws Exception {
        stock.expect(stock.post(PURCHASES, request, key, stock.user()), 200);
    }

    @Test // FM-BK-6: 30 days, whoever sent the request, and without another booking of that user
    void oldAnswers_areRemovedWhoeverOwnsThem() throws Exception {
        String old = newKey();
        book(old);
        clock.advance(BookingRequests.RETENTION);
        StockClient other = new StockClient(mvc, json, units, users);
        String recent = newKey();
        other.expect(other.post(PURCHASES, request, recent, other.user()), 200);
        cleanUp.run();
        assertThat(isKept(old)).isTrue();

        clock.advance(Duration.ofSeconds(1));
        cleanUp.run();

        assertThat(isKept(old)).isFalse();
        assertThat(keys.findByUserIdAndRequestKey(other.userId(), recent)).isPresent();
    }

    @Test // FM-BK-6: nobody has to book for it
    void cleanUp_runsEveryDay() {
        assertThat(scheduledTasks.stream().flatMap(holder -> holder.getScheduledTasks().stream())
                .map(ScheduledTask::getTask)
                .filter(task -> task.toString().contains(IdempotencyCleanUp.class.getName())))
                .singleElement().isInstanceOfSatisfying(FixedDelayTask.class,
                        task -> assertThat(task.getIntervalDuration()).isEqualTo(Duration.ofDays(1)));
    }

    @Test // FM-BK-6: they go with their user; the bookings stay
    void answersOfADeletedUser_goWithTheUser() throws Exception {
        String key = newKey();
        book(key);

        administration.delete(stock.userId(), administration.get(stock.userId()).version());

        assertThat(isKept(key)).isFalse();
        assertThat(stock.expect(stock.getAs(StockClient.ENTRIES + "?productId=" + request(0), stock.user()), 200)
                .get("totalElements").asInt()).isEqualTo(1);
    }

    private Object request(int line) {
        return ((Map<?, ?>) ((List<?>) request.get("lines")).get(line)).get("productId");
    }

    /** Two old answers; the first one has the smaller id and the smaller key, in whatever order a database goes. */
    private List<Long> twoOldAnswers() throws Exception {
        book("00000000-0000-4000-8000-000000000000");
        book("ffffffff-ffff-4fff-bfff-ffffffffffff");
        clock.advance(BookingRequests.RETENTION.plusSeconds(1));
        List<Long> old = oldAnswers();
        assertThat(old).hasSize(2);
        return old;
    }

    private List<Long> oldAnswers() {
        return keys.findIdsOlderThan(stock.userId(), clock.instant().minus(BookingRequests.RETENTION),
                Limit.unlimited());
    }

    /**
     * A clean-up that is interrupted while it is under way: inside a held transaction it removes the last record at
     * once and the first one only when somebody waits for it. Whoever removes them in the other order without waiting
     * for the user meanwhile holds the first one and waits for the last: a deadlock.
     */
    private Runnable cleanUpUnderWay(long first) {
        IdempotencyRecordRepository slow = mock(IdempotencyRecordRepository.class, delegatesTo(keys));
        doAnswer(_ -> {
            beforeCommit(() -> keys.removeById(first));
            return null;
        }).when(slow).removeById(first);
        return new IdempotencyCleanUp(slow, directory, clock, transactionManager)::run;
    }

    @Test // FM-BK-6, Q-NF-2: clean-ups that run at once never wait crosswise
    void cleanUpsAtOnce_waitForEachOther() throws Exception {
        List<Long> old = twoOldAnswers();

        HeldTransactions.readCommitted(transactionManager).race(cleanUpUnderWay(old.getFirst()), cleanUp::run);

        assertThat(keys.findAllById(old)).isEmpty();
    }

    @Test // FM-BK-6, Q-NF-2: a clean-up never makes the deletion of a user fail
    void deletionOfAUserDuringACleanUp_succeeds() throws Exception {
        List<Long> old = twoOldAnswers();
        long version = administration.get(stock.userId()).version();

        HeldTransactions.readCommitted(transactionManager).race(cleanUpUnderWay(old.getFirst()),
                () -> administration.delete(stock.userId(), version));

        assertThat(keys.findAllById(old)).isEmpty();
        assertThatThrownBy(() -> administration.get(stock.userId())).isInstanceOf(NotFoundException.class);
    }

    @Test // FM-BK-6, Q-NF-2: a clean-up waits for the deletion of a user and finds nothing left to do
    void cleanUpDuringTheDeletionOfAUser_removesNothingTwice() throws Exception {
        List<Long> old = twoOldAnswers();
        long version = administration.get(stock.userId()).version();

        HeldTransactions.readCommitted(transactionManager).race(
                () -> administration.delete(stock.userId(), version), cleanUp::run);

        assertThat(keys.findAllById(old)).isEmpty();
    }

    @Test // FM-BK-6, Q-NF-2: bookings and clean-ups at the same time: all are booked, the old answers go
    void cleanUpDuringBookings_disturbsNone() throws Exception {
        for (int index = 0; index < 10; index++) {
            book(newKey());
        }
        clock.advance(BookingRequests.RETENTION.plusSeconds(1));
        List<Callable<Integer>> all = new ArrayList<>();
        for (int index = 0; index < 4; index++) {
            all.add(() -> {
                cleanUp.run();
                return 200;
            });
            all.add(() -> stock.post(PURCHASES, request, newKey(), stock.user()).andReturn().getResponse()
                    .getStatus());
        }

        assertThat(ParallelRequests.run(all)).containsOnly(200);

        assertThat(oldAnswers()).isEmpty();
    }

    private static void beforeCommit(Runnable action) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void beforeCommit(boolean readOnly) {
                action.run();
            }
        });
    }

    @Test // FM-BK-6: a repetition gets the stored bytes, also those of an older version of the application
    void storedAnswer_isReturnedUnchanged() throws Exception {
        String key = newKey();
        book(key);
        String stored = "{\"noLongerKnown\" : {\"a\":1.50},  \"transaction\":\"\u00e4\u20ac\"}";
        new TransactionTemplate(transactionManager).executeWithoutResult(_ -> keys.findByUserIdAndRequestKey(
                stock.userId(), key).orElseThrow().setAnswer(stored.getBytes(StandardCharsets.UTF_8)));

        var answer = stock.post(PURCHASES, request, key, stock.user()).andReturn().getResponse();

        assertThat(answer.getStatus()).isEqualTo(200);
        assertThat(answer.getContentAsByteArray()).isEqualTo(stored.getBytes(StandardCharsets.UTF_8));
    }

    @Test // FM-BK-5: a clock up to 5 minutes fast means now, on both sides of the limit
    void occurredAt_toleratesAFastClock() throws Exception {
        String now = clock.instant().toString();

        request.put("occurredAt", clock.instant().plus(BookingHeads.CLOCK_TOLERANCE).toString());
        assertThat(stock.expect(stock.post(PURCHASES, request, newKey(), stock.user()), 200)
                .at("/transaction/occurredAt").asString()).isEqualTo(now);
        assertThat(stock.preview(request).at("/preview/occurredAt").asString()).isEqualTo(now);

        request.put("occurredAt", clock.instant().plus(BookingHeads.CLOCK_TOLERANCE).plusNanos(1000).toString());
        stock.assertViolations(stock.post(PURCHASES, request, newKey(), stock.user()), "occurredAt:DATE_IN_FUTURE");
    }

    @Test // FM-BK-6: the answer of a repetition is read outside the transaction that failed
    void requestInsideATransaction_isRefused() {
        TransactionTemplate outer = new TransactionTemplate(transactionManager);

        assertThatThrownBy(() -> outer.execute(_ -> requests.once(newKey(), "x", "x", () -> "x")))
                .isInstanceOf(IllegalStateException.class);
    }
}
