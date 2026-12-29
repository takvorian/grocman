package de.tiktak.grocman.notification.api;

import static de.tiktak.grocman.notification.domain.NotificationFixture.NOW;
import static de.tiktak.grocman.notification.domain.NotificationFixture.TODAY;
import static de.tiktak.grocman.stock.api.StockClient.body;
import static de.tiktak.grocman.stock.api.StockClient.id;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import de.tiktak.grocman.notification.domain.NotificationFixture;
import de.tiktak.grocman.notification.domain.NotificationTestData;
import de.tiktak.grocman.notification.persistence.NotificationReadRepository;
import de.tiktak.grocman.security.domain.AuthenticatedUser;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.stock.api.StockClient;
import de.tiktak.grocman.testsupport.HeldTransactions;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.MutableClockConfiguration;
import de.tiktak.grocman.testsupport.ParallelRequests;
import de.tiktak.grocman.testsupport.TestSession;
import de.tiktak.grocman.testsupport.TestToken;
import de.tiktak.grocman.testsupport.TestUsers;
import jakarta.persistence.EntityManagerFactory;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.stream.LongStream;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.PlatformTransactionManager;
import tools.jackson.databind.JsonNode;

/** The notifications of the signed-in user (API-SYS, W00.5, FM-CH-4): the list and what has been read. */
@IntegrationTest
@Import({MutableClockConfiguration.class, NotificationTestData.class, NotificationFixture.class})
class NotificationsIT {

    private static final String PATH = "/api/v1/notifications";
    private static final String READ_ALL = PATH + "/read";
    private static final String UNKNOWN = PATH + "/999999999/read";

    @Autowired
    private MockMvc mvc;
    @Autowired
    private NotificationFixture fixture;
    @Autowired
    private NotificationTestData data;
    @Autowired
    private TestUsers users;
    @Autowired
    private NotificationReadRepository reads;
    @Autowired
    private PlatformTransactionManager transactionManager;
    @Autowired
    private EntityManagerFactory entityManagerFactory;

    private StockClient stock;
    private RequestPostProcessor anna;
    private RequestPostProcessor ben;

    @BeforeEach
    void setUp() {
        data.resetSettings();
        stock = fixture.stock();
        fixture.reset();
        anna = reader();
        ben = reader();
    }

    @AfterEach
    void restore() {
        data.resetSettings();
        fixture.reset();
    }

    private RequestPostProcessor reader() {
        return TestUsers.as(users.existing(Permission.STOCK_READ));
    }

    private JsonNode list(RequestPostProcessor user, String parameters) throws Exception {
        return stock.expect(stock.getAs(PATH + "?" + parameters, user), 200);
    }

    private static List<String> types(JsonNode page) {
        return page.get("content").valueStream().map(one -> one.get("type").asString()).toList();
    }

    private static List<Long> ids(JsonNode page) {
        return page.get("content").valueStream().map(StockClient::id).toList();
    }

    private ResultActions read(long id, RequestPostProcessor user) throws Exception {
        return stock.post(PATH + "/" + id + "/read", body(), null, user);
    }

    // --- content -----------------------------------------------------------------------------------------------

    @Test // API-SYS, FM-CH-4: what the quick action and the row need; the consume location cools, so it is offered
    void toChill_namesTheEntryAndTheTargetLocation() throws Exception {
        JsonNode cooled = fixture.location("COOLING");
        JsonNode product = stock.product("consumeLocationId", id(cooled));
        JsonNode entry = fixture.buyToChill(product);

        JsonNode shown = list(anna, "").at("/content/0");

        assertThat(shown.get("type").asString()).isEqualTo("TO_CHILL");
        assertThat(shown.get("createdAt").asString()).isEqualTo(NOW.toString());
        assertThat(shown.has("resolvedAt")).isFalse();
        assertThat(shown.get("read").asBoolean()).isFalse();
        assertThat(shown.at("/product/id").asLong()).isEqualTo(id(product));
        assertThat(shown.at("/product/name")).isEqualTo(product.get("name"));
        assertThat(id(shown.get("stockEntry"))).isEqualTo(id(entry));
        assertThat(shown.at("/stockEntry/version").asLong()).isZero();
        assertThat(shown.at("/stockEntry/amount").asInt()).isEqualTo(100);
        assertThat(shown.at("/stockEntry/unit/abbreviation").asString()).isEqualTo("g");
        assertThat(shown.at("/stockEntry/location/id")).isEqualTo(entry.at("/location/id"));
        assertThat(shown.at("/stockEntry/chillFrom").asString()).isEqualTo(TODAY.toString());
        assertThat(shown.at("/stockEntry").has("dueDate")).isFalse();
        assertThat(shown.at("/targetLocation/id").asLong()).isEqualTo(id(cooled));
        assertThat(shown.at("/targetLocation/name")).isEqualTo(cooled.get("name"));
        assertThat(shown.has("minimumStock")).isFalse();

        fixture.move(entry, cooled);
        assertThat(list(anna, "").get("totalElements").asInt()).isZero();
    }

