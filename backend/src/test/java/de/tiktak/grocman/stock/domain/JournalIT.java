package de.tiktak.grocman.stock.domain;

import static de.tiktak.grocman.stock.api.StockClient.PURCHASES;
import static de.tiktak.grocman.stock.api.StockClient.TRANSACTIONS;
import static de.tiktak.grocman.stock.api.StockClient.body;
import static de.tiktak.grocman.stock.api.StockClient.decimal;
import static de.tiktak.grocman.stock.api.StockClient.id;
import static de.tiktak.grocman.stock.api.StockClient.newKey;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import de.tiktak.grocman.common.domain.BookingType;
import de.tiktak.grocman.key.domain.BookingKeyService;
import de.tiktak.grocman.key.domain.ShippedKey;
import de.tiktak.grocman.masterdata.domain.ShippedUnit;
import de.tiktak.grocman.masterdata.domain.UnitService;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.security.domain.UserAdministrationService;
import de.tiktak.grocman.stock.api.DivisionClient;
import de.tiktak.grocman.stock.api.StockClient;
import de.tiktak.grocman.stock.api.TransitionClient;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.TestUsers;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.web.util.UriComponentsBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The journal: its rows, filters, sums and export (FM-BK-18). Every test looks at products of its own. */
@IntegrationTest
class JournalIT {

    private static final String CORRECTIONS = "/api/v1/stock/corrections";
    /** The time of what {@link LedgerActions} books without a time of its own. */
    private static final String LEDGER_TIME = "2026-02-03T10:00:00Z";

    @Autowired
    private MockMvc mvc;
    @Autowired
    private JsonMapper json;
    @Autowired
    private UnitService units;
    @Autowired
    private TestUsers users;
    @Autowired
    private BookingKeyService keys;
    @Autowired
    private UserAdministrationService administration;
    @Autowired
    private JournalService journal;
    @Autowired
    private StockLedger ledger;
    @Autowired
    private EntityManager entityManager;
    @Autowired
    private PlatformTransactionManager transactionManager;

    private StockClient stock;
    private LedgerActions actions;
    private JsonNode product;
    private long count;
    private long mould;

    @BeforeEach
    void setUp() throws Exception {
        stock = new StockClient(mvc, json, units, users);
        actions = new LedgerActions(ledger, entityManager, transactionManager);
        product = stock.product();
        count = keys.findShipped(ShippedKey.INVENTORY_REASON_COUNT_CORRECTION).orElseThrow().id();
        mould = keys.findShipped(ShippedKey.SPOILAGE_REASON_MOULD).orElseThrow().id();
    }

    private JsonNode buyAt(String occurredAt, Object... line) throws Exception {
        Map<String, Object> purchase = body("productId", id(product), "unit", "g");
        purchase.putAll(body(line));
        return stock.expect(stock.post(PURCHASES, body("occurredAt", occurredAt, "lines", List.of(purchase)),
                newKey(), stock.user()), 200);
    }

    private JsonNode correct(Object... line) throws Exception {
        return stock.expect(stock.post(CORRECTIONS, body("keyId", count, "occurredAt", "2026-02-04T08:00:00Z",
                "lines", List.of(body(line))), newKey(), stock.user()), 200);
    }

    private static long transactionOf(JsonNode booked) {
        return id(booked.get("transaction"));
    }

    private static long entryOf(JsonNode booked) {
        return id(booked.at("/entries/0"));
    }

    private String ofProduct() {
        return "?productId=" + id(product);
    }

    private JsonNode page(String query) throws Exception {
        return stock.expect(stock.getAs(TRANSACTIONS + query, stock.user()), 200);
    }

    /** The transactions of the rows, in their order. */
    private List<Long> transactions(String query) throws Exception {
        List<Long> ids = new ArrayList<>();
        JsonNode page = page(query);
        page.get("content").forEach(row -> ids.add(row.get("transactionId").asLong()));
        assertThat(page.get("totalElements").asInt()).isEqualTo(ids.size());
        return ids;
    }

    private JsonNode totals(String query) throws Exception {
        return stock.expect(stock.getAs(TRANSACTIONS + "/totals" + query, stock.user()), 200);
    }

    private static void assertNumber(JsonNode number, String expected) {
        assertThat(decimal(number)).isEqualByComparingTo(expected);
    }

    /** One amount in one unit. */
    private static void assertTotal(JsonNode total, String amount, String value, int withoutPrice) {
        assertThat(total.get("amounts")).hasSize(1);
        assertNumber(total.at("/amounts/0/amount"), amount);
        assertNumber(total.get("value"), value);
        assertThat(total.get("rowsWithoutPrice").asInt()).isEqualTo(withoutPrice);
    }

    private static String cell(List<String> row, JournalColumn column) {
        return row.get(column.ordinal());
    }

    // --- rows ----------------------------------------------------------------------------------------------------

