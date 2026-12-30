package de.tiktak.grocman.stock.api;

import static de.tiktak.grocman.stock.api.StockClient.ENTRIES;
import static de.tiktak.grocman.stock.api.StockClient.MASTER;
import static de.tiktak.grocman.stock.api.StockClient.PRODUCTS;
import static de.tiktak.grocman.stock.api.StockClient.TRANSACTIONS;
import static de.tiktak.grocman.stock.api.StockClient.body;
import static de.tiktak.grocman.stock.api.StockClient.decimal;
import static de.tiktak.grocman.stock.api.StockClient.id;
import static de.tiktak.grocman.stock.api.StockClient.unique;
import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.common.domain.BookingType;
import de.tiktak.grocman.key.domain.BookingKeyService;
import de.tiktak.grocman.key.domain.KeyDraft;
import de.tiktak.grocman.key.domain.KeyView;
import de.tiktak.grocman.key.domain.ShippedKey;
import de.tiktak.grocman.masterdata.domain.ShippedUnit;
import de.tiktak.grocman.masterdata.domain.UnitService;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.stock.domain.StockEntry;
import de.tiktak.grocman.stock.domain.StockTransaction;
import de.tiktak.grocman.testsupport.HeldTransactions;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.ParallelRequests;
import de.tiktak.grocman.testsupport.TestUsers;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.PlatformTransactionManager;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** FM-P-6: stock entries created together with their product. */
@IntegrationTest
class InitialStockIT {

    private static final String DUE = "2030-05-01";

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
    private PlatformTransactionManager transactions;

    private StockClient stock;
    private RequestPostProcessor user;
    private long location;
    private Map<String, Object> product;

    @BeforeEach
    void setUp() throws Exception {
        stock = new StockClient(mvc, json, units, users);
        user = stock.userWith(Permission.MASTERDATA_READ, Permission.MASTERDATA_WRITE, Permission.STOCK_BOOK);
        location = id(stock.location());
        product = body("name", unique("Product"), "stockUnitId", stock.unit(ShippedUnit.GRAM), "defaultLocationId",
                location);
    }

    @SafeVarargs
    private Map<String, Object> with(Map<String, Object>... lines) {
        List<Map<String, Object>> all = new ArrayList<>();
        for (Map<String, Object> line : lines) {
            all.add(line);
        }
        Map<String, Object> request = body(product.entrySet().stream()
                .flatMap(entry -> Stream.of(entry.getKey(), entry.getValue())).toArray());
        request.put("initialStock", all);
        return request;
    }

    private static Map<String, Object> grams(Object amount, Object... more) {
        Map<String, Object> line = body("amount", amount);
        line.putAll(body(more));
        return line;
    }

    private ResultActions send(Map<String, Object> request) throws Exception {
        return stock.post(PRODUCTS, request, null, user);
    }

    private JsonNode create(Map<String, Object> request) throws Exception {
        return stock.expect(send(request), 201);
    }

    private JsonNode entries(JsonNode created) throws Exception {
        return stock.expect(stock.getAs(ENTRIES + "?sort=id&productId=" + id(created), stock.user()), 200)
                .get("content");
    }

    private JsonNode journal(JsonNode created) throws Exception {
        return stock.expect(stock.getAs(TRANSACTIONS + "?productId=" + id(created), stock.user()), 200)
                .get("content");
    }

    private JsonNode prices(JsonNode created) throws Exception {
        return stock.master(PRODUCTS + "/" + id(created) + "/prices?from=1900-01-01").get("entries");
    }

    /** Nothing of a refused request is left. */
    private void assertNotCreated() throws Exception {
        assertThat(stock.master(PRODUCTS + "?q=" + product.get("name")).get("content")).isEmpty();
    }

