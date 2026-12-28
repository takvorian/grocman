package de.tiktak.grocman.notification.domain;

import static de.tiktak.grocman.notification.domain.NotificationFixture.NOW;
import static de.tiktak.grocman.notification.domain.NotificationFixture.TODAY;
import static de.tiktak.grocman.stock.api.StockClient.body;
import static de.tiktak.grocman.stock.api.StockClient.id;
import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.masterdata.domain.ShippedUnit;
import de.tiktak.grocman.notification.persistence.NotificationGuardRepository;
import de.tiktak.grocman.notification.persistence.NotificationRepository;
import de.tiktak.grocman.notification.persistence.NotificationSpecifications;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.stock.api.StockClient;
import de.tiktak.grocman.testsupport.HeldTransactions;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.MutableClockConfiguration;
import de.tiktak.grocman.testsupport.ParallelRequests;
import jakarta.persistence.EntityManagerFactory;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.LongSupplier;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.PlatformTransactionManager;
import tools.jackson.databind.JsonNode;

/** What the runs report and resolve (FM-N-1, FM-CH-2, FM-CH-3): the hourly one and the one after a booking. */
@IntegrationTest
@Import({MutableClockConfiguration.class, NotificationTestData.class, NotificationFixture.class})
class NotificationRunIT {

    private static final String TIME_ZONE = "general.timeZone";

    @Autowired
    private NotificationFixture fixture;
    @Autowired
    private NotificationTestData data;
    @Autowired
    private NotificationRun run;
    @Autowired
    private NotificationViews views;
    @Autowired
    private NotificationCleanUp cleanUp;
    @Autowired
    private NotificationRepository notifications;
    @Autowired
    private NotificationGuardRepository guard;
    @Autowired
    private PlatformTransactionManager transactionManager;
    @Autowired
    private EntityManagerFactory entityManagerFactory;

    private StockClient stock;

    @BeforeEach
    void setUp() {
        stock = fixture.stock();
        fixture.reset();
    }

    @AfterEach
    void resetTimeZone() throws Exception {
        data.change(body(TIME_ZONE, null));
    }

    @Test // FM-N-1, FM-CH-2: reported once, whichever run comes next; the details are those of the entry
    void toChill_isReportedOnceAfterThePurchase() throws Exception {
        JsonNode product = stock.product();

        JsonNode entry = fixture.buyToChill(product);
        fixture.runAll();
        fixture.buy(product, 1);

        Notification notification = fixture.only(product);
        assertThat(notification.getType()).isEqualTo(NotificationType.TO_CHILL);
        assertThat(notification.getStockEntryId()).isEqualTo(id(entry));
        assertThat(notification.getCreatedAt()).isEqualTo(NOW);
        assertThat(notification.getResolvedAt()).isNull();
        assertThat(notification.getMailedAt()).isNull();
    }

    @Test // FM-CH-2, FM-CH-3, FM-N-1: cooled it is resolved; back in a warm place it is reported anew
    void toChill_isResolvedByChillingAndRevivedByMovingBack() throws Exception {
        JsonNode product = stock.product();
        JsonNode entry = fixture.buyToChill(product);

        fixture.at(NOW.plusSeconds(60));
        fixture.move(entry, fixture.location("COOLING"));
        assertThat(fixture.only(product).getResolvedAt()).isEqualTo(NOW.plusSeconds(60));

        fixture.move(entry, fixture.location("NORMAL"));
        assertThat(fixture.reported(product)).containsExactly("-TO_CHILL", "TO_CHILL");

        fixture.move(entry, fixture.location("FREEZER"));
        fixture.runAll();
        assertThat(fixture.reported(product)).containsExactly("-TO_CHILL", "-TO_CHILL");
    }

    @Test // FM-N-1, FM-BK-16: a corrected day changes what is so, in both directions
    void correctionOfTheDay_reportsAndResolves() throws Exception {
        JsonNode product = stock.product();
        JsonNode entry = fixture.buy(product, 100);
        assertThat(fixture.reported(product)).isEmpty();

        fixture.correct(entry, "chillFrom", TODAY.toString());
        assertThat(fixture.reported(product)).containsExactly("TO_CHILL");

        fixture.correct(entry, "chillFrom", TODAY.plusDays(100).toString());
        assertThat(fixture.reported(product)).containsExactly("-TO_CHILL");
    }