    @Test // FM-BK-18, W21.2: everything the page shows about a row, without another request
    void row_hasTheDataOfItsTransaction() throws Exception {
        JsonNode booked = stock.expect(stock.post(PURCHASES, body("note", "market", "occurredAt",
                "2026-02-01T09:30:00Z", "lines", List.of(body("productId", id(product), "amount",
                        new BigDecimal("0.5"), "unit", "kg", "price", 2), body("productId", id(product), "amount", 1,
                        "unit", "g"))), newKey(), stock.user()), 200);
        long spoiled = actions.take(BookingType.SPOIL, entryOf(booked), "100", Instant.parse(LEDGER_TIME), mould);

        JsonNode rows = page(ofProduct()).get("content");

        assertThat(rows).hasSize(3);
        JsonNode spoil = rows.get(0);
        assertThat(spoil.get("transactionId").asLong()).isEqualTo(spoiled);
        assertThat(spoil.get("type").asString()).isEqualTo("SPOIL");
        assertThat(spoil.at("/key/id").asLong()).isEqualTo(mould);
        assertThat(spoil.get("occurredAt").asString()).isEqualTo(LEDGER_TIME);
        assertThat(spoil.get("source").asString()).isEqualTo("SYSTEM");
        assertThat(spoil.has("userId")).isFalse();
        assertThat(spoil.get("transactionRows").asInt()).isEqualTo(1);
        assertThat(spoil.get("reversible").asBoolean()).isTrue();
        assertNumber(spoil.at("/booking/amount"), "-100");
        assertNumber(spoil.at("/booking/value"), "-0.4");
        JsonNode bought = rows.get(2);
        assertThat(id(bought)).isEqualTo(booked.at("/transaction/rows/0/id").asLong());
        assertThat(bought.get("booking")).isEqualTo(booked.at("/transaction/rows/0"));
        assertThat(bought.get("transactionRows").asInt()).isEqualTo(2);
        assertThat(bought.get("note").asString()).isEqualTo("market");
        assertThat(bought.get("userId").asLong()).isEqualTo(stock.userId());
        assertThat(bought.get("userName").asString()).isNotBlank();
        assertThat(bought.has("createdAt")).isTrue();
        assertThat(bought.get("reversible").asBoolean()).as("the entry was spoiled since").isFalse();
        JsonNode reference = page(ofProductAfter(actions.consume(entryOf(booked), "1"))).at("/content/0");
        assertThat(reference.get("referenceType").asString()).isEqualTo("COOKING");
        assertThat(reference.get("referenceId").asInt()).isEqualTo(7);
    }

    @Test // FM-BK-18, W21.2, D57 (g), (i): what a booking of a whole entry was about: how much the entry holds
    void row_hasTheAmountOfTheEntryBeforeAndAfter() throws Exception {
        JsonNode bought = buyAt("2026-02-01T09:00:00Z", "amount", 600, "dueDate", "2026-09-01");
        long entry = entryOf(bought);
        DivisionClient divisions = new DivisionClient(mvc, json, units, users);
        long opened = transactionOf(divisions.book(DivisionClient.OPENINGS, DivisionClient.at("stockEntryId", entry)));
        long moved = transactionOf(divisions.book(DivisionClient.TRANSFERS, DivisionClient.transfer("stockEntryId",
                entry, "locationId", id(stock.location()))));
        long dated = transactionOf(correct("stockEntryId", entry, "version", stock.entry(entry).get("version"),
                "dueDate", "2026-10-01"));
        long split = transactionOf(divisions.book(DivisionClient.SPLITS, DivisionClient.at("stockEntryId", entry,
                "parts", List.of(body("amount", 150, "unit", "g")))));

        Map<Long, List<String>> amounts = new TreeMap<>();
        page(ofProduct() + "&sort=id,asc").get("content").forEach(row -> amounts.computeIfAbsent(
                row.get("transactionId").asLong(), _ -> new ArrayList<>()).add(amountsOf(row.get("booking"))));

        assertThat(amounts).containsExactlyInAnyOrderEntriesOf(Map.of(transactionOf(bought), List.of("600: none 600"),
                opened, List.of("0: 600 600"), moved, List.of("0: 600 600"), dated, List.of("0: 600 600"),
                split, List.of("-150: 600 450", "150: none 150")));
        List<List<String>> file = rowsOf(export(ofProduct() + "&sort=id,asc", "en"));
        assertThat(file).extracting(row -> cell(row, JournalColumn.AMOUNT) + ": " + cell(row, JournalColumn.AMOUNT_OLD)
                + " " + cell(row, JournalColumn.AMOUNT_NEW)).containsExactlyInAnyOrder("600:  600", "0: 600 600",
                "0: 600 600", "0: 600 600", "-150: 600 450", "150:  150");
    }

    private static String amountsOf(JsonNode booking) {
        return plain(booking.get("amount")) + ": " + (booking.has("amountOld") ? plain(booking.get("amountOld"))
                : "none") + " " + plain(booking.get("amountNew"));
    }

    private static String plain(JsonNode number) {
        return decimal(number).stripTrailingZeros().toPlainString();
    }