    @ParameterizedTest // FM-N, FM-S-3: whether the date is a use-by or a best-before date, as in the stock overview
    @CsvSource({"USE_BY", "BEST_BEFORE"})
    void dueDate_isNamedWithItsMeaning(String dueType) throws Exception {
        JsonNode product = stock.product("dueType", dueType);
        JsonNode entry = fixture.buy(product, 1, "dueDate", TODAY.toString());

        JsonNode shown = list(anna, "").at("/content/0");

        assertThat(id(shown.get("stockEntry"))).isEqualTo(id(entry));
        assertThat(shown.at("/stockEntry/dueDate").asString()).isEqualTo(TODAY.toString());
        assertThat(shown.at("/stockEntry/dueType").asString()).isEqualTo(dueType);
        assertThat(stock.expect(stock.getAs("/api/v1/stock?stockEntryId=" + id(entry), anna), 200)
                .at("/content/0/entries/0/dueType").asString()).isEqualTo(dueType);
    }

    @ParameterizedTest // FM-CH-4: no other consume location is offered, the client asks for one
    @CsvSource({"NORMAL, true", "FREEZER, true", "COOLING, false"})
    void otherConsumeLocations_areNoTarget(String type, boolean active) throws Exception {
        JsonNode location = fixture.location(type);
        fixture.buyToChill(stock.product("consumeLocationId", id(location)));
        if (!active) {
            stock.putMaster("/api/v1/locations/" + id(location), body("name", location.get("name").asString(), "type",
                    type, "active", false, "version", location.get("version").asLong()));
        }

        JsonNode shown = list(anna, "").at("/content/0");

        assertThat(shown.get("type").asString()).isEqualTo("TO_CHILL");
        assertThat(shown.has("targetLocation")).isFalse();
    }

    @Test // API-SYS, FM-S-3: the minimum, what is there and what is missing
    void belowMinimum_saysWhatIsMissing() throws Exception {
        JsonNode product = stock.product("minStockAmount", 100);
        fixture.buy(product, 40);

        JsonNode shown = list(anna, "").at("/content/0");

        assertThat(shown.get("type").asString()).isEqualTo("BELOW_MIN");
        assertThat(shown.has("stockEntry")).isFalse();
        assertThat(shown.has("targetLocation")).isFalse();
        assertThat(shown.at("/minimumStock/amount").asInt()).isEqualTo(100);
        assertThat(shown.at("/minimumStock/available").asInt()).isEqualTo(40);
        assertThat(shown.at("/minimumStock/missing").asInt()).isEqualTo(60);
        assertThat(shown.at("/minimumStock/unit/abbreviation").asString()).isEqualTo("g");
        assertThat(shown.at("/minimumStock/incomplete").asBoolean()).isFalse();
    }

    // --- which ones ----------------------------------------------------------------------------------------------

