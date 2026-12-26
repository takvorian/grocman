package de.tiktak.grocman.stock.domain;

import static de.tiktak.grocman.stock.api.StockClient.PURCHASES;
import static de.tiktak.grocman.stock.api.StockClient.STOCK_USER;
import static de.tiktak.grocman.stock.api.StockClient.body;
import static de.tiktak.grocman.stock.api.StockClient.id;
import static de.tiktak.grocman.stock.api.StockClient.newKey;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.tiktak.grocman.masterdata.domain.UnitService;
import de.tiktak.grocman.stock.api.StockClient;
import de.tiktak.grocman.stock.persistence.IdempotencyRecordRepository;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.MutableClock;
import de.tiktak.grocman.testsupport.MutableClockConfiguration;
import de.tiktak.grocman.testsupport.TestUsers;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Limit;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/** How long the answer of a booking request is kept (FM-BK-6). */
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
    private MutableClock clock;
    @Autowired
    private IdempotencyRecordRepository keys;
    @Autowired
    private BookingRequests requests;
    @Autowired
    private PlatformTransactionManager transactionManager;

    private StockClient stock;
    private Map<String, Object> request;

    @BeforeEach
    void setUp() throws Exception {
        clock.advance(Duration.between(clock.instant(), START));
        new TransactionTemplate(transactionManager).executeWithoutResult(_ -> keys.deleteByIds(
                keys.findIdsOlderThan(TestUsers.SYNTHETIC_USER_ID, START, Limit.unlimited()))); // of other tests
        stock = new StockClient(mvc, json, units);
        request = body("lines", List.of(body("productId", id(stock.product()), "amount", 1, "unit", "g")));
    }

    private boolean isKept(String key) {
        return keys.findByUserIdAndRequestKey(TestUsers.SYNTHETIC_USER_ID, key).isPresent();
    }

    private void book(String key) throws Exception {
        stock.expect(stock.post(PURCHASES, request, key, STOCK_USER), 200);
    }

    @Test // FM-BK-6: the table does not grow without limit
    void oldKeys_areRemovedByTheNextBooking() throws Exception {
        String old = newKey();
        book(old);
        clock.advance(BookingRequests.RETENTION);
        String recent = newKey();
        book(recent);
        assertThat(isKept(old)).isTrue();

        clock.advance(Duration.ofSeconds(1));
        book(newKey());

        assertThat(isKept(old)).isFalse();
        assertThat(isKept(recent)).isTrue();
    }

    @Test // FM-BK-6: the answer of a repetition is read outside the transaction that failed
    void requestInsideATransaction_isRefused() {
        TransactionTemplate outer = new TransactionTemplate(transactionManager);

        assertThatThrownBy(() -> outer.execute(_ -> requests.once(newKey(), "x", "x", String.class, () -> "x")))
                .isInstanceOf(IllegalStateException.class);
    }
}
