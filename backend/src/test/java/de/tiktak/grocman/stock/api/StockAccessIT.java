package de.tiktak.grocman.stock.api;

import static de.tiktak.grocman.stock.api.StockClient.ENTRIES;
import static de.tiktak.grocman.stock.api.StockClient.PURCHASES;
import static de.tiktak.grocman.stock.api.StockClient.TRANSACTIONS;
import static de.tiktak.grocman.stock.api.StockClient.body;
import static de.tiktak.grocman.stock.api.StockClient.id;
import static de.tiktak.grocman.stock.api.StockClient.newKey;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import de.tiktak.grocman.key.domain.BookingKeyService;
import de.tiktak.grocman.key.domain.ShippedKey;
import de.tiktak.grocman.masterdata.domain.UnitService;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.TestSession;
import de.tiktak.grocman.testsupport.TestToken;
import de.tiktak.grocman.testsupport.TestUsers;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Who may read and book stock (Q-SEC-5), and what a booking remembers of the caller (FM-BK-1). */
@IntegrationTest
class StockAccessIT {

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

    private StockClient stock;
    private Map<String, Object> request;

    @BeforeEach
    void setUp() throws Exception {
        stock = new StockClient(mvc, json, units, users);
        request = body("lines", List.of(body("productId", id(stock.product()), "amount", 1, "unit", "g")));
    }

    private static RequestPostProcessor allBut(Permission... missing) {
        EnumSet<Permission> permissions = EnumSet.allOf(Permission.class);
        permissions.removeAll(List.of(missing));
        return TestUsers.withPermissions(permissions.toArray(Permission[]::new));
    }

    @Test // Q-SEC-5: every endpoint is closed without its permission, whatever else the user may do
    void withoutThePermission_everyEndpointIsForbidden() throws Exception {
        JsonNode booked = stock.purchase("productId", id(stock.product()), "amount", 1, "unit", "g");
        String entry = ENTRIES + "/" + id(booked.get("entries").get(0));
        String transaction = TRANSACTIONS + "/" + id(booked.get("transaction"));

        stock.assertProblem(stock.post(PURCHASES, request, newKey(), allBut(Permission.STOCK_BOOK)), 403,
                "FORBIDDEN");
        stock.assertProblem(stock.post(PURCHASES + "?preview=true", request, null, allBut(Permission.STOCK_BOOK)),
                403, "FORBIDDEN");
        stock.assertProblem(stock.patchJson(entry, body("version", 0), allBut(Permission.STOCK_BOOK)), 403,
                "FORBIDDEN");
        stock.assertProblem(stock.post(transaction + "/reversal", body(), newKey(),
                allBut(Permission.STOCK_REVERSE)), 403, "FORBIDDEN");
        stock.assertProblem(stock.getAs(ENTRIES, allBut(Permission.STOCK_READ)), 403, "FORBIDDEN");
        stock.assertProblem(stock.getAs(entry, allBut(Permission.STOCK_READ)), 403, "FORBIDDEN");
        stock.assertProblem(stock.getAs(transaction, allBut(Permission.STOCK_READ, Permission.JOURNAL_READ)), 403,
                "FORBIDDEN");
    }

    @Test // Q-SEC-5: one permission is enough; a transaction can be read with either of two
    void withThePermission_everyEndpointIsOpen() throws Exception {
        JsonNode booked = stock.expect(stock.post(PURCHASES, request, newKey(),
                stock.userWith(Permission.STOCK_BOOK)), 200);
        String entry = ENTRIES + "/" + id(booked.get("entries").get(0));
        String transaction = TRANSACTIONS + "/" + id(booked.get("transaction"));

        stock.expect(stock.getAs(ENTRIES, stock.userWith(Permission.STOCK_READ)), 200);
        stock.expect(stock.getAs(entry, stock.userWith(Permission.STOCK_READ)), 200);
        stock.expect(stock.getAs(transaction, stock.userWith(Permission.STOCK_READ)), 200);
        stock.expect(stock.getAs(transaction, stock.userWith(Permission.JOURNAL_READ)), 200);
        stock.expect(stock.patchJson(entry, body("version", 0, "note", "x"),
                stock.userWith(Permission.STOCK_BOOK)), 200);
        stock.expect(stock.post(transaction + "/reversal", body(), newKey(),
                stock.userWith(Permission.STOCK_REVERSE)), 200);
    }

