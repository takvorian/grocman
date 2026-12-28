package de.tiktak.grocman.notification.domain;

import static de.tiktak.grocman.stock.api.StockClient.body;
import static de.tiktak.grocman.stock.api.StockClient.id;
import static de.tiktak.grocman.stock.api.StockClient.newKey;

import de.tiktak.grocman.key.domain.BookingKeyService;
import de.tiktak.grocman.key.domain.ShippedKey;
import de.tiktak.grocman.masterdata.domain.UnitService;
import de.tiktak.grocman.notification.persistence.NotificationGuardRepository;
import de.tiktak.grocman.notification.persistence.NotificationMailRepository;
import de.tiktak.grocman.notification.persistence.NotificationRepository;
import de.tiktak.grocman.stock.api.DivisionClient;
import de.tiktak.grocman.stock.api.StockClient;
import de.tiktak.grocman.stock.api.TransitionClient;
import de.tiktak.grocman.testsupport.MutableClock;
import de.tiktak.grocman.testsupport.TestUsers;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import org.springframework.boot.test.context.TestComponent;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionOperations;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Notifications of the stock a test books. No run happens by itself in tests ({@code application-test.yaml}): a test
 * calls the run after a booking with {@link #book} and the hourly one with {@link #runAll}.
 */
@TestComponent
public class NotificationFixture {

    /** Noon of {@link #TODAY} in the time zone of the installation. */
    public static final Instant NOW = Instant.parse("2026-03-11T11:00:00Z");
    public static final LocalDate TODAY = LocalDate.of(2026, 3, 11);
    private static final String CORRECTIONS = "/api/v1/stock/corrections";
    private static final String CONSUMPTIONS = "/api/v1/stock/consumptions";

    private final DivisionClient division;
    private final StockClient stock;
    private final BookingKeyService keys;
    private final NotificationRepository notifications;
    private final NotificationMailRepository mails;
    private final NotificationGuardRepository guard;
    private final NotificationsAfterBookings afterBookings;
    private final NotificationRun run;
    private final MutableClock clock;
    private final TransactionOperations transactions;

    public NotificationFixture(MockMvc mvc, JsonMapper json, UnitService units, TestUsers users,
            BookingKeyService keys, NotificationRepository notifications, NotificationMailRepository mails,
            NotificationGuardRepository guard, NotificationsAfterBookings afterBookings, NotificationRun run,
            MutableClock clock, TransactionOperations transactions) {
        this.division = new DivisionClient(mvc, json, units, users);
        this.stock = division.stock();
        this.keys = keys;
        this.notifications = notifications;
        this.mails = mails;
        this.guard = guard;
        this.afterBookings = afterBookings;
        this.run = run;
        this.clock = clock;
        this.transactions = transactions;
    }

    public StockClient stock() {
        return stock;
    }

    /** It is {@link #NOW}, and nothing has been reported or mailed. */
    public void reset() {
        at(NOW);
        afterBookings.runWaiting();
        transactions.executeWithoutResult(_ -> {
            mails.deleteAllInBatch();
            notifications.deleteAllInBatch();
            guard.lock().setCollectedOn(null);
        });
    }

    public void at(Instant time) {
        clock.advance(Duration.between(clock.instant(), time));
    }

    public void runAll() {
        run.run();
    }

    public void runAfterBookings() {
        afterBookings.runWaiting();
    }

    public static NotificationRead read(long notificationId, long userId) {
        return new NotificationRead(notificationId, userId, NOW);
    }

    /** Everything ever reported about a product, the oldest first: its type, with "-" in front once resolved. */
    public List<String> reported(JsonNode product) {
        return of(product).stream().map(one -> (one.isOpen() ? "" : "-") + one.getType()).toList();
    }

    public List<Notification> of(JsonNode product) {
        return notifications.findAll().stream().filter(one -> one.getProductId() == id(product))
                .sorted(Comparator.comparing(Notification::getId)).toList();
    }

    /** An open notification about an entry of the product that does not exist. */
    public long reportMissingEntry(JsonNode product) {
        return notifications.save(new Notification(new NotificationEvent(NotificationType.EXPIRED, id(product),
                Long.MAX_VALUE))).getId();
    }

    public Notification only(JsonNode product) {
        List<Notification> all = of(product);
        if (all.size() != 1) {
            throw new AssertionError("Not one notification but " + reported(product));
        }
        return all.getFirst();
    }

    // --- bookings, each followed by its run -------------------------------------------------------------------

    /** Buys grams and returns the entry. */
    public JsonNode buy(JsonNode product, int grams, Object... more) throws Exception {
        Map<String, Object> line = body("productId", id(product), "amount", grams, "unit", "g");
        line.putAll(body(more));
        JsonNode entry = stock.purchaseLines(List.of(line)).at("/entries/0");
        runAfterBookings();
        return entry;
    }

    /** Buys what is to be chilled now. */
    public JsonNode buyToChill(JsonNode product) throws Exception {
        return buy(product, 100, "chillFrom", TODAY.toString());
    }

    public JsonNode location(String type) throws Exception {
        return stock.createMaster("/api/v1/locations", "name", StockClient.unique(type), "type", type, "active", true);
    }

    public void move(JsonNode entry, JsonNode location) throws Exception {
        book(DivisionClient.TRANSFERS, body("lines", List.of(body("stockEntryId", id(entry), "locationId",
                id(location)))));
    }

    /** Uses up the entry when {@code grams} is all of it. */
    public JsonNode consume(JsonNode product, int grams) throws Exception {
        return book(CONSUMPTIONS, body("lines", List.of(body("productId", id(product), "amount", grams, "unit",
                "g"))));
    }

    public void correct(JsonNode entry, Object... changes) throws Exception {
        Map<String, Object> line = body("stockEntryId", id(entry), "version",
                stock.entry(id(entry)).get("version").asLong());
        line.putAll(body(changes));
        book(CORRECTIONS, body("keyId", keys.findShipped(ShippedKey.INVENTORY_REASON_COUNT_CORRECTION).orElseThrow()
                .id(), "lines", List.of(line)));
    }

    /** Gives the entry, or a part of it, another state by a new transition of its product; returns what came out. */
    public JsonNode changeState(JsonNode entry, Map<String, Object> amount, Object... transition) throws Exception {
        TransitionClient transitions = new TransitionClient(division);
        Map<String, Object> line = TransitionClient.line(entry, transitions.transition(entry.get("product"),
                transition));
        line.putAll(amount);
        return book(TransitionClient.STATE_CHANGES, body("lines", List.of(line))).get("entries").valueStream()
                .filter(one -> one.has("state")).findFirst().orElseThrow();
    }

    /** Pours the entries, as they are now, into the first one. */
    public JsonNode merge(JsonNode... entries) throws Exception {
        List<JsonNode> current = new ArrayList<>();
        for (JsonNode entry : entries) {
            current.add(stock.entry(id(entry)));
        }
        return book(TransitionClient.MERGES, body("entries", TransitionClient.merge(current.toArray(JsonNode[]::new))
                .get("entries")));
    }

    public JsonNode book(String path, Map<String, Object> request) throws Exception {
        JsonNode answer = stock.expect(stock.post(path, request, newKey(), stock.user()), 200);
        runAfterBookings();
        return answer;
    }

    public void reverse(JsonNode booking) throws Exception {
        stock.expect(stock.reverse(booking.at("/transaction/id").asLong()), 200);
        runAfterBookings();
    }
}