    @Test // API-SYS, FM-N-3: since also tells what is resolved; without it only what is open is shown
    void since_alsoNamesWhatWasResolved() throws Exception {
        JsonNode product = stock.product();
        fixture.buyToChill(product);
        fixture.at(NOW.plusSeconds(60));
        fixture.buy(stock.product(), 1, "dueDate", TODAY.toString());
        fixture.at(NOW.plusSeconds(120));
        fixture.consume(product, 100);

        assertThat(types(list(anna, ""))).containsExactly("EXPIRING");
        assertThat(types(list(anna, "since=" + NOW))).containsExactly("EXPIRING", "TO_CHILL");
        JsonNode resolved = list(anna, "since=" + NOW.plusSeconds(120)).get("content");
        assertThat(resolved).hasSize(1);
        assertThat(resolved.get(0).get("resolvedAt").asString()).isEqualTo(NOW.plusSeconds(120).toString());
        assertThat(resolved.at("/0/stockEntry/amount").asInt()).isZero();
        assertThat(resolved.at("/0/stockEntry").has("closedAt")).as("closed entry").isTrue();
        assertThat(types(list(anna, "since=" + NOW.plusSeconds(121)))).isEmpty();
    }

    @Test // API-C-4: pages, the newest first; the sort properties of the contract
    void list_isPagedAndSorted() throws Exception {
        for (String type : List.of("chillFrom", "dueDate")) {
            fixture.buy(stock.product(), 1, type, TODAY.toString());
            fixture.at(NOW.plusSeconds(60));
        }

        JsonNode first = list(anna, "size=1");
        assertThat(types(first)).containsExactly("EXPIRING");
        assertThat(first.get("totalElements").asInt()).isEqualTo(2);
        assertThat(types(list(anna, "size=1&page=1"))).containsExactly("TO_CHILL");
        assertThat(types(list(anna, "sort=createdAt,asc"))).containsExactly("TO_CHILL", "EXPIRING");
        assertThat(types(list(anna, "sort=type,asc"))).containsExactly("EXPIRING", "TO_CHILL");
        stock.expect(stock.getAs(PATH + "?sort=mailedAt", anna), 400);
        stock.expect(stock.getAs(PATH + "?since=0001-01-01T00:00:00Z", anna), 400);
    }

    @Test // API-SYS, W00.5: read by one user, unread for the other; marking twice is the same as once
    void read_isPerUser() throws Exception {
        fixture.buyToChill(stock.product());
        fixture.buy(stock.product(), 1, "dueDate", TODAY.toString());
        long read = ids(list(anna, "")).getFirst();

        stock.expect(read(read, anna), 204);
        stock.expect(read(read, anna), 204);

        assertThat(list(anna, "unread=true").get("totalElements").asInt()).isEqualTo(1);
        assertThat(ids(list(anna, "unread=true"))).doesNotContain(read);
        assertThat(list(anna, "").get("content").valueStream().filter(one -> one.get("read").asBoolean()).toList())
                .singleElement().satisfies(one -> assertThat(id(one)).isEqualTo(read));
        assertThat(list(ben, "unread=true").get("totalElements").asInt()).isEqualTo(2);
        assertThat(list(ben, "").get("content").valueStream().anyMatch(one -> one.get("read").asBoolean())).isFalse();
    }

    @Test // API-SYS: two requests of one user at once (two tabs) both succeed
    void readTwiceAtOnce_succeeds() throws Exception {
        fixture.buyToChill(stock.product());
        long id = ids(list(anna, "")).getFirst();

        List<Integer> answers = ParallelRequests.run(2,
                () -> read(id, anna).andReturn().getResponse().getStatus());

        assertThat(answers).containsExactly(204, 204);
        assertThat(list(anna, "unread=true").get("totalElements").asInt()).isZero();
    }

    @Test // API-SYS: forced: the second request finds nothing yet and then runs into the row of the first
    void readWhileTheSameIsBeingWritten_succeeds() throws Exception {
        AuthenticatedUser user = users.existing(Permission.STOCK_READ);
        fixture.buyToChill(stock.product());
        long id = ids(list(anna, "")).getFirst();
        List<Integer> answers = new ArrayList<>();

        HeldTransactions.defaultIsolation(transactionManager).race(
                () -> reads.saveAndFlush(NotificationFixture.read(id, user.id())),
                () -> answers.add(statusOfRead(id, user)));

        assertThat(answers).containsExactly(204);
        assertThat(reads.findReadIds(user.id(), List.of(id))).containsExactly(id);
    }

    private int statusOfRead(long id, AuthenticatedUser user) {
        try {
            return read(id, TestUsers.as(user)).andReturn().getResponse().getStatus();
        } catch (Exception failed) {
            throw new IllegalStateException(failed);
        }
    }

