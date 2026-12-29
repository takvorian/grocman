package de.tiktak.grocman.stock.domain;

import static de.tiktak.grocman.stock.api.StockClient.TRANSACTIONS;
import static de.tiktak.grocman.stock.api.StockClient.decimal;
import static de.tiktak.grocman.stock.api.StockClient.id;
import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.common.domain.BookingType;
import de.tiktak.grocman.masterdata.domain.ShippedUnit;
import de.tiktak.grocman.masterdata.domain.UnitService;
import de.tiktak.grocman.stock.api.StockClient;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.TestUsers;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntFunction;
import java.util.function.IntPredicate;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The journal with 40,000 bookings (FM-BK-18, Q-NF-1): the right rows, counts and sums, as many statements as for a
 * few, and the limit of the export. It measures no times. The rows are written with SQL, because booking them one by
 * one would take minutes; they have ids far above those of the sequences and are removed afterwards.
 */
@IntegrationTest
class JournalVolumeIT {

    private static final int PRODUCTS = 4;
    private static final int BOOKINGS = PRODUCTS * JournalExportService.MAX_ROWS;
    private static final int PER_INSERT = 1_000;
    private static final long FIRST_ID = 1_000_000_000_000L;
    private static final int PAGE = 25;
    /** One booking a minute from here on: nearly 28 days, a whole year apart from other tests. */
    private static final Instant START = Instant.parse("2019-02-01T00:00:00Z");
    private static final List<BookingType> TYPES = List.of(BookingType.CONSUME, BookingType.SPOIL,
            BookingType.CONSUME, BookingType.PURCHASE, BookingType.TRANSFER);

    @Autowired
    private MockMvc mvc;
    @Autowired
    private JsonMapper json;
    @Autowired
    private UnitService units;
    @Autowired
    private TestUsers users;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private StockLedger ledger;
    @Autowired
    private EntityManager entityManager;
    @Autowired
    private EntityManagerFactory entityManagerFactory;
    @Autowired
    private PlatformTransactionManager transactionManager;

    private StockClient stock;
    private final List<Long> products = new ArrayList<>();
    private final List<Long> entries = new ArrayList<>();
    private long location;

    @BeforeEach
    void bookALot() throws Exception {
        stock = new StockClient(mvc, json, units, users);
        location = id(stock.location());
        for (int index = 0; index < PRODUCTS; index++) {
            JsonNode product = stock.product();
            products.add(id(product));
            entries.add(id(stock.entryOf(product, 100, 1)));
        }
        long gram = stock.unit(ShippedUnit.GRAM);
        insert("stock_transaction (id, version, created_at, updated_at, booking_type, occurred_at, source, user_id)",
                index -> "(%d, 0, '%s', '%s', '%s', '%s', '%s', %s)".formatted(FIRST_ID + index, time(index),
                        time(index), type(index), time(index), index % 7 == 0 ? "ANDROID" : "WEB",
                        index % 3 == 0 ? "NULL" : Long.toString(stock.userId())));
        insert("stock_booking (id, version, created_at, updated_at, transaction_id, product_id, stock_entry_id, "
                        + "entry_created, amount, unit_id, amount_old, opened_old, location_from_id, amount_new, "
                        + "opened_new, location_to_id, price_per_unit_new)",
                index -> "(%d, 0, '%s', '%s', %d, %d, %d, FALSE, %s, %d, 1, FALSE, %d, 1, FALSE, %d, %s)".formatted(
                        FIRST_ID + index, time(index), time(index), FIRST_ID + index, products.get(index % PRODUCTS),
                        entries.get(index % PRODUCTS), amount(index).toPlainString(), gram, location, location,
                        index % 11 == 0 ? "NULL" : price(index).toPlainString()));
    }

    @AfterEach
    void removeThem() {
        jdbc.update("delete from stock_booking where id >= ?", FIRST_ID);
        jdbc.update("delete from stock_transaction where id >= ?", FIRST_ID);
    }

    private void insert(String table, IntFunction<String> row) {
        for (int start = 0; start < BOOKINGS; start += PER_INSERT) {
            jdbc.update("insert into " + table + " values " + IntStream.range(start, start + PER_INSERT)
                    .mapToObj(row).collect(Collectors.joining(", ")));
        }
    }

    private static Instant at(int index) {
        return START.plus(index, ChronoUnit.MINUTES);
    }

    /** As a literal of every database, in UTC as the application stores it. */
    private static String time(int index) {
        return at(index).toString().replace('T', ' ').replace("Z", "");
    }

    private static BookingType type(int index) {
        return TYPES.get(index % TYPES.size());
    }

    private static BigDecimal amount(int index) {
        BigDecimal amount = new BigDecimal(index % 13 + 1).movePointLeft(4);
        return type(index) == BookingType.PURCHASE ? amount : amount.negate();
    }