    @Test // FM-P-6, FM-BK-16: by default a correction with the reason "initial stock" and the proposals of a purchase
    void initialStock_isBookedWithTheProduct() throws Exception {
        long store = id(stock.store());
        long freezer = id(stock.createMaster("/api/v1/locations", "name", unique("Freezer"), "type", "FREEZER",
                "active", true));
        product.putAll(body("defaultDueDays", 10, "chillMode", "DAYS_BEFORE_DUE", "chillDays", 2, "tareWeight", 80));

        JsonNode created = create(with(grams(500, "price", 2, "storeId", store, "opened", true, "note", "left over"),
                grams(1, "unit", "kg", "locationId", freezer, "dueDate", DUE, "chillFrom", "2030-04-01")));

        JsonNode entries = entries(created);
        assertThat(entries).hasSize(2);
        JsonNode first = entries.get(0);
        assertThat(decimal(first.at("/stockAmount/amount"))).isEqualByComparingTo("500");
        assertThat(decimal(first.get("value"))).isEqualByComparingTo("2");
        LocalDate bought = LocalDate.parse(first.get("purchasedOn").asString());
        assertThat(first.get("dueDate").asString()).isEqualTo(bought.plusDays(10).toString());
        assertThat(first.get("chillFrom").asString()).isEqualTo(bought.plusDays(8).toString());
        assertThat(first.at("/location/id").asLong()).isEqualTo(location);
        assertThat(first.at("/store/id").asLong()).isEqualTo(store);
        assertThat(first.get("opened").asBoolean()).isTrue();
        assertThat(first.get("note").asString()).isEqualTo("left over");
        assertThat(decimal(first.get("tareWeight"))).isEqualByComparingTo("80");
        assertThat(decimal(entries.at("/1/stockAmount/amount"))).isEqualByComparingTo("1000");
        assertThat(entries.at("/1/dueDate").asString()).isEqualTo(DUE);
        assertThat(entries.at("/1/chillFrom").asString()).isEqualTo("2030-04-01");
        assertThat(entries.get(1).has("frozenOn")).isTrue();

        JsonNode rows = journal(created);
        assertThat(rows).hasSize(2);
        assertThat(rows.at("/0/transactionId")).isEqualTo(rows.at("/1/transactionId"));
        assertThat(rows.at("/0/type").asString()).isEqualTo("INVENTORY");
        assertThat(rows.at("/0/key/id").asLong())
                .isEqualTo(shipped(ShippedKey.INVENTORY_REASON_INITIAL_STOCK).id());
        assertThat(rows.at("/0/userId").asLong()).isEqualTo(stock.userId());
        assertThat(rows.at("/0/source").asString()).isEqualTo("WEB");
        assertThat(prices(created)).isEmpty();
    }

    @Test // FM-P-6, W05.5, FM-BK-3: the answer names the booking, so that it can be undone at once
    void answer_namesTheBooking() throws Exception {
        JsonNode created = create(with(grams(500), grams(1)));

        JsonNode booking = created.get("initialStockBooking");
        assertThat(booking.get("transactionId")).isEqualTo(journal(created).at("/0/transactionId"));
        assertThat(booking.get("type").asString()).isEqualTo("INVENTORY");
        assertThat(stock.master(PRODUCTS + "/" + id(created)).has("initialStockBooking"))
                .as("only the creation knows it").isFalse();
        stock.expect(stock.reverse(booking.get("transactionId").asLong()), 200);
        assertThat(entries(created)).isEmpty();

        product.put("name", unique("Product"));
        assertThat(create(with()).has("initialStockBooking")).as("nothing was booked").isFalse();
        product.put("name", unique("Product"));
        assertThat(create(product).has("initialStockBooking")).isFalse();
    }

    @Test // FM-P-6, FM-PR-2: a purchase records its prices; the head is that of the request
    void purchase_recordsThePrices() throws Exception {
        String time = Instant.now().minus(3, ChronoUnit.DAYS).truncatedTo(ChronoUnit.SECONDS).toString();
        Map<String, Object> request = with(grams(500, "price", 2, "purchasedOn", "2026-01-05"));
        request.put("initialStockBooking", body("type", "PURCHASE", "occurredAt", time, "note", "moving in", "keyId",
                shipped(ShippedKey.PURCHASE_KIND_GIFT).id()));

        JsonNode created = create(request);

        JsonNode row = journal(created).get(0);
        assertThat(row.get("type").asString()).isEqualTo("PURCHASE");
        assertThat(row.at("/key/id").asLong()).isEqualTo(shipped(ShippedKey.PURCHASE_KIND_GIFT).id());
        assertThat(row.get("occurredAt").asString()).isEqualTo(time);
        assertThat(row.get("note").asString()).isEqualTo("moving in");
        JsonNode price = prices(created).get(0);
        assertThat(decimal(price.get("price"))).isEqualByComparingTo("0.004");
        assertThat(price.at("/entry/date").asString()).isEqualTo("2026-01-05");
        stock.expect(stock.reverse(row.get("transactionId").asLong()), 200); // like any other booking (FM-BK-3)
        assertThat(prices(created)).isEmpty();

        product.put("name", unique("Product"));
        request.put("name", product.get("name"));
        request.put("initialStockBooking", body("type", "PURCHASE"));
        assertThat(journal(create(request)).at("/0/key/id").asLong())
                .isEqualTo(shipped(ShippedKey.PURCHASE_KIND_INITIAL_STOCK).id());
    }