    /**
     * FM-BK-18, FM-BK-14, FM-ST-4: the journal shows what a merge and a state change moved in value, together nothing,
     * and they count in no sum: that of what was bought and consumed stays right.
     */
    @Test
    void mergeAndStateChange_moveValueAndCountInNoSum() throws Exception {
        DivisionClient divisions = new DivisionClient(mvc, json, units, users);
        TransitionClient transitions = new TransitionClient(divisions);
        JsonNode large = buyAt("2026-02-01T09:00:00Z", "amount", 500, "price", new BigDecimal("1.99"));
        JsonNode small = buyAt("2026-02-01T09:00:00Z", "amount", 100, "price", 7);
        long merge = transactionOf(divisions.book(TransitionClient.MERGES, TransitionClient.merge(
                large.at("/entries/0"), small.at("/entries/0"))));
        long change = transactionOf(divisions.book(TransitionClient.STATE_CHANGES, DivisionClient.at("lines",
                List.of(TransitionClient.line(large.at("/entries/0"), transitions.transition(product, "yieldFactor",
                        2))))));
        actions.consume(entryOf(large), "600"); // half of what there is now

        Map<Long, List<String>> values = new TreeMap<>();
        page(ofProduct() + "&sort=id,asc").get("content").forEach(row -> values.computeIfAbsent(
                row.get("transactionId").asLong(), _ -> new ArrayList<>()).add(plain(row.at("/booking/value"))));
        assertThat(values.get(merge)).containsExactly("7", "-7");
        assertThat(values.get(change)).containsExactly("0");
        assertThat(rowsOf(export(ofProduct() + "&type=MERGE&sort=id,asc", "en")))
                .extracting(row -> new BigDecimal(cell(row, JournalColumn.VALUE)).stripTrailingZeros().toPlainString())
                .containsExactly("7", "-7");
        JsonNode totals = totals(ofProduct());
        assertTotal(totals.get("receipts"), "600", "8.99", 0);
        assertTotal(totals.get("consumption"), "600", "4.495", 0);
        assertThat(totals.at("/corrections/increase/amounts")).isEmpty();
        assertThat(totals.at("/corrections/decrease/amounts")).isEmpty();
        assertThat(totals(ofProduct() + "&type=MERGE").at("/receipts/amounts")).isEmpty();
    }

    private String ofProductAfter(long transactionId) {
        return ofProduct() + "&type=" + BookingType.CONSUME + "&size=1&sort=id,desc#" + transactionId;
    }

    @Test // FM-BK-3, FM-BK-18, W21.3: what can be reversed is what the reversal accepts; both name each other
    void reversibility_agreesWithTheReversal() throws Exception {
        JsonNode bought = buyAt("2026-02-01T09:00:00Z", "amount", 100);
        long purchase = transactionOf(bought);
        long consumed = actions.consume(entryOf(bought), "10");
        assertThat(reversible()).containsExactly(consumed);

        JsonNode reversal = stock.expect(stock.reverse(consumed), 200).get("transaction");

        assertThat(reversible()).containsExactly(purchase);
        JsonNode undone = page(ofProduct() + "&reversed=true").at("/content/0");
        assertThat(undone.get("transactionId").asLong()).isEqualTo(consumed);
        assertThat(undone.get("reversedByTransactionId").asLong()).isEqualTo(id(reversal));
        assertThat(undone.get("reversedAt")).isEqualTo(reversal.get("occurredAt"));
        JsonNode undoing = page(ofProduct() + "&reversal=true").at("/content/0");
        assertThat(undoing.get("transactionId").asLong()).isEqualTo(id(reversal));
        assertThat(undoing.get("reversesTransactionId").asLong()).isEqualTo(consumed);
        assertThat(undoing.has("reversedAt")).isFalse();
        stock.expect(stock.reverse(purchase), 200);
        assertThat(reversible()).isEmpty();
    }

    private List<Long> reversible() throws Exception {
        List<Long> ids = new ArrayList<>();
        page(ofProduct()).get("content").forEach(row -> {
            if (row.get("reversible").asBoolean()) {
                ids.add(row.get("transactionId").asLong());
            }
        });
        return ids;
    }

    @Test // FM-BK-18, API-C-5: the latest first; every property sorts, the id decides between equals
    void rows_areSorted() throws Exception {
        JsonNode late = buyAt("2026-02-05T09:00:00Z", "amount", 30, "locationId", id(named("AAA")));
        long early = transactionOf(buyAt("2026-02-01T09:00:00Z", "amount", 10, "locationId", id(named("CCC"))));
        long same = transactionOf(buyAt("2026-02-05T09:00:00Z", "amount", 20, "locationId", id(named("BBB"))));
        long spoiled = actions.take(BookingType.SPOIL, entryOf(late), "5", Instant.parse(LEDGER_TIME), null);
        long first = transactionOf(late);

        assertThat(transactions(ofProduct())).containsExactly(same, first, spoiled, early);
        assertThat(sorted("occurredAt,asc")).containsExactly(early, spoiled, first, same);
        assertThat(sorted("createdAt,desc")).containsExactly(spoiled, same, early, first);
        assertThat(sorted("amount,asc")).containsExactly(spoiled, early, same, first);
        assertThat(sorted("type,desc")).startsWith(spoiled);
        assertThat(sorted("source,asc")).startsWith(spoiled);
        assertThat(sorted("location,asc")).containsExactly(first, spoiled, same, early);
        assertThat(sorted("product,asc")).containsExactly(first, early, same, spoiled);
        assertThat(sorted("id,desc")).containsExactly(spoiled, same, early, first);
        stock.assertProblem(stock.getAs(TRANSACTIONS + "?sort=note", stock.user()), 400, "VALIDATION_FAILED");
        JsonNode second = page(ofProduct() + "&size=3&page=1");
        assertThat(second.get("content")).hasSize(1);
        assertThat(second.at("/content/0/transactionId").asLong()).isEqualTo(early);
        assertThat(second.get("totalElements").asInt()).isEqualTo(4);
    }

    private List<Long> sorted(String sort) throws Exception {
        return transactions(ofProduct() + "&sort=" + sort);
    }