    private static BigDecimal price(int index) {
        return new BigDecimal("0.3333333333333333").add(new BigDecimal(index % 5));
    }

    private JsonNode get(String path) throws Exception {
        return stock.expect(stock.getAs(TRANSACTIONS + path, stock.user()), 200);
    }

    private String period(int from, int before) {
        return "?locationId=" + location + "&size=" + PAGE + "&from=" + at(from) + "&before=" + at(before);
    }

    /** The first page and the number of rows are what the same condition finds among the numbers of the bookings. */
    private void assertFound(String query, int from, int before, IntPredicate condition) throws Exception {
        List<Long> expected = IntStream.range(from, before).filter(condition)
                .mapToObj(index -> FIRST_ID + index).toList().reversed();
        JsonNode page = get(period(from, before) + query);
        List<Long> found = new ArrayList<>();
        page.get("content").forEach(row -> found.add(id(row)));
        assertThat(page.get("totalElements").asInt()).as(query).isEqualTo(expected.size());
        assertThat(found).as(query).isEqualTo(expected.subList(0, Math.min(PAGE, expected.size())));
    }

    private void assertSum(JsonNode total, BookingType type, int from, int before) {
        List<Integer> counted = IntStream.range(from, before).filter(index -> type(index) == type).boxed().toList();
        BigDecimal amount = counted.stream().map(JournalVolumeIT::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal value = counted.stream().filter(index -> index % 11 != 0)
                .map(index -> amount(index).multiply(price(index))).reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(decimal(total.at("/amounts/0/amount"))).isEqualByComparingTo(amount.abs());
        assertThat(decimal(total.get("value"))).isEqualByComparingTo(value.abs().setScale(4, RoundingMode.HALF_UP));
        assertThat(total.get("rowsWithoutPrice").asLong())
                .isEqualTo(counted.stream().filter(index -> index % 11 == 0).count());
    }

    private long statementsOf(String path) throws Exception {
        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.setStatisticsEnabled(true);
        try {
            statistics.clear();
            stock.expect(stock.getAs(TRANSACTIONS + path, stock.user()), 200);
            return statistics.getPrepareStatementCount();
        } finally {
            statistics.setStatisticsEnabled(false);
        }
    }

    @Test // FM-BK-18, Q-NF-1
    void manyBookings_areFoundCountedAddedUpAndExported() throws Exception {
        assertFound("", 0, BOOKINGS, _ -> true);
        assertFound("&type=SPOIL&type=PURCHASE", 1_000, 30_000, index -> type(index) == BookingType.SPOIL
                || type(index) == BookingType.PURCHASE);
        assertFound("&productId=" + products.get(2), 5_000, 5_100, index -> index % PRODUCTS == 2);
        assertFound("&userId=" + stock.userId() + "&source=ANDROID", 0, BOOKINGS,
                index -> index % 3 != 0 && index % 7 == 0);
        assertFound("&reversed=false&reversal=false&type=CONSUME", 39_000, BOOKINGS,
                index -> type(index) == BookingType.CONSUME);

        JsonNode totals = get("/totals" + period(777, 33_333));
        assertSum(totals.get("consumption"), BookingType.CONSUME, 777, 33_333);
        assertSum(totals.get("spoilage"), BookingType.SPOIL, 777, 33_333);
        assertSum(totals.at("/receipts"), BookingType.PURCHASE, 777, 33_333);

        assertThat(statementsOf(period(0, BOOKINGS))).as("the whole list").isEqualTo(statementsOf(period(0, 30)));
        assertThat(statementsOf("/totals" + period(0, BOOKINGS))).isEqualTo(statementsOf("/totals" + period(0, 30)));

        String all = "/export?locationId=" + location + "&productId=" + products.get(1);
        byte[] file = stock.getAs(TRANSACTIONS + all, stock.user()).andReturn().getResponse().getContentAsByteArray();
        List<String> lines = new String(file, StandardCharsets.UTF_8).lines().toList();
        assertThat(lines).hasSize(JournalExportService.MAX_ROWS + 1);
        assertThat(lines.get(1)).startsWith(Long.toString(FIRST_ID + BOOKINGS - 3));
        assertThat(lines.getLast()).startsWith(Long.toString(FIRST_ID + 1));

        new LedgerActions(ledger, entityManager, transactionManager).openAndMove(entries.get(1), location);
        JsonNode problem = stock.assertProblem(stock.getAs(TRANSACTIONS + all, stock.user()), 422,
                "JOURNAL_EXPORT_TOO_LARGE");
        assertThat(problem.get("detail").asString()).containsPattern("10[.,]?000");
    }
}
