package de.tiktak.grocman.stock.domain;

import static de.tiktak.grocman.stock.api.StockClient.PURCHASES;
import static de.tiktak.grocman.stock.api.StockClient.TRANSACTIONS;
import static de.tiktak.grocman.stock.api.StockClient.body;
import static de.tiktak.grocman.stock.api.StockClient.decimal;
import static de.tiktak.grocman.stock.api.StockClient.id;
import static de.tiktak.grocman.stock.api.StockClient.newKey;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import de.tiktak.grocman.key.domain.BookingKeyService;
import de.tiktak.grocman.key.domain.BookingType;
import de.tiktak.grocman.key.domain.ShippedKey;
import de.tiktak.grocman.masterdata.domain.ShippedUnit;
import de.tiktak.grocman.masterdata.domain.UnitService;
import de.tiktak.grocman.stock.api.StockClient;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.TestUsers;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The journal: its rows, filters, sums and export (FM-BK-18). Every test looks at products of its own. */
@IntegrationTest
class JournalIT {

    private static final String CORRECTIONS = "/api/v1/stock/corrections";
    /** The time of what {@link LedgerActions} books without a time of its own. */
    private static final String LEDGER_TIME = "2026-02-03T10:00:00Z";
    private static final int TIME = 1;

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
        assertThat(transactions(of + "&productId=" + Long.MAX_VALUE + "&type=MERGE")).isEmpty();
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
        assertThat(rowsOf(export(day, "en"))).extracting(cells -> cells.get(TIME)).containsExactly(
                "2026-03-29 00:00", "2026-03-29 01:59", "2026-03-29 03:00", "2026-03-29 23:59");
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
        assertThat(totals.at("/spoilage/amounts/0/unit/abbreviation").asString()).isEqualTo("g");
        assertThat(totals(ofProduct() + "&type=SPOIL").at("/receipts/amounts")).as("the same filters").isEmpty();
        assertTotal(totals(ofProduct() + "&keyId=" + mould).get("spoilage"), "30", "0.12", 0);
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

        assertThat(receipts.get("amounts")).hasSize(2);
        List<String> amounts = new ArrayList<>();
        receipts.get("amounts").forEach(sum -> amounts.add(decimal(sum.get("amount")).stripTrailingZeros()
                .toPlainString() + " " + sum.at("/unit/abbreviation").asString()));
        assertThat(amounts).containsExactlyInAnyOrder("107 g", "250 ml");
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
        for (String sum : List.of("receipts", "consumption", "spoilage")) {
            JsonNode total = totals(ofProduct()).get(sum);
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

        assertThat(file.lines().findFirst()).hasValue("Transaction,Time,Booking type,Key,Product,State before,"
                + "State after,Amount,Unit,Entered amount,Entered unit,Value,Location before,Location after,"
                + "Due date before,Due date after,Belongs to,Number it belongs to,Note,User,Source,"
                + "Reverses transaction,Reversed by transaction");
        String name = product.get("name").asString();
        String location = entry.at("/location/name").asString();
        String user = page(ofProduct() + "&type=PURCHASE").at("/content/0/userName").asString();
        List<List<String>> rows = rowsOf(file);
        assertThat(rows).hasSize(3);
        assertThat(rows.get(0)).containsExactly(Long.toString(transactionOf(bought)), "2026-02-01 10:30", "Purchase",
                "", name, "", "", "12.5", "g", "0.0125", "kg", "2", "", location, "", "2026-05-01", "", "", "", user,
                rows.get(0).get(20), "", "");
        assertThat(rows.get(1).subList(0, 13)).containsExactly(Long.toString(split), "2026-02-03 11:00",
                "State change", "", name, "", "", "-2.5", "g", "", "", "-0.4", location);
        assertThat(rows.get(2).get(6)).startsWith("State");
        assertThat(rows.get(2).subList(16, 21)).containsExactly("Cooking", "7", "", "", "System");
    }

    @Test // FM-BK-18, W00.6: German: semicolon and decimal comma; a reversal and its original name each other
    void export_isWrittenInGerman() throws Exception {
        long bought = transactionOf(buyAt("2026-02-01T09:30:00Z", "amount", new BigDecimal("1.5"), "price", 1));
        long reversal = transactionOf(stock.expect(stock.reverse(bought), 200));

        String file = export(ofProduct() + "&sort=id,asc&page=3&size=1", "de");

        assertThat(file).startsWith("Vorgang;Zeit;Buchungstyp;Schlüssel;Lebensmittel;");
        List<List<String>> rows = rowsOf(file);
        assertThat(rows).as("page and size do not matter").hasSize(2);
        assertThat(rows.get(0).get(7)).isEqualTo("1,5");
        assertThat(rows.get(0).getLast()).isEqualTo(Long.toString(reversal));
        assertThat(rows.get(1).get(2)).isEqualTo("Storno");
        assertThat(rows.get(1).get(7)).isEqualTo("-1,5");
        assertThat(rows.get(1).get(21)).isEqualTo(Long.toString(bought));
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