    @Test // FM-BK-18, API-C-5: products by the comparison key of their names, which no other property orders like that
    void rows_areSortedByTheNameOfTheProduct() throws Exception {
        long shelf = id(stock.location());
        Map<String, Long> booked = new HashMap<>();
        for (String name : List.of("Zz", "aa", "MM", "\u00C4b")) {
            booked.put(name, transactionOf(buyAt("2026-02-01T09:00:00Z", "productId",
                    id(stock.product("name", StockClient.unique(name))), "amount", 1, "locationId", shelf)));
        }
        List<Long> byName = Stream.of("aa", "\u00C4b", "MM", "Zz").map(booked::get).toList();

        assertThat(transactions("?locationId=" + shelf + "&sort=product,asc")).isEqualTo(byName);
        assertThat(transactions("?locationId=" + shelf + "&sort=product,desc")).isEqualTo(byName.reversed());
    }

    private JsonNode named(String start) throws Exception {
        return stock.createMaster("/api/v1/locations", "name", StockClient.unique(start), "type", "NORMAL",
                "active", true);
    }

    // --- filters -------------------------------------------------------------------------------------------------

    @Test // FM-BK-18: every filter alone and all of them together
    void rows_areFiltered() throws Exception {
        long shelf = id(stock.location());
        long cellar = id(stock.location());
        JsonNode bought = buyAt("2026-02-01T09:00:00Z", "amount", 100, "locationId", shelf);
        long purchase = transactionOf(bought);
        long entry = entryOf(bought);
        long moved = actions.openAndMove(entry, cellar);
        long spoiled = actions.take(BookingType.SPOIL, entry, "10", Instant.parse("2026-02-06T10:00:00Z"), mould);
        long corrected = transactionOf(correct("stockEntryId", entry, "version",
                stock.entry(entry).get("version"), "amount", 80, "unit", "g"));
        long reversal = transactionOf(stock.expect(stock.reverse(corrected), 200));
        String of = ofProduct();

        assertThat(transactions(of + "&type=SPOIL&type=OPEN")).containsExactly(spoiled, moved);
        assertThat(transactions(of + "&type=SPOIL,OPEN")).containsExactly(spoiled, moved);
        assertThat(transactions(of + "&keyId=" + mould)).containsExactly(spoiled);
        assertThat(transactions(of + "&userId=" + stock.userId())).containsExactlyInAnyOrder(reversal, corrected,
                purchase);
        assertThat(transactions(of + "&source=SYSTEM")).containsExactly(spoiled, moved);
        assertThat(transactions(of + "&reversed=true")).containsExactly(corrected);
        assertThat(transactions(of + "&reversed=false&reversal=false")).containsExactly(spoiled, moved, purchase);
        assertThat(transactions(of + "&reversal=true")).containsExactly(reversal);
        assertThat(transactions("?locationId=" + shelf)).as("before or after").containsExactly(moved, purchase);
        assertThat(transactions("?locationId=" + cellar)).containsExactlyInAnyOrder(reversal, corrected, spoiled,
                moved);
        assertThat(transactions(of + "&from=2026-02-03T10:00:00Z&before=2026-02-06T10:00:00Z"))
                .as("the beginning counts, the end does not").containsExactly(corrected, moved);
        assertThat(transactions(of + "&from=2026-02-06T00:00:00Z&before=2026-02-07T00:00:00Z&type=SPOIL&keyId="
                + mould + "&locationId=" + cellar + "&source=SYSTEM&reversed=false&reversal=false"))
                .containsExactly(spoiled);
        assertThat(transactions(of + "&type=PURCHASE&source=SYSTEM")).isEmpty();
        assertThat(transactions("?productId=" + Long.MAX_VALUE + "&type=MERGE")).isEmpty();

        Map<Long, String> types = new TreeMap<>();
        page(of).get("content").forEach(row -> types.put(row.get("transactionId").asLong(),
                row.get("type").asString()));
        for (String filter : List.of("keyId=" + mould, "userId=" + stock.userId(), "source=SYSTEM", "reversed=true",
                "reversed=false", "reversal=true", "reversal=false", "locationId=" + shelf, "locationId=" + cellar,
                "from=2026-02-04T00:00:00Z", "before=2026-02-04T00:00:00Z")) {
            List<Long> any = transactions(of + "&" + filter);
            assertThat(any).as(filter).isNotEmpty().hasSizeLessThan(types.size());
            for (String type : List.of("PURCHASE", "OPEN", "SPOIL", "INVENTORY", "REVERSAL")) {
                assertThat(transactions(of + "&" + filter + "&type=" + type)).as(filter + " and " + type)
                        .isEqualTo(any.stream().filter(id -> types.get(id).equals(type)).toList());
            }
        }
    }

    @Test // FM-BK-18, W00.8: the page that follows "undo" asks for that booking and nothing else
    void oneTransaction_isAFilterOfListSumsAndExport() throws Exception {
        JsonNode other = stock.product();
        JsonNode booked = stock.purchaseLines(List.of(body("productId", id(product), "amount", 30, "unit", "g",
                "price", 3), body("productId", id(other), "amount", 5, "unit", "g", "price", 1)));
        stock.purchase("productId", id(product), "amount", 7, "unit", "g");
        String only = "?transactionId=" + transactionOf(booked);

        assertThat(page(only).get("content").valueStream().map(StockClient::id)).containsExactlyInAnyOrder(
                booked.at("/transaction/rows/0/id").asLong(), booked.at("/transaction/rows/1/id").asLong());
        assertThat(page(only).at("/content/0/transactionRows").asInt()).isEqualTo(2);
        assertThat(transactions(ofProduct() + "&transactionId=" + transactionOf(booked)))
                .as("together with another filter").containsExactly(transactionOf(booked));
        assertTotal(totals(only).get("receipts"), "35", "4", 0);
        assertThat(rowsOf(export(only, "en"))).hasSize(2);
        assertThat(page("?transactionId=" + Long.MAX_VALUE).get("content")).isEmpty();
    }