    @Test // FM-N-1, FM-S-3: near its date, then past it: the first is resolved, the second is another notification
    void expiring_becomesExpired() throws Exception {
        JsonNode product = stock.product();
        fixture.buy(product, 100, "dueDate", TODAY.toString());
        assertThat(fixture.reported(product)).containsExactly("EXPIRING");

        Instant tomorrow = NOW.plus(Duration.ofDays(1));
        fixture.at(tomorrow);
        fixture.runAll();
        fixture.runAll();

        assertThat(fixture.reported(product)).containsExactly("-EXPIRING", "EXPIRED");
        assertThat(fixture.of(product).getFirst().getResolvedAt()).isEqualTo(tomorrow);
        fixture.consume(product, 100);
        assertThat(fixture.reported(product)).as("used up").containsExactly("-EXPIRING", "-EXPIRED");
    }

    @Test // Q-NF-5, FM-N-1: the day ends at midnight of the installation, not of UTC or the JVM
    void dayOfTheInstallation_decides() throws Exception {
        data.change(Map.of(TIME_ZONE, "America/New_York"));
        JsonNode product = stock.product();
        fixture.buy(product, 100, "dueDate", TODAY.toString());

        fixture.at(Instant.parse("2026-03-12T03:59:59Z"));
        fixture.runAll();
        assertThat(fixture.reported(product)).containsExactly("EXPIRING");

        fixture.at(Instant.parse("2026-03-12T04:00:00Z"));
        fixture.runAll();
        assertThat(fixture.reported(product)).containsExactly("-EXPIRING", "EXPIRED");
    }

    @Test // FM-N-1: below the minimum after a consumption, resolved by its reversal and by restocking
    void belowMinimum_isResolvedByReversalAndByRestocking() throws Exception {
        JsonNode product = stock.product("minStockAmount", 100);
        fixture.buy(product, 100);
        assertThat(fixture.reported(product)).isEmpty();

        JsonNode consumption = fixture.consume(product, 1);
        assertThat(fixture.only(product).getStockEntryId()).isNull();
        assertThat(fixture.reported(product)).containsExactly("BELOW_MIN");
        fixture.reverse(consumption);
        assertThat(fixture.reported(product)).containsExactly("-BELOW_MIN");

        fixture.consume(product, 50);
        fixture.buy(product, 50);
        assertThat(fixture.reported(product)).containsExactly("-BELOW_MIN", "-BELOW_MIN");
    }

    @Test // FM-P-6, FM-N-1: the initial stock of a new product is a booking like any other
    void initialStock_isFollowedByTheRunAfterBookings() throws Exception {
        JsonNode product = stock.expect(stock.post(StockClient.PRODUCTS, body("name", StockClient.unique("Product"),
                "stockUnitId", stock.unit(ShippedUnit.GRAM), "defaultLocationId", id(stock.location()),
                "minStockAmount", 200, "initialStock", List.of(body("amount", 100, "chillFrom", TODAY.toString()))),
                null, stock.userWith(Permission.MASTERDATA_WRITE, Permission.STOCK_BOOK)), 201);

        fixture.runAfterBookings();

        assertThat(fixture.reported(product)).containsExactlyInAnyOrder("TO_CHILL", "BELOW_MIN");
    }

    /** Changes the stock unit to kilogram; {@code more} are other changes. */
    private void restock(JsonNode product, Object... more) throws Exception {
        Map<String, Object> change = body("id", id(product), "version", stock.master(StockClient.PRODUCTS + "/"
                + id(product)).get("version"), "stockUnitId", stock.unit(ShippedUnit.KILOGRAM));
        change.putAll(body(more));
        stock.patchMaster(StockClient.PRODUCTS, body("products", List.of(change)));
    }