    private ResultActions readAll(List<Long> ids, RequestPostProcessor user) throws Exception {
        return stock.post(READ_ALL, body("ids", ids), null, user);
    }

    /** What is to be read of a number of new notifications. */
    private List<Long> report(int count) throws Exception {
        for (int index = 0; index < count; index++) {
            fixture.buyToChill(stock.product());
        }
        return ids(list(anna, "unread=true&size=500"));
    }

    @Test // W00.5, W02, FM-N: exactly the ones the user saw; what came afterwards and other users stay as they are
    void readAll_marksWhatWasSeen() throws Exception {
        List<Long> seen = report(3);
        List<Long> all = report(1);
        assertThat(seen).hasSize(3);
        assertThat(all).hasSize(4).containsAll(seen);

        stock.expect(readAll(seen, anna), 204);

        assertThat(ids(list(anna, "unread=true"))).hasSize(1).doesNotContainAnyElementsOf(seen);
        assertThat(list(ben, "unread=true").get("totalElements").asInt()).isEqualTo(4);
    }

    @Test // W00.5: again, partly read already, one twice, one that is gone: nothing of this is an error
    void readAll_isIdempotent() throws Exception {
        List<Long> seen = report(3);
        stock.expect(read(seen.get(1), anna), 204);
        long rows = reads.count();
        List<Long> named = new ArrayList<>(seen);
        named.addAll(List.of(seen.getFirst(), 999_999_999L));

        stock.expect(readAll(named, anna), 204);
        stock.expect(readAll(named, anna), 204);
        stock.expect(readAll(List.of(), anna), 204);

        assertThat(list(anna, "unread=true").get("totalElements").asInt()).isZero();
        assertThat(reads.count()).isEqualTo(rows + 2);
    }

    @Test // W00.5: as many as a page of the list holds
    void readAll_hasALimit() throws Exception {
        List<Long> most = LongStream.rangeClosed(1, 500).map(index -> 900_000_000 + index).boxed().toList();
        stock.expect(readAll(most, anna), 204);
        List<Long> more = new ArrayList<>(most);
        more.add(1L);
        assertThat(stock.expect(readAll(more, anna), 400).at("/errors/0/field").asString()).isEqualTo("ids");
        stock.expect(stock.post(READ_ALL, body(), null, anna), 400);
        stock.expect(stock.post(READ_ALL, body("ids", Collections.singletonList(null)), null, anna), 400);
    }

    @Test // W00.5: forced: one of them is being marked by another request; it is not lost, nor are the others
    void readAll_whileOneIsBeingMarked() throws Exception {
        AuthenticatedUser user = users.existing(Permission.STOCK_READ);
        List<Long> seen = report(3);
        List<Integer> answers = new ArrayList<>();

        HeldTransactions.defaultIsolation(transactionManager).race(
                () -> reads.saveAndFlush(NotificationFixture.read(seen.get(1), user.id())),
                () -> answers.add(statusOfReadAll(seen, user)));

        assertThat(answers).containsExactly(204);
        assertThat(reads.findReadIds(user.id(), seen)).containsExactlyInAnyOrderElementsOf(seen);
    }

    private int statusOfReadAll(List<Long> ids, AuthenticatedUser user) {
        try {
            return readAll(ids, TestUsers.as(user)).andReturn().getResponse().getStatus();
        } catch (Exception failed) {
            throw new IllegalStateException(failed);
        }
    }

    @Test // W00.5: two tabs at once
    void readAllTwiceAtOnce_succeeds() throws Exception {
        List<Long> seen = report(3);

        assertThat(ParallelRequests.run(2, () -> readAll(seen, anna).andReturn().getResponse().getStatus()))
                .containsExactly(204, 204);
        assertThat(list(anna, "unread=true").get("totalElements").asInt()).isZero();
    }

    @Test // W00.5, Q-NF-1: the marks are written in batches; nothing is read or locked per notification
    void readAll_needsNoStatementPerNotification() throws Exception {
        List<Long> seen = report(12);
        long few = statementsOfReadAll(seen.subList(0, 2));
        long many = statementsOfReadAll(seen.subList(2, 12));

        assertThat(many).isLessThanOrEqualTo(few + 1); // the ids of new rows come in blocks of 50
        assertThat(list(anna, "unread=true").get("totalElements").asInt()).isZero();
    }