    @Test // FM-BK-18: a filter that is empty, repeated or listed with commas is refused, not taken for another one
    void filters_haveOneValueEach() throws Exception {
        Map<String, String> filters = Map.of("from", "2026-02-01T00:00:00Z", "before", "2026-02-02T00:00:00Z", "keyId",
                "1", "productId", "1", "locationId", "1", "userId", "1", "source", "WEB", "reversed", "true",
                "reversal", "false", "transactionId", "1");
        for (String path : List.of("", "/totals", "/export")) {
            for (Map.Entry<String, String> filter : filters.entrySet()) {
                String name = filter.getKey();
                String once = name + "=" + filter.getValue();
                for (String query : List.of(name + "=", name + "= ", once + "&" + once, once + "&" + name + "=",
                        once + "," + filter.getValue(), once + ",")) {
                    assertInvalid(path + "?" + query, name);
                }
            }
            for (String query : List.of("type=", "type=,", "type=PURCHASE,", "type=,PURCHASE", "type=PURCHASE,,OPEN",
                    "type=&type=PURCHASE", "type=PURCHASE&type=", "type= ", "type[0]=PURCHASE", "type[1]=PURCHASE",
                    "type=PURCHASE&type=NOTHING", "type=PURCHASE&type=PURCHASE,OPEN")) {
                assertInvalid(path + "?" + query, "type");
            }
        }
        assertThat(transactions(ofProduct() + "&!type=PURCHASE,&_type=on")) // Spring's markers are unknown names
                .isEqualTo(transactions(ofProduct()));
        assertThat(transactions(ofProduct() + "&type=PURCHASE&type=PURCHASE")).isEmpty();
    }

    /** The parameters go through the servlet's own reading of the query. */
    private void assertInvalid(String pathAndQuery, String field) throws Exception {
        stock.assertViolations(mvc.perform(get(UriComponentsBuilder.fromUriString(TRANSACTIONS + pathAndQuery).build()
                .encode().toUri()).with(stock.user())), field + ":INVALID");
    }

    @Test // W21.1: who has booked, by name; a deleted user is still there, without a name
    void users_areThoseWhoHaveBooked() throws Exception {
        Map<String, Long> ids = new HashMap<>();
        String suffix = StockClient.unique("");
        for (String name : List.of("Zz", "aa", "MM", "\u00C4b")) {
            StockClient other = new StockClient(mvc, json, units, users);
            ids.put(name, other.userId());
            other.purchase("productId", id(product), "amount", 1, "unit", "g");
            other.purchase("productId", id(product), "amount", 1, "unit", "g");
            JsonNode me = other.expect(other.getAs("/api/v1/me", other.user()), 200);
            other.expect(other.patchJson("/api/v1/me", body("version", me.get("version"), "displayName",
                    name + suffix), other.user()), 200);
        }
        StockClient gone = new StockClient(mvc, json, units, users);
        gone.purchase("productId", id(product), "amount", 1, "unit", "g");
        JsonNode account = stock.expect(stock.getAs("/api/v1/users/" + gone.userId(),
                TestUsers.withPermissions(Permission.USER_ADMIN)), 200);
        administration.delete(gone.userId(), account.get("version").asLong());

        List<JsonNode> shown = page("/users").valueStream().toList();

        List<Long> order = shown.stream().map(StockClient::id).toList();
        assertThat(order).doesNotHaveDuplicates().doesNotContain(stock.userId());
        assertThat(order.stream().filter(ids::containsValue).toList()).isEqualTo(
                Stream.of("aa", "\u00C4b", "MM", "Zz").map(ids::get).toList());
        JsonNode first = shown.get(order.indexOf(ids.get("aa")));
        assertThat(first.get("name").asString()).isEqualTo("aa" + suffix);
        assertThat(shown.get(order.indexOf(gone.userId())).has("name")).isFalse();
        assertThat(order.indexOf(gone.userId())).isGreaterThan(order.indexOf(ids.get("Zz")));
    }

    @Test // W21.1: beyond the bound the latest accounts stay, a deleted one among them still at the end
    void users_areTheLatestAccounts() throws Exception {
        List<Long> ids = new ArrayList<>();
        for (String name : List.of("aa", "Zz", "MM", "gone")) {
            StockClient other = new StockClient(mvc, json, units, users);
            ids.add(other.userId());
            other.purchase("productId", id(product), "amount", 1, "unit", "g");
            JsonNode me = other.expect(other.getAs("/api/v1/me", other.user()), 200);
            other.expect(other.patchJson("/api/v1/me", body("version", me.get("version"), "displayName", name),
                    other.user()), 200);
        }
        long gone = ids.get(3);
        JsonNode account = stock.expect(stock.getAs("/api/v1/users/" + gone,
                TestUsers.withPermissions(Permission.USER_ADMIN)), 200);
        administration.delete(gone, account.get("version").asLong());

        assertThat(journal.users(3)).containsExactly(new JournalUser(ids.get(2), "MM"),
                new JournalUser(ids.get(1), "Zz"), new JournalUser(gone, null));
        assertThat(JournalService.MAX_USERS).isEqualTo(500);
    }