    @Test // FM-P-6, FM-P-4, FM-U-5: the package of a barcode created in the same request counts
    void barcodeOfTheSameRequest_convertsItsPackages() throws Exception {
        String code = "S-" + UUID.randomUUID();
        product.put("purchaseUnitId", id(stock.packageUnit()));
        product.put("barcodes", List.of(body("barcode", "S-" + UUID.randomUUID(), "amount", 250, "unitId",
                stock.unit(ShippedUnit.GRAM)), body("barcode", code, "amount", 400, "unitId",
                        stock.unit(ShippedUnit.GRAM))));

        JsonNode created = create(with(grams(2, "barcode", code.toLowerCase(Locale.ROOT)),
                grams(5, "unit", "g")));

        JsonNode entries = entries(created);
        assertThat(decimal(entries.at("/0/stockAmount/amount"))).isEqualByComparingTo("800");
        assertThat(entries.get(0).has("productBarcodeId")).isTrue();
        assertThat(decimal(entries.at("/1/stockAmount/amount"))).isEqualByComparingTo("5");
        product.put("name", unique("Product"));
        product.remove("barcodes");
        stock.assertViolations(send(with(grams(2, "barcode", code))),
                "initialStock[0].barcode:BARCODE_NOT_LISTED");
        assertNotCreated();
        assertThat(entries(create(with(grams(2, "unit", "g", "barcode", " ")))).get(0).has("productBarcodeId"))
                .as("an empty code names no barcode").isFalse();
    }

    @Test // FM-P-6, API-C-5: what is wrong with the lines is named together with what is wrong with the product
    void errors_areReportedTogether() throws Exception {
        JsonNode closed = stock.createMaster("/api/v1/locations", "name", unique("Location"), "type", "NORMAL",
                "active", false);
        product.putAll(body("labelText", "two\nlines", "chillMode", "DAYS_BEFORE_DUE"));
        Map<String, Object> request = with(grams(1, "locationId", id(closed)), grams(1, "unit", "nonsense",
                "storeId", Long.MAX_VALUE), grams(1, "purchasedOn", "2999-01-01"));
        request.put("initialStockBooking", body("keyId", Long.MAX_VALUE, "occurredAt", "2999-01-01T00:00:00Z"));

        stock.assertViolations(send(request), "labelText:TEXT_NOT_SINGLE_LINE", "chillDays:NOT_NULL",
                "initialStock[0].locationId:REFERENCE_INACTIVE", "initialStock[1].unit:UNIT_UNKNOWN",
                "initialStock[1].storeId:UNKNOWN_ID", "initialStock[2].purchasedOn:DATE_IN_FUTURE",
                "initialStockBooking.keyId:UNKNOWN_ID", "initialStockBooking.occurredAt:DATE_IN_FUTURE");
        assertNotCreated();
    }

    @Test // FM-P-6: a wrong stock unit of the product is one error, not one more per line
    void wrongStockUnit_isNamedOnce() throws Exception {
        product.put("stockUnitId", Long.MAX_VALUE);
        stock.assertViolations(send(with(grams(1), grams(2, "unit", "g"))), "stockUnitId:UNIT_UNKNOWN");
    }