    private long statementsOfReadAll(List<Long> ids) throws Exception {
        return statementsOf(() -> stock.expect(readAll(ids, anna), 204));
    }

    @Test // API-SYS
    void unknownNotification_isNotFound() throws Exception {
        stock.assertProblem(stock.post(UNKNOWN, body(), null, anna), 404, "NOT_FOUND");
    }

    @Test // FM-N-2, D56 e: only events switched on for the client and not unsubscribed by the user
    void settingsAndSubscriptions_decideWhatIsShown() throws Exception {
        long carl = data.createUser("Carl", null, null);
        RequestPostProcessor user = NotificationTestData.as(carl, Permission.STOCK_READ);
        fixture.buyToChill(stock.product());
        fixture.buy(stock.product("minStockAmount", 5), 1, "dueDate", TODAY.toString());
        assertThat(types(list(user, "sort=type"))).containsExactly("BELOW_MIN", "EXPIRING", "TO_CHILL");
        assertThat(typesInTheApp(user)).as("BELOW_MIN is not switched on for the app")
                .containsExactly("EXPIRING", "TO_CHILL");

        data.change(Map.of("notifications.toChillChannels", List.of("EMAIL", "APP")));
        assertThat(types(list(user, "sort=type"))).containsExactly("BELOW_MIN", "EXPIRING");
        assertThat(typesInTheApp(user)).containsExactly("EXPIRING", "TO_CHILL");

        data.changeOwn(carl, Map.of("user.unsubscribedNotifications", List.of("EXPIRING", "BELOW_MIN",
                "UNMAPPED_INGREDIENTS")));
        assertThat(list(user, "").get("totalElements").asInt()).isZero();
        assertThat(typesInTheApp(user)).containsExactly("TO_CHILL");
        data.changeOwn(carl, Map.of("user.unsubscribedNotifications", List.of("EXPIRING", "BELOW_MIN",
                "UNMAPPED_INGREDIENTS", "TO_CHILL", "EXPIRED")));
        assertThat(typesInTheApp(user)).isEmpty();
        assertThat(types(list(anna, "sort=type"))).containsExactly("BELOW_MIN", "EXPIRING");
    }

    private List<String> typesInTheApp(RequestPostProcessor user) throws Exception {
        return types(stock.expect(mvc.perform(get(PATH + "?sort=type").header("X-Grocman-Client", "ANDROID")
                .with(user)), 200));
    }

    @Test // FM-N, API-SYS: of a deleted product nothing open is shown; since says once it is resolved that it has ended
    void deletedProduct_isListedOnlyAsResolved() throws Exception {
        JsonNode product = stock.product("minStockAmount", 5);
        fixture.runAll();
        long id = fixture.only(product).getId();
        stock.expect(read(id, anna), 204);
        assertThat(ids(list(anna, "size=500"))).contains(id);

        stock.expect(stock.deleteMaster(StockClient.PRODUCTS, stock.master(StockClient.PRODUCTS + "/"
                + id(product))), 204);

        List<Long> all = ids(list(anna, "size=500&since=" + NOW));
        assertThat(all).doesNotContain(id);
        assertThat(list(anna, "size=1&since=" + NOW).get("totalElements").asInt()).as("nor is it counted")
                .isEqualTo(all.size());

        fixture.at(NOW.plusSeconds(60));
        fixture.runAll();

        assertThat(ids(list(anna, "size=500"))).doesNotContain(id);
        JsonNode ended = only(id, "size=500&since=" + NOW.plusSeconds(60));
        assertThat(ended.propertyNames()).as("nothing of the product")
                .containsExactlyInAnyOrder("id", "type", "createdAt", "resolvedAt", "read");
        assertThat(ended.get("type").asString()).isEqualTo("BELOW_MIN");
        assertThat(ended.get("createdAt").asString()).isEqualTo(NOW.toString());
        assertThat(ended.get("resolvedAt").asString()).isEqualTo(NOW.plusSeconds(60).toString());
        assertThat(ended.get("read").asBoolean()).isTrue();
    }

    private JsonNode only(long id, String parameters) throws Exception {
        return list(anna, parameters).get("content").valueStream().filter(one -> id(one) == id).findFirst()
                .orElseThrow();
    }