    @Test // FM-BK-18: a period that ends before it begins, moments no database stores, values no enum has
    void filters_areValidated() throws Exception {
        for (String path : List.of("", "/totals", "/export")) {
            String url = TRANSACTIONS + path;
            stock.assertViolations(stock.getAs(url + "?from=2026-02-02T00:00:00Z&before=2026-02-01T00:00:00Z",
                    stock.user()), "before:PERIOD_REVERSED");
            stock.assertViolations(stock.getAs(url + "?from=1800-01-01T00:00:00Z", stock.user()), "from:INVALID");
            stock.assertViolations(stock.getAs(url + "?type=NOTHING", stock.user()), "type:INVALID");
        }
        assertThat(transactions(ofProduct() + "&from=2026-02-02T00:00:00Z&before=2026-02-02T00:00:00Z")).isEmpty();
    }

    @Test // FM-BK-18, Q-NF-5: 29 March 2026 has 23 hours in Berlin; the period is the day there, the file says so
    void period_isADayOfTheInstallationAlsoWhenClocksChange() throws Exception {
        long before = transactionOf(buyAt("2026-03-28T22:59:59.999999Z", "amount", 1));
        long first = transactionOf(buyAt("2026-03-28T23:00:00Z", "amount", 2));
        long winter = transactionOf(buyAt("2026-03-29T00:59:00Z", "amount", 3));
        long summer = transactionOf(buyAt("2026-03-29T01:00:00Z", "amount", 4));
        long last = transactionOf(buyAt("2026-03-29T21:59:59.999999Z", "amount", 5));
        long after = transactionOf(buyAt("2026-03-29T22:00:00Z", "amount", 6));
        String day = ofProduct() + "&from=2026-03-28T23:00:00Z&before=2026-03-29T22:00:00Z&sort=occurredAt,asc";

        assertThat(transactions(day)).containsExactly(first, winter, summer, last).doesNotContain(before, after);

        assertTotal(totals(day).get("receipts"), "14", "0", 4);
        assertThat(rowsOf(export(day, "en"))).extracting(row -> cell(row, JournalColumn.OCCURRED_AT)).containsExactly(
                "2026-03-29 00:00:00", "2026-03-29 01:59:00", "2026-03-29 03:00:00", "2026-03-29 23:59:59");
    }

    @Test // FM-BK-18, Q-NF-5: 26 October 2025 has 25 hours in Berlin; one hour is there twice, in UTC only once
    void export_tellsTheRepeatedHourApart() throws Exception {
        buyAt("2025-10-25T22:00:00Z", "amount", 1);
        buyAt("2025-10-26T00:30:15Z", "amount", 2);
        buyAt("2025-10-26T01:30:15.250Z", "amount", 3);
        buyAt("2025-10-26T22:59:59Z", "amount", 4);
        buyAt("2025-10-26T23:00:00Z", "amount", 5);

        assertThat(rowsOf(export(ofProduct() + "&from=2025-10-25T22:00:00Z&before=2025-10-26T23:00:00Z"
                + "&sort=occurredAt,asc", "de"))).extracting(row -> cell(row, JournalColumn.OCCURRED_AT) + " = "
                        + cell(row, JournalColumn.OCCURRED_AT_UTC)).containsExactly(
                        "2025-10-26 00:00:00 = 2025-10-25T22:00:00Z", "2025-10-26 02:30:15 = 2025-10-26T00:30:15Z",
                        "2025-10-26 02:30:15 = 2025-10-26T01:30:15.250Z", "2025-10-26 23:59:59 = 2025-10-26T22:59:59Z");
    }

    // --- sums ----------------------------------------------------------------------------------------------------

    @Test // FM-BK-18, D50: what counts as receipt, consumption and spoilage, and what counts nowhere
    void totals_addUpWhatCameInAndWentOut() throws Exception {
        JsonNode bought = buyAt("2026-02-01T09:00:00Z", "amount", 500, "price", 2);
        long entry = entryOf(bought);
        buyAt("2026-02-01T10:00:00Z", "amount", 100);
        correct("productId", id(product), "amount", 50, "unit", "g", "price", 1);
        actions.produce(entry, "10");
        actions.consume(entry, "100");
        actions.take(BookingType.SPOIL, entry, "30", Instant.parse(LEDGER_TIME), mould);
        correct("stockEntryId", entry, "version", stock.entry(entry).get("version"), "amount", 300, "unit", "g");
        correct("stockEntryId", entry, "version", stock.entry(entry).get("version"), "amount", 390, "unit", "g");
        actions.openAndMove(entry, id(stock.location()));
        long undone = actions.consume(entry, "50");

        assertTotal(totals(ofProduct()).get("consumption"), "150", "0.6", 0);
        stock.expect(stock.reverse(undone), 200);

        JsonNode totals = totals(ofProduct());
        assertTotal(totals.get("receipts"), "660", "3.04", 1);
        assertTotal(totals.get("consumption"), "100", "0.4", 0);
        assertTotal(totals.get("spoilage"), "30", "0.12", 0);
        assertTotal(totals.at("/corrections/decrease"), "70", "0.28", 0);
        assertTotal(totals.at("/corrections/increase"), "90", "0.36", 0);
        assertThat(totals.at("/spoilage/amounts/0/unit/abbreviation").asString()).isEqualTo("g");
        assertThat(totals(ofProduct() + "&type=SPOIL").at("/receipts/amounts")).as("the same filters").isEmpty();
        assertTotal(totals(ofProduct() + "&keyId=" + mould).get("spoilage"), "30", "0.12", 0);
    }