    @Test // Q-SEC-5, FM-BK-10, FM-BK-11, FM-BK-13: opening, moving and splitting need STOCK_BOOK and nothing else
    void divisions_needThePermissionToBook() throws Exception {
        JsonNode entry = stock.purchase("productId", id(stock.product()), "amount", 9, "unit", "g").at("/entries/0");
        Map<String, Map<String, Object>> requests = Map.of(
                DivisionClient.OPENINGS, body("stockEntryId", id(entry), "amount", 1, "unit", "g"),
                DivisionClient.TRANSFERS, body("lines", List.of(body("stockEntryId", id(entry), "amount", 1, "unit",
                        "g", "locationId", id(stock.location())))),
                DivisionClient.SPLITS, body("stockEntryId", id(entry), "parts",
                        List.of(body("amount", 1, "unit", "g"))));

        for (Map.Entry<String, Map<String, Object>> booking : requests.entrySet()) {
            String path = booking.getKey();
            stock.assertProblem(stock.post(path, booking.getValue(), newKey(), allBut(Permission.STOCK_BOOK)), 403,
                    "FORBIDDEN");
            stock.assertProblem(stock.post(path + "?preview=true", booking.getValue(), null,
                    allBut(Permission.STOCK_BOOK)), 403, "FORBIDDEN");
            stock.expect(stock.post(path + "?preview=true", booking.getValue(), null,
                    stock.userWith(Permission.STOCK_BOOK)), 200);
            stock.expect(stock.post(path, booking.getValue(), newKey(), stock.userWith(Permission.STOCK_BOOK)), 200);
        }
    }

    @Test // FM-BK-1: a web session is WEB, whatever the client says; the user is named
    void webSession_isTheSourceWeb() throws Exception {
        TestSession session = users.loginWithPermissions(Permission.STOCK_BOOK);

        JsonNode transaction = book(session, "ANDROID");

        assertThat(transaction.get("source").asString()).isEqualTo("WEB");
        assertThat(transaction.get("userId").asLong()).isEqualTo(session.userId());
        assertThat(transaction.get("userName").asString()).isNotBlank();
    }

    @Test // FM-BK-1, Q-SEC-3: a token may book; it is API unless the app names itself, and nothing else is believed
    void token_isTheSourceApiOrAndroid() throws Exception {
        TestToken token = users.tokenWithPermissions(Permission.STOCK_BOOK);

        assertThat(book(token, null).get("source").asString()).isEqualTo("API");
        assertThat(book(token, "ANDROID").get("source").asString()).isEqualTo("ANDROID");
        for (String claimed : List.of("WEB", "IMPORT", "SYSTEM", "android")) {
            assertThat(book(token, claimed).get("source").asString()).as(claimed).isEqualTo("API");
        }
    }

    private JsonNode book(RequestPostProcessor user, String client) throws Exception {
        var purchase = post(PURCHASES).with(user).contentType(MediaType.APPLICATION_JSON)
                .header("Idempotency-Key", newKey()).content(json.writeValueAsString(request));
        return stock.expect(mvc.perform(client == null ? purchase : purchase.header("X-Grocman-Client", client)),
                200).get("transaction");
    }

    @Test // Q-SEC-5, Q-SEC-3, W02, W03: the overview and its lists need STOCK_READ and nothing else, also with a token
    void overview_needsThePermissionToRead() throws Exception {
        TestToken token = users.tokenWithPermissions(Permission.STOCK_READ);

        for (String path : List.of("", "/expiring", "/leftovers", "/summary")) {
            String overview = "/api/v1/stock" + path;
            stock.assertProblem(stock.getAs(overview, allBut(Permission.STOCK_READ)), 403, "FORBIDDEN");
            stock.expect(stock.getAs(overview, stock.userWith(Permission.STOCK_READ)), 200);
            stock.expect(stock.getAs(overview, token), 200);
        }
    }

    @Test // Q-SEC-5, FM-BK-16, FM-BK-18: corrections need the right to book, the journal one of its two
    void correctionsAndJournal_followTheirPermissions() throws Exception {
        long entry = id(stock.entryOf(stock.product(), 5, 1));
        Map<String, Object> correction = body("keyId", keys.findShipped(ShippedKey.INVENTORY_REASON_FOUND)
                .orElseThrow().id(), "lines", List.of(body("stockEntryId", entry, "version", 0, "amount", 4, "unit",
                "g")));
        for (String query : List.of("", "?preview=true")) {
            stock.assertProblem(stock.post(CorrectionController.PATH + query, correction, newKey(),
                    allBut(Permission.STOCK_BOOK)), 403, "FORBIDDEN");
        }
        stock.expect(stock.post(CorrectionController.PATH, correction, newKey(),
                stock.userWith(Permission.STOCK_BOOK)), 200);

        for (String path : List.of("?size=1", "/totals", "/users", "/export?productId=" + Long.MAX_VALUE)) {
            stock.assertProblem(stock.getAs(TRANSACTIONS + path, allBut(Permission.STOCK_READ,
                    Permission.JOURNAL_READ)), 403, "FORBIDDEN");
            for (Permission either : List.of(Permission.STOCK_READ, Permission.JOURNAL_READ)) {
                assertThat(stock.getAs(TRANSACTIONS + path, stock.userWith(either)).andReturn().getResponse()
                        .getStatus()).as(path + " with " + either).isEqualTo(200);
            }
        }
    }