    @Test // FM-P-6, FM-BK-12, FM-U-5: what only the saved product can tell refuses it as well, and nothing stays
    void refusedLine_createsNothing() throws Exception {
        String code = "S-" + UUID.randomUUID();
        product.remove("defaultLocationId");
        product.putAll(body("freezable", false, "purchaseUnitId", id(stock.packageUnit()), "barcodes", List.of(
                body("barcode", code, "amount", 99_999_999_999L, "unitId", stock.unit(ShippedUnit.GRAM)))));
        long freezer = id(stock.createMaster("/api/v1/locations", "name", unique("Freezer"), "type", "FREEZER",
                "active", true));
        String pack = stock.packageUnit().get("abbreviation").asString();
        Map<String, Object> request = with(grams(1, "unit", "g"), grams(1, "unit", "g", "locationId", freezer),
                grams(1, "locationId", location, "unit", pack), grams(2, "locationId", location, "barcode", code));
        request.put("useDefaults", false);

        stock.assertViolations(send(request), "initialStock[0].locationId:REQUIRED",
                "initialStock[1].confirmNotFreezable:NOT_FREEZABLE", "initialStock[2].unit:CONVERSION_NOT_FOUND",
                "initialStock[3].amount:CONVERSION_OUT_OF_RANGE");
        assertNotCreated();
        assertThat(stock.expect(stock.getAs("/api/v1/barcodes/" + code, MASTER), 404)).isNotNull();

        assertThat(entries(create(with(grams(1, "unit", "g", "locationId", freezer,
                "confirmNotFreezable", true))))).hasSize(1);
    }

    @Test // FM-P-6, FM-P-3, D35: as a purchase and a correction refuse it
    void productWithoutStock_takesNone() throws Exception {
        product.put("stockTracked", false);
        stock.assertViolations(send(with(grams(1), grams(2))), "initialStock:PRODUCT_NOT_STOCK_TRACKED");
        product.putAll(body("stockTracked", true, "active", false));
        stock.assertViolations(send(with(grams(1))), "initialStock:REFERENCE_INACTIVE");
        product.putAll(body("active", true, "neverExpires", true));
        stock.assertViolations(send(with(grams(1, "dueDate", DUE))), "initialStock[0].dueDate:NEVER_EXPIRES");
        stock.assertViolations(send(with(grams(0), body("unit", "g"))), "initialStock[0].amount:POSITIVE",
                "initialStock[1].amount:NOT_NULL");
        assertNotCreated();
    }

    @Test // FM-P-6, FM-PR-8: a dish can have stock, with a price but without price history; an empty list books nothing
    void dish_hasNoPriceHistory() throws Exception {
        product.put("kind", "DISH");
        Map<String, Object> request = with(grams(500, "price", 2));
        request.put("initialStockBooking", body("type", "PURCHASE", "useDefaults", true));
        JsonNode dish = create(request);
        assertThat(decimal(entries(dish).at("/0/value"))).isEqualByComparingTo("2");
        assertThat(prices(dish)).isEmpty();

        product.put("name", unique("Product"));
        assertThat(journal(create(with()))).isEmpty();
    }

    @Test // FM-P-6: how to book, but nothing to book: refused with everything else that is wrong, whoever asks
    void bookingWithoutStock_isRefused() throws Exception {
        Map<String, Object> request = with();
        request.put("initialStockBooking", body("keyId", Long.MAX_VALUE));
        stock.assertViolations(send(request), "initialStockBooking:NOT_APPLICABLE");
        request.remove("initialStock");
        request.put("labelText", "two\nlines");
        stock.assertViolations(stock.post(PRODUCTS, request, null, MASTER), "labelText:TEXT_NOT_SINGLE_LINE",
                "initialStockBooking:NOT_APPLICABLE");
        assertNotCreated();
    }

    @Test // FM-P-6, FM-PR-1, D50: a price too small per gram for the price history stays at the entry
    void tinyPrice_staysAtTheEntryOnly() throws Exception {
        Map<String, Object> request = with(grams(100_000, "price", 1));
        request.put("initialStockBooking", body("type", "PURCHASE"));
        JsonNode created = create(request);
        assertThat(decimal(entries(created).at("/0/value"))).isEqualByComparingTo("1");
        assertThat(prices(created)).isEmpty();
    }