    @Test // FM-BK-16, FM-BK-18, D50: by how much entries were corrected, up and down; calculated by hand
    void totals_addUpCorrections() throws Exception {
        JsonNode milk = stock.product("stockUnitId", stock.unit(ShippedUnit.MILLILITRE));
        long shelf = id(stock.location());
        long priced = entryOf(buyAt("2026-02-01T09:00:00Z", "amount", 300, "price", 1, "locationId", shelf));
        long free = entryOf(buyAt("2026-02-01T09:00:00Z", "amount", 100, "locationId", shelf));
        long bottle = entryOf(buyAt("2026-02-01T09:00:00Z", "productId", id(milk), "unit", "ml", "amount", 1000,
                "price", 2, "locationId", shelf));
        correctTo(priced, "290", "g"); // -10 of 1/300 each
        correctTo(priced, "315.5", "g"); // +25.5
        correctTo(priced, "300", "g"); // -15.5
        correctTo(free, "101", "g"); // +1, without a price
        correctTo(free, "0", "g"); // -101, without a price
        correctTo(bottle, "0.25", "l"); // -750 of 0.002 each
        correct("stockEntryId", priced, "version", stock.entry(priced).get("version"), "dueDate", "2027-01-01");
        long undone = correctTo(bottle, "999", "ml");
        stock.expect(stock.reverse(undone), 200);
        String here = "?locationId=" + shelf;

        JsonNode corrections = totals(here).get("corrections");

        assertTotal(corrections.get("increase"), "26.5", "0.085", 1);
        JsonNode decrease = corrections.get("decrease");
        assertThat(amountsOfTotal(decrease)).containsExactlyInAnyOrder("126.5 g", "750 ml");
        assertNumber(decrease.get("value"), "1.585");
        assertThat(decrease.get("rowsWithoutPrice").asInt()).isEqualTo(1);
        assertThat(amountsOfTotal(totals(here).get("receipts"))).as("a correction is no receipt")
                .containsExactlyInAnyOrder("400 g", "1000 ml");
        assertThat(amountsOfTotal(totals(here + "&productId=" + id(milk)).at("/corrections/decrease")))
                .containsExactly("750 ml");
        assertThat(totals(here + "&type=PURCHASE").at("/corrections/decrease/amounts")).isEmpty();
        assertThat(totals(here + "&before=2026-02-04T08:00:00Z").at("/corrections/increase/amounts")).isEmpty();
    }

    private long correctTo(long entry, String amount, String unit) throws Exception {
        return transactionOf(correct("stockEntryId", entry, "version", stock.entry(entry).get("version"), "amount",
                new BigDecimal(amount), "unit", unit));
    }

    private static List<String> amountsOfTotal(JsonNode total) {
        List<String> amounts = new ArrayList<>();
        total.get("amounts").forEach(sum -> amounts.add(plain(sum.get("amount")) + " "
                + sum.at("/unit/abbreviation").asString()));
        return amounts;
    }

    @Test // FM-BK-3, FM-BK-18: a reversed booking counts nowhere, also in a period without its reversal
    void totals_leaveOutReversedBookings() throws Exception {
        JsonNode bought = buyAt("2026-02-01T09:00:00Z", "amount", 100, "price", 1);
        stock.expect(stock.reverse(transactionOf(bought)), 200);

        for (String query : List.of("", "&before=2026-02-02T00:00:00Z", "&reversed=true", "&reversal=true")) {
            JsonNode receipts = totals(ofProduct() + query).get("receipts");
            assertThat(receipts.get("amounts")).as(query).isEmpty();
            assertNumber(receipts.get("value"), "0");
        }
    }

    @Test // FM-BK-18: one amount per stock unit, never added to each other; the values are
    void totals_keepUnitsApart() throws Exception {
        long shelf = id(stock.location());
        JsonNode milk = stock.product("stockUnitId", stock.unit(ShippedUnit.MILLILITRE));
        buyAt("2026-02-01T09:00:00Z", "amount", 100, "price", 1, "locationId", shelf);
        buyAt("2026-02-01T09:00:00Z", "amount", 7, "price", 2, "locationId", shelf);
        buyAt("2026-02-01T09:00:00Z", "productId", id(milk), "unit", "ml", "amount", 250, "price", 4, "locationId",
                shelf);

        JsonNode receipts = totals("?locationId=" + shelf).get("receipts");

        assertThat(amountsOfTotal(receipts)).containsExactlyInAnyOrder("107 g", "250 ml");
        assertNumber(receipts.get("value"), "7");
    }

    @Test // FM-BK-18, D50: the value is rounded once, after adding up
    void totals_areRoundedOnce() throws Exception {
        long entry = entryOf(buyAt("2026-02-01T09:00:00Z", "amount", 30, "price", new BigDecimal("0.0010")));
        for (int part = 0; part < 6; part++) {
            actions.consume(entry, "1"); // 0.0000333… each: rounded one by one they would be worth nothing
        }

        assertTotal(totals(ofProduct()).get("consumption"), "6", "0.0002", 0);
    }

    @Test // FM-BK-18: a filter that finds nothing
    void nothingFound_isAnEmptyAnswer() throws Exception {
        assertThat(transactions(ofProduct())).isEmpty();
        for (String sum : List.of("/receipts", "/consumption", "/spoilage", "/corrections/increase",
                "/corrections/decrease")) {
            JsonNode total = totals(ofProduct()).at(sum);
            assertThat(total.get("amounts")).isEmpty();
            assertNumber(total.get("value"), "0");
            assertThat(total.get("rowsWithoutPrice").asInt()).isZero();
        }
        assertThat(rowsOf(export(ofProduct(), "en"))).isEmpty();
    }