    @Test // FM-U-6, FM-N-1: another stock unit is no booking: what was said stays and is shown in the new unit
    void changedStockUnit_keepsWhatWasReported() throws Exception {
        JsonNode product = stock.product("minStockAmount", 200);
        fixture.buy(product, 100, "chillFrom", TODAY.toString());
        List<Long> reported = fixture.of(product).stream().map(Notification::getId).toList();

        restock(product);
        fixture.runAfterBookings();
        fixture.runAll();

        assertThat(fixture.of(product)).allMatch(Notification::isOpen).extracting(Notification::getId)
                .isEqualTo(reported);
        assertThat(views.of(fixture.of(product))).filteredOn(view -> view.lowStock() != null).singleElement()
                .satisfies(view -> assertThat(view.lowStock().minimum().amount()).isEqualByComparingTo("0.2"));
    }

    @Test // FM-U-6, FM-N-1: a minimum sent with it is another minimum, which the hourly run compares as ever
    void changedStockUnitWithAnotherMinimum_isSeenByTheHourlyRun() throws Exception {
        JsonNode product = stock.product("minStockAmount", 200);
        fixture.buy(product, 100);
        restock(product, "minStockAmount", new BigDecimal("0.05"));

        fixture.runAfterBookings();
        assertThat(fixture.reported(product)).containsExactly("BELOW_MIN");
        fixture.runAll();
        assertThat(fixture.reported(product)).containsExactly("-BELOW_MIN");
    }

    @Test // FM-P-2, FM-N-1: a booking of a child product also concerns the minimum of its parent
    void bookingOfAChild_resolvesTheMinimumOfItsParent() throws Exception {
        JsonNode parent = stock.product("minStockAmount", 100);
        JsonNode child = stock.product("parentProductId", id(parent));
        fixture.runAll();
        assertThat(fixture.reported(parent)).containsExactly("BELOW_MIN");

        fixture.buy(child, 100);

        assertThat(fixture.reported(parent)).containsExactly("-BELOW_MIN");
    }

    @Test // FM-N-1: the reversal of the purchase that caused it resolves what was said about the entry
    void reversalOfThePurchase_resolves() throws Exception {
        JsonNode product = stock.product();
        JsonNode purchase = stock.purchase("productId", id(product), "amount", 5, "unit", "g", "dueDate",
                TODAY.toString(), "chillFrom", TODAY.toString());
        fixture.runAfterBookings();
        assertThat(fixture.reported(product)).containsExactlyInAnyOrder("EXPIRING", "TO_CHILL");

        fixture.reverse(purchase);

        assertThat(fixture.reported(product)).containsExactlyInAnyOrder("-EXPIRING", "-TO_CHILL");
    }

    @Test // D60: past its use-by date stock does not count towards the minimum; a dish has none and never runs out
    void useByDateAndDishes_followTheRulesOfTheStatus() throws Exception {
        JsonNode food = stock.product("minStockAmount", 100, "dueType", "USE_BY");
        fixture.buy(food, 100, "dueDate", TODAY.minusDays(1).toString());
        JsonNode dish = stock.product("kind", "DISH");
        fixture.buy(dish, 100);
        fixture.consume(dish, 100);

        fixture.runAll();

        assertThat(fixture.reported(food)).containsExactlyInAnyOrder("EXPIRED", "BELOW_MIN");
        assertThat(fixture.reported(dish)).isEmpty();
    }

    @Test // D35: nothing ever expires that never expires
    void neverExpires_isNeverReported() throws Exception {
        JsonNode product = stock.product("neverExpires", true);
        fixture.buy(product, 100);

        fixture.at(NOW.plus(Duration.ofDays(3650)));
        fixture.runAll();

        assertThat(fixture.reported(product)).isEmpty();
    }

    @Test // FM-N-1: what no booking causes is found by the hourly run: another minimum, a product no longer used
    void changesOfTheProduct_areFoundByTheHourlyRun() throws Exception {
        JsonNode product = stock.product("minStockAmount", 100);
        fixture.runAll();
        assertThat(fixture.reported(product)).containsExactly("BELOW_MIN");

        JsonNode changed = patch(product, "minStockAmount", 0);
        fixture.runAll();
        assertThat(fixture.reported(product)).containsExactly("-BELOW_MIN");

        changed = patch(changed, "minStockAmount", 10);
        fixture.runAll();
        patch(changed, "active", false);
        fixture.runAll();
        assertThat(fixture.reported(product)).containsExactly("-BELOW_MIN", "-BELOW_MIN");
    }