    @Test // FM-P-6: without proposals nothing is filled in
    void withoutDefaults_nothingIsProposed() throws Exception {
        product.put("defaultDueDays", 10);
        Map<String, Object> request = with(grams(1, "unit", "g"));
        request.put("initialStockBooking", body("useDefaults", false));
        stock.assertViolations(send(request), "initialStock[0].locationId:REQUIRED");
        request.put("initialStock", List.of(grams(1, "unit", "g", "locationId", location)));
        JsonNode entry = entries(create(request)).get(0);
        assertThat(entry.has("dueDate") || entry.has("purchasedOn")).isFalse();
    }

    // --- permission, source, key -------------------------------------------------------------------------------

    @Test // FM-P-6, Q-SEC-5: stock needs STOCK_BOOK too; the product alone does not
    void initialStock_needsThePermissionToBook() throws Exception {
        stock.assertProblem(stock.post(PRODUCTS, with(grams(1)), null, MASTER), 403, "FORBIDDEN");
        assertNotCreated();
        stock.assertProblem(stock.post(PRODUCTS, with(grams(1)), null, stock.user()), 403, "FORBIDDEN");
        stock.expect(stock.post(PRODUCTS, product, null, MASTER), 201);
    }

    @Test // FM-P-6, FM-BK-1: the source follows from the sign-in, as for every booking
    void source_followsFromTheSignIn() throws Exception {
        user = users.tokenWithPermissions(Permission.MASTERDATA_WRITE, Permission.STOCK_BOOK);
        assertThat(journal(create(with(grams(1)))).at("/0/source").asString()).isEqualTo("API");
        product.put("name", unique("Product"));
        JsonNode created = stock.expect(mvc.perform(MockMvcRequestBuilders.post(PRODUCTS).with(user)
                .header("X-Grocman-Client", "ANDROID").contentType("application/json")
                .content(json.writeValueAsString(with(grams(1))))), 201);
        assertThat(journal(created).at("/0/source").asString()).isEqualTo("ANDROID");
    }

    private KeyView shipped(ShippedKey key) {
        return keys.findShipped(key).orElseThrow();
    }

    private void change(ShippedKey shipped, boolean defaultKey, boolean active) {
        KeyView key = shipped(shipped);
        keys.update(key.keyType().id(), key.id(), key.version(), new KeyDraft(key.name(), key.color(), defaultKey,
                active));
    }

    private void change(String name, boolean active) {
        KeyView key = shipped(ShippedKey.INVENTORY_REASON_INITIAL_STOCK);
        keys.update(key.keyType().id(), key.id(), key.version(), new KeyDraft(name, key.color(), key.defaultKey(),
                active));
    }

    @Test // FM-P-6, FM-BK-4: a renamed key is found; without it the reason must be chosen, none is guessed
    void renamedOrInactiveKey() throws Exception {
        String shippedName = shipped(ShippedKey.INVENTORY_REASON_INITIAL_STOCK).name();
        try {
            change("Was there before", true);
            assertThat(journal(create(with(grams(1)))).at("/0/key/name").asString()).isEqualTo("Was there before");
            product.put("name", unique("Product"));
            change("Was there before", false);
            stock.assertViolations(send(with(grams(1))), "initialStockBooking.keyId:REQUIRED");
            JsonNode shown = stock.expect(stock.post(PRODUCTS + "/preview", with(grams(1)), null, user), 200)
                    .get("initialStock"); // W05.4: the page learns it beforehand, here and from the booking types
            assertThat(shown.has("key")).isFalse();
            assertThat(shown.get("keyRequired").asBoolean()).isTrue();
            JsonNode offered = stock.master("/api/v1/booking-types").at("/content/" + BookingType.INVENTORY.ordinal());
            assertThat(offered.at("/initialStockKey/state").asString()).isEqualTo("INACTIVE");
            assertThat(offered.at("/initialStockKey/key/name").asString()).isEqualTo("Was there before");
            assertNotCreated();
        } finally {
            change(shippedName, true);
        }
        Map<String, Object> request = with(grams(1));
        long found = shipped(ShippedKey.INVENTORY_REASON_FOUND).id();
        request.put("initialStockBooking", body("keyId", found));
        assertThat(journal(create(request)).at("/0/key/id").asLong()).isEqualTo(found);
    }