    @Test // Q-SEC-5, FM-BK-8, FM-BK-9: STOCK_BOOK is needed and enough, for the preview too
    void withdrawals_needThePermissionToBook() throws Exception {
        JsonNode product = stock.product();
        long entry = id(stock.entryOf(product, 5, 1));
        Map<String, Object> line = body("stockEntryId", entry, "amount", 1, "unit", "g");
        for (String path : List.of(WithdrawalClient.CONSUMPTIONS, WithdrawalClient.SPOILAGES)) {
            String preview = path + WithdrawalClient.PREVIEW;
            stock.assertProblem(stock.post(path, body("lines", List.of(line)), newKey(),
                    allBut(Permission.STOCK_BOOK)), 403, "FORBIDDEN");
            stock.assertProblem(stock.post(preview, body("lines", List.of(line)), null,
                    allBut(Permission.STOCK_BOOK)), 403, "FORBIDDEN");
            stock.expect(stock.post(preview, body("lines", List.of(line)), null,
                    stock.userWith(Permission.STOCK_BOOK)), 200);
        }
        stock.expect(stock.post(WithdrawalClient.CONSUMPTIONS, body("lines", List.of(line)), newKey(),
                stock.userWith(Permission.STOCK_BOOK)), 200);
    }

    @Test // Q-SEC-5, FM-PR-5, API-SCRIPT-2: on purpose, who books sees prices proposed and records with similar names
    void pricesAndNames_areShownToWhoeverBooks() throws Exception {
        RequestPostProcessor booker = stock.userWith(Permission.STOCK_BOOK);
        JsonNode product = stock.product();
        stock.purchase("productId", id(product), "amount", 1, "unit", "g", "price", 2);
        String name = product.get("name").asString();
        Map<String, Object> named = body("lines", List.of(body("productName", name, "amount", 1, "unit", "g")));
        Map<String, Object> mistyped = body("lines", List.of(body("productName", name + "x", "amount", 1)));

        assertThat(stock.expect(stock.post(PURCHASES + "?preview=true", named, null, booker), 200)
                .at("/preview/lines/0/priceProposal/price").asInt()).isEqualTo(2);
        assertThat(stock.assertProblem(stock.post(PURCHASES, mistyped, newKey(), booker), 422, "NAME_NOT_RESOLVED")
                .at("/candidates/0/records")).isNotEmpty();
        stock.assertProblem(stock.getAs(StockClient.PRODUCTS + "/" + id(product), booker), 403, "FORBIDDEN");
    }

    @Test // Q-SEC-5, FM-BK-14, FM-BK-15: STOCK_BOOK is needed and enough, for the preview too
    void mergesAndStateChanges_needThePermissionToBook() throws Exception {
        TransitionClient transitions = new TransitionClient(new DivisionClient(mvc, json, units, users));
        JsonNode product = stock.product();
        JsonNode transition = transitions.transition(product);
        JsonNode one = stock.entryOf(product, 5, 1);
        JsonNode other = stock.entryOf(product, 5, 1);
        Map<String, Map<String, Object>> requests = new LinkedHashMap<>();
        requests.put(TransitionClient.MERGES, TransitionClient.merge(one, other));
        requests.put(TransitionClient.STATE_CHANGES, body("lines", List.of(TransitionClient.line(one, transition))));
        for (Map.Entry<String, Map<String, Object>> request : requests.entrySet()) {
            String preview = request.getKey() + "?preview=true";
            stock.assertProblem(stock.post(request.getKey(), request.getValue(), newKey(),
                    allBut(Permission.STOCK_BOOK)), 403, "FORBIDDEN");
            stock.assertProblem(stock.post(preview, request.getValue(), null, allBut(Permission.STOCK_BOOK)), 403,
                    "FORBIDDEN");
            stock.expect(stock.post(preview, request.getValue(), null, stock.userWith(Permission.STOCK_BOOK)), 200);
            stock.expect(stock.post(request.getKey(), request.getValue(), newKey(),
                    stock.userWith(Permission.STOCK_BOOK)), 200);
        }
    }
}