    private JsonNode patch(JsonNode product, String property, Object value) throws Exception {
        long id = id(product);
        stock.patchMaster(StockClient.PRODUCTS, body("products", List.of(body("id", id, "version",
                stock.master(StockClient.PRODUCTS + "/" + id).get("version").asLong(), property, value))));
        return stock.master(StockClient.PRODUCTS + "/" + id);
    }

    @Test // FM-N-1: a run that fails after a booking takes nothing from the booking; the hourly run makes up for it
    void failingRun_leavesTheBookingAndIsMadeUpFor() throws Exception {
        JsonNode product = stock.product();
        guard.deleteAll();
        JsonNode entry;
        try {
            entry = fixture.buyToChill(product);
            fixture.runAll();
        } finally {
            guard.save(new NotificationGuard());
        }
        assertThat(stock.entry(id(entry)).at("/stockAmount/amount").asInt()).isEqualTo(100);
        assertThat(fixture.reported(product)).isEmpty();

        fixture.runAll();

        assertThat(fixture.reported(product)).containsExactly("TO_CHILL");
    }

    @Test // FM-N-1: the second run waits for the first and then knows what it reported
    void overlappingRuns_reportOnce() throws Exception {
        JsonNode product = stock.product();
        stock.purchase("productId", id(product), "amount", 5, "unit", "g", "chillFrom", TODAY.toString());

        HeldTransactions.readCommitted(transactionManager).race(run::compareAll,
                () -> run.compare(List.of(id(product))));

        assertThat(fixture.reported(product)).containsExactly("TO_CHILL");
    }

    @Test // FM-N-1: a resolution is not lost to a run that has read the stock before the booking
    void bookingDuringARun_isResolvedByItsOwnRun() throws Exception {
        JsonNode product = stock.product();
        JsonNode bought = stock.purchase("productId", id(product), "amount", 5, "unit", "g", "chillFrom",
                TODAY.toString()).at("/entries/0");
        JsonNode cooled = fixture.location("COOLING");

        HeldTransactions.readCommitted(transactionManager).race(run::compareAll, () -> move(bought, cooled));

        assertThat(fixture.reported(product)).containsExactly("-TO_CHILL");
    }

    private void move(JsonNode entry, JsonNode location) {
        try {
            fixture.move(entry, location);
        } catch (Exception failed) {
            throw new IllegalStateException(failed);
        }
    }

    @Test // FM-N-1
    void manyRunsAtOnce_reportOnce() throws Exception {
        JsonNode product = stock.product();
        stock.purchase("productId", id(product), "amount", 5, "unit", "g", "chillFrom", TODAY.toString());

        ParallelRequests.run(4, () -> {
            run.compareAll();
            return null;
        });

        assertThat(fixture.reported(product)).containsExactly("TO_CHILL");
    }

    @Test // Q-NF-1, FM-N-1: as many statements for thirty new and resolved notifications as for two
    void run_loadsNothingPerEntry() throws Exception {
        fixture.runAll();
        run.compareAll(); // the sequence is drawn in blocks: start with some left
        long few = Math.min(statementsFor(2), statementsFor(2));
        long many = Math.min(statementsFor(30), statementsFor(30));

        assertThat(many).isBetween(few - 1, few + 1);
    }

    /** Of a run that reports {@code count} entries, and of the next one, which resolves them. */
    private long statementsFor(int count) throws Exception {
        JsonNode product = stock.product();
        for (int index = 0; index < count; index++) {
            stock.purchase("productId", id(product), "amount", 5, "unit", "g", "chillFrom", TODAY.toString());
        }
        long statements = statementsOf(() -> {
            run.compareAll();
            return fixture.of(product).size();
        });
        assertThat(fixture.of(product)).hasSize(count).allMatch(Notification::isOpen);
        stock.expect(stock.post("/api/v1/stock/consumptions", body("lines", List.of(body("productId", id(product),
                "amount", 5 * count, "unit", "g"))), StockClient.newKey(), stock.user()), 200);
        statements += statementsOf(() -> {
            run.compare(List.of(id(product)));
            return 0;
        });
        assertThat(fixture.of(product)).hasSize(count).noneMatch(Notification::isOpen);
        return statements;
    }