    @Test // FM-P-6, FM-BK-4, W05.4: neither the preview nor the creation takes the default key of the key type instead
    void defaultKey_isNeverProposed() throws Exception {
        try {
            change(ShippedKey.INVENTORY_REASON_INITIAL_STOCK, false, false);
            change(ShippedKey.INVENTORY_REASON_FOUND, true, true);
            JsonNode offered = stock.master("/api/v1/booking-types").at("/content/" + BookingType.INVENTORY.ordinal());
            assertThat(offered.get("keys")).anyMatch(key -> key.get("isDefault").asBoolean());

            JsonNode shown = stock.expect(stock.post(PRODUCTS + "/preview", with(grams(1)), null, user), 200)
                    .get("initialStock");

            assertThat(shown.has("key")).isFalse();
            assertThat(shown.get("keyRequired").asBoolean()).isTrue();
            stock.assertViolations(send(with(grams(1))), "initialStockBooking.keyId:REQUIRED");
        } finally {
            change(ShippedKey.INVENTORY_REASON_FOUND, false, true);
            change(ShippedKey.INVENTORY_REASON_INITIAL_STOCK, false, true);
        }
    }

    // --- sent again --------------------------------------------------------------------------------------------

    private JsonNode theOne() throws Exception {
        JsonNode found = stock.master(PRODUCTS + "?q=" + product.get("name")).get("content");
        assertThat(found).hasSize(1);
        return found.get(0);
    }

    @Test // FM-P-6, FM-BK-6: the name is unique, so the same request books once
    void sentAgain_booksOnce() throws Exception {
        create(with(grams(1)));
        stock.assertProblem(send(with(grams(1))), 409, "NAME_NOT_UNIQUE");
        assertThat(entries(theOne())).hasSize(1);
        assertThat(journal(theOne())).hasSize(1);
    }

    @Test // FM-P-6: the contract promises no more: under another name the first product does not stop the second
    void sentAgainAfterRenaming_createsAnotherProduct() throws Exception {
        JsonNode first = create(with(grams(1)));
        stock.patchMaster(PRODUCTS, body("products", List.of(body("id", id(first), "version", first.get("version"),
                "name", unique("Renamed")))));
        assertThat(id(create(with(grams(1))))).isNotEqualTo(id(first));
    }

    @Test // FM-P-6, Q-NF-2
    void sentTwiceAtOnce_booksOnce() throws Exception {
        List<Integer> statuses = ParallelRequests.run(2,
                () -> send(with(grams(1))).andReturn().getResponse().getStatus());
        assertThat(statuses).containsExactlyInAnyOrder(201, 409);
        assertThat(journal(theOne())).hasSize(1);
    }

    @Test // FM-P-6, Q-NF-2: the second one has checked the name before the first one is committed
    void sentAgainWhileTheFirstRuns_booksOnce() throws Exception {
        AtomicInteger second = new AtomicInteger();
        HeldTransactions.readCommitted(transactions).race(() -> assertThat(status()).isEqualTo(201),
                () -> second.set(status()));
        assertThat(second.get()).isEqualTo(409);
        assertThat(journal(theOne())).hasSize(1);
    }

    private int status() {
        try {
            return send(with(grams(1))).andReturn().getResponse().getStatus();
        } catch (Exception failed) {
            throw new IllegalStateException(failed);
        }
    }

    @Test // FM-P-7, W06.5: neither the bulk change nor the CSV import takes initial stock
    void severalProducts_getNone() throws Exception {
        JsonNode created = create(with(grams(1)));
        stock.expect(stock.patchJson(PRODUCTS, body("products", List.of(body("id", id(created), "version",
                created.get("version"), "initialStock", List.of(grams(1))))), MASTER), 400);
        assertThat(entries(created)).hasSize(1);
    }

    @Test // FM-P-6: the master data know nothing of the stock, so its limits stand there a second time
    void notes_areAsLongAsThoseOfTheStock() throws Exception {
        String note = "n".repeat(StockEntry.NOTE_MAX_LENGTH);
        Map<String, Object> request = with(grams(1, "note", note));
        request.put("initialStockBooking", body("note", "n".repeat(StockTransaction.NOTE_MAX_LENGTH)));
        assertThat(entries(create(request)).at("/0/note").asString()).isEqualTo(note);
        request.put("initialStock", List.of(grams(1, "note", note + "n")));
        stock.assertViolations(send(request), "initialStock[0].note:SIZE");
    }
}