    // --- export --------------------------------------------------------------------------------------------------

    private String export(String query, String language) throws Exception {
        MockHttpServletResponse answer = mvc.perform(get(TRANSACTIONS + "/export" + query).with(stock.user())
                .header("Accept-Language", language)).andReturn().getResponse();
        assertThat(answer.getStatus()).as(answer.getContentAsString()).isEqualTo(200);
        assertThat(answer.getContentType()).isEqualTo("text/csv;charset=UTF-8");
        assertThat(answer.getHeader("Content-Disposition")).isEqualTo("attachment; filename=\"journal.csv\"");
        String file = new String(answer.getContentAsByteArray(), StandardCharsets.UTF_8);
        assertThat(file).startsWith("\uFEFF").endsWith("\r\n");
        return file.substring(1);
    }

    /** The cells of all lines but the head; no cell of these tests holds a separator. */
    private static List<List<String>> rowsOf(String file) {
        return Arrays.stream(file.split("\r\n")).skip(1)
                .map(line -> List.of(line.split(file.substring(0, file.indexOf('\r')).contains(";") ? ";" : ",", -1)))
                .toList();
    }

    @Test // FM-BK-18, W00.6: English: comma and decimal point, labels instead of codes, the order asked for
    void export_isWrittenInEnglish() throws Exception {
        long state = id(stock.state());
        JsonNode bought = buyAt("2026-02-01T09:30:00Z", "amount", new BigDecimal("0.0125"), "unit", "kg", "price", 2,
                "dueDate", "2026-05-01");
        long split = actions.splitOff(entryOf(bought), "2.5", state);
        JsonNode entry = stock.entry(entryOf(bought));

        String file = export(ofProduct() + "&sort=id,asc", "en-GB");

        assertThat(file.lines().findFirst()).hasValue("Transaction,Time,Time (UTC),Booking type,Key,Product,"
                + "State before,State after,Amount,Amount before,Amount after,Unit,Entered amount,Entered unit,Value,"
                + "Location before,Location after,Due date before,Due date after,Belongs to,Number it belongs to,"
                + "Note,User,Source,Reverses transaction,Reversed by transaction");
        String name = product.get("name").asString();
        String location = entry.at("/location/name").asString();
        String user = page(ofProduct() + "&type=PURCHASE").at("/content/0/userName").asString();
        List<List<String>> rows = rowsOf(file);
        assertThat(rows).hasSize(3);
        assertThat(rows.get(0)).containsExactly(Long.toString(transactionOf(bought)), "2026-02-01 10:30:00",
                "2026-02-01T09:30:00Z", "Purchase", "", name, "", "", "12.5", "", "12.5", "g", "0.0125", "kg", "2", "",
                location, "", "2026-05-01", "", "", "", user,
                cell(rows.get(0), JournalColumn.SOURCE), "", "");
        assertThat(rows.get(1).subList(0, 16)).containsExactly(Long.toString(split), "2026-02-03 11:00:00",
                "2026-02-03T10:00:00Z", "State change", "", name, "", "", "-2.5", "12.5", "10", "g", "", "", "-0.4",
                location);
        assertThat(cell(rows.get(2), JournalColumn.STATE_TO)).startsWith("State");
        assertThat(rows.get(2).subList(JournalColumn.REFERENCE_TYPE.ordinal(),
                JournalColumn.REVERSES.ordinal())).containsExactly("Cooking", "7", "", "", "System");
    }

    @Test // FM-BK-18, W00.6: German: semicolon and decimal comma; a reversal and its original name each other
    void export_isWrittenInGerman() throws Exception {
        long bought = transactionOf(buyAt("2026-02-01T09:30:00Z", "amount", new BigDecimal("1.5"), "price", 1));
        long reversal = transactionOf(stock.expect(stock.reverse(bought), 200));

        String file = export(ofProduct() + "&sort=id,asc&page=3&size=1", "de");

        assertThat(file).startsWith("Vorgang;Zeit;Zeit (UTC);Buchungstyp;Schlüssel;Lebensmittel;");
        List<List<String>> rows = rowsOf(file);
        assertThat(rows).as("page and size do not matter").hasSize(2);
        assertThat(cell(rows.get(0), JournalColumn.AMOUNT)).isEqualTo("1,5");
        assertThat(rows.get(0).getLast()).isEqualTo(Long.toString(reversal));
        assertThat(cell(rows.get(1), JournalColumn.TYPE)).isEqualTo("Storno");
        assertThat(cell(rows.get(1), JournalColumn.AMOUNT)).isEqualTo("-1,5");
        assertThat(cell(rows.get(1), JournalColumn.REVERSES)).isEqualTo(Long.toString(bought));
    }

    @Test // FM-BK-18, W00.6: no text of a user becomes a formula, and a separator in a text splits no cell
    void export_neutralisesFormulas() throws Exception {
        for (String start : List.of("=", "+", "-", "@")) {
            JsonNode named = stock.product("name", StockClient.unique(start + "1"));
            stock.expect(stock.post(PURCHASES, body("note", start + "SUM(A1:A2);\"x\"", "lines", List.of(body(
                    "productId", id(named), "amount", 1, "unit", "g"))), newKey(), stock.user()), 200);

            String file = export("?productId=" + id(named), "de");

            assertThat(file).contains(";'" + named.get("name").asString() + ";")
                    .contains(";\"'" + start + "SUM(A1:A2);\"\"x\"\"\";");
        }
    }
}