    private long statementsOf(LongSupplier action) {
        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.setStatisticsEnabled(true);
        try {
            statistics.clear();
            action.getAsLong();
            return statistics.getPrepareStatementCount();
        } finally {
            statistics.setStatisticsEnabled(false);
        }
    }

    @Test // FM-CH-3, FM-BK-15: a part that spoils sooner in its new state is to chill; another action resolves it
    void stateChange_reportsTheNewEntryAndResolves() throws Exception {
        JsonNode product = stock.product("chillMode", "DAYS_BEFORE_DUE", "chillDays", 10);
        JsonNode raw = fixture.buy(product, 100, "dueDate", TODAY.plusDays(100).toString());
        assertThat(fixture.reported(product)).isEmpty();

        JsonNode cooked = fixture.changeState(raw, body("amount", 40, "unit", "g"), "dueMode", "REPLACE", "dueDays",
                9);
        assertThat(id(cooked)).isNotEqualTo(id(raw));
        assertThat(fixture.reported(product)).containsExactly("TO_CHILL");
        assertThat(fixture.only(product).getStockEntryId()).isEqualTo(id(cooked));

        fixture.changeState(cooked, Map.of(), "dueMode", "REPLACE", "dueDays", 90, "fromStateId",
                cooked.at("/state/id").asLong());
        assertThat(fixture.reported(product)).containsExactly("-TO_CHILL");
    }

    @Test // FM-N-1, FM-BK-14: a merge closes the entries poured into another one, which resolves what was said of them
    void merge_resolvesWhatItCloses() throws Exception {
        JsonNode product = stock.product();
        JsonNode target = fixture.buyToChill(product);
        JsonNode second = fixture.buyToChill(product);
        JsonNode third = fixture.buyToChill(product);

        fixture.merge(target, second, third);

        assertThat(fixture.reported(product)).containsExactly("TO_CHILL", "-TO_CHILL", "-TO_CHILL");
        assertThat(fixture.of(product).getFirst().getStockEntryId()).isEqualTo(id(target));
    }

    @Test // FM-N: a notification keeps no product from being deleted; the next run resolves it, the clean-up takes it
    void deletedProduct_isResolvedByTheNextRun() throws Exception {
        JsonNode product = stock.product("minStockAmount", 100);
        fixture.runAll();
        long reported = fixture.only(product).getId();

        assertThat(stock.deleteMaster(StockClient.PRODUCTS, stock.master(StockClient.PRODUCTS + "/" + id(product)))
                .andReturn().getResponse().getStatus()).isEqualTo(204);

        assertThat(fixture.reported(product)).containsExactly("BELOW_MIN");
        assertThat(views.of(notifications.findAllById(List.of(reported)))).as("shown and mailed nowhere").isEmpty();
        fixture.runAll();
        assertThat(fixture.reported(product)).containsExactly("-BELOW_MIN");

        fixture.at(NOW.plus(NotificationCleanUp.RETENTION).plusSeconds(1));
        cleanUp.run();
        assertThat(notifications.existsById(reported)).isFalse();
    }

    @Test // FM-N: nor does one show a row with holes whose entry cannot be read
    void missingEntry_isShownNowhere() throws Exception {
        JsonNode product = stock.product();
        Notification orphan = notifications.save(new Notification(new NotificationEvent(NotificationType.EXPIRED,
                id(product), Long.MAX_VALUE)));

        assertThat(views.of(List.of(orphan))).isEmpty();
        assertThat(notifications.findAll(NotificationSpecifications.matching(new NotificationFilter(1,
                Set.of(NotificationType.values()), null, false)))).noneMatch(one ->
                        one.getId().equals(orphan.getId()));
    }
}