    @Test // FM-N, API-SYS: the same when only the entry is gone; the product is still named
    void missingEntry_isListedOnlyAsResolved() throws Exception {
        JsonNode product = stock.product();
        long unreadBefore = list(anna, "unread=true").get("totalElements").asLong();
        long id = fixture.reportMissingEntry(product);

        assertThat(ids(list(anna, "size=500"))).doesNotContain(id);
        assertThat(ids(list(anna, "size=500&since=" + NOW.minusSeconds(3600)))).doesNotContain(id);
        assertThat(list(anna, "unread=true").get("totalElements").asLong()).isEqualTo(unreadBefore);
        fixture.runAll();

        JsonNode ended = only(id, "size=500&since=" + NOW);
        assertThat(ended.propertyNames()).containsExactlyInAnyOrder("id", "type", "createdAt", "resolvedAt", "read",
                "product");
        assertThat(ended.at("/product/name")).isEqualTo(product.get("name"));
    }

    @Test // Q-NF-1: a page of many needs as many statements as a page of few
    void list_loadsNothingPerRow() throws Exception {
        for (int index = 0; index < 20; index++) {
            LocalDate day = TODAY.minusDays(index % 2);
            fixture.buy(stock.product("minStockAmount", 5, "consumeLocationId", id(fixture.location("COOLING"))), 1,
                    "dueDate", day.toString(), "chillFrom", day.toString());
        }
        String few = "size=3&sort=type,desc";
        assertThat(types(list(anna, "size=60"))).hasSize(60);
        list(anna, few);

        assertThat(statementsOf("size=60")).isLessThanOrEqualTo(statementsOf(few) + 3); // the minimum stock
        assertThat(statementsOf("size=60")).isEqualTo(statementsOf("size=30&page=0&sort=createdAt,desc"));
    }

    private long statementsOf(String parameters) throws Exception {
        return statementsOf(() -> list(anna, parameters));
    }

    private long statementsOf(Callable<?> request) throws Exception {
        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.setStatisticsEnabled(true);
        try {
            statistics.clear();
            request.call();
            return statistics.getPrepareStatementCount();
        } finally {
            statistics.setStatisticsEnabled(false);
        }
    }

    // --- access --------------------------------------------------------------------------------------------------

    private static RequestPostProcessor allButStockRead() {
        return TestUsers.withPermissions(EnumSet.complementOf(EnumSet.of(Permission.STOCK_READ))
                .toArray(Permission[]::new));
    }

    @Test // Q-SEC-5: marking several needs the same as marking one, with a session as with a token
    void readAll_needsStockRead() throws Exception {
        List<Long> seen = report(1);
        stock.assertProblem(readAll(seen, allButStockRead()), 403, "FORBIDDEN");
        stock.assertProblem(readAll(seen, users.anonymous()), 401, "UNAUTHENTICATED");

        for (RequestPostProcessor user : List.of(users.loginWithPermissions(Permission.STOCK_READ),
                users.tokenWithPermissions(Permission.STOCK_READ))) {
            stock.expect(readAll(seen, user), 204);
            assertThat(list(user, "unread=true").get("totalElements").asInt()).isZero();
        }
    }

    @Test // Q-SEC-5: both endpoints need STOCK_READ and nothing else; a session and a token of the app are the same
    void permission_isStockRead() throws Exception {
        fixture.buyToChill(stock.product());
        long id = ids(list(anna, "")).getFirst();
        stock.assertProblem(stock.getAs(PATH, allButStockRead()), 403, "FORBIDDEN");
        stock.assertProblem(read(id, allButStockRead()), 403, "FORBIDDEN");
        stock.assertProblem(mvc.perform(get(PATH)), 401, "UNAUTHENTICATED");

        TestSession session = users.loginWithPermissions(Permission.STOCK_READ);
        TestToken token = users.tokenWithPermissions(Permission.STOCK_READ);
        for (RequestPostProcessor user : List.of(session, token)) {
            assertThat(list(user, "unread=true").get("totalElements").asInt()).isEqualTo(1);
            stock.expect(read(id, user), 204);
            assertThat(list(user, "unread=true").get("totalElements").asInt()).isZero();
        }
    }
}
