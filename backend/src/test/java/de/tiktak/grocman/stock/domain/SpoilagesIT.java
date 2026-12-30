package de.tiktak.grocman.stock.domain;

import static de.tiktak.grocman.stock.api.StockClient.body;
import static de.tiktak.grocman.stock.api.StockClient.decimal;
import static de.tiktak.grocman.stock.api.StockClient.id;
import static de.tiktak.grocman.stock.api.StockClient.newKey;
import static de.tiktak.grocman.stock.api.WithdrawalClient.PREVIEW;
import static de.tiktak.grocman.stock.api.WithdrawalClient.SPOILAGES;
import static de.tiktak.grocman.stock.api.WithdrawalClient.errors;
import static de.tiktak.grocman.stock.api.WithdrawalClient.from;
import static de.tiktak.grocman.stock.api.WithdrawalClient.of;
import static de.tiktak.grocman.stock.api.WithdrawalClient.request;
import static de.tiktak.grocman.stock.api.WithdrawalClient.rows;
import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.common.domain.BookingType;
import de.tiktak.grocman.key.domain.BookingKeyService;
import de.tiktak.grocman.key.domain.BookingTypeService;
import de.tiktak.grocman.key.domain.KeyTypeChange;
import de.tiktak.grocman.key.domain.KeyTypeService;
import de.tiktak.grocman.key.domain.KeyTypeView;
import de.tiktak.grocman.key.domain.ShippedKey;
import de.tiktak.grocman.masterdata.domain.UnitService;
import de.tiktak.grocman.stock.api.StockClient;
import de.tiktak.grocman.stock.api.WithdrawalClient;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.TestUsers;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Spoilage: always a chosen entry, with a reason (FM-BK-9, W19.3). */
@IntegrationTest
class SpoilagesIT {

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
    private BookingTypeService bookingTypes;
    @Autowired
    private KeyTypeService keyTypes;

    private StockClient stock;
    private WithdrawalClient withdrawals;
    private JsonNode product;
    private long mould;

    @BeforeEach
    void setUp() throws Exception {
        stock = new StockClient(mvc, json, units, users);
        withdrawals = new WithdrawalClient(stock);
        product = stock.product();
        mould = keys.findShipped(ShippedKey.SPOILAGE_REASON_MOULD).orElseThrow().id();
    }

    private Map<String, Object> withReason(Map<String, Object> line) {
        return addReason(request(line));
    }

    private Map<String, Object> withReason(Map<String, Object> line, Map<String, Object> second) {
        return addReason(request(line, second));
    }

    private Map<String, Object> addReason(Map<String, Object> request) {
        request.put("keyId", mould);
        return request;
    }

    private ResultActions send(Map<String, Object> request) throws Exception {
        return stock.post(SPOILAGES, request, newKey(), stock.user());
    }

    @Test // FM-BK-9: a part of one entry and the whole of another; what it was worth is in the rows (D50)
    void entries_areThrownAway() throws Exception {
        long part = withdrawals.entry(product, 300, "price", 1);
        long whole = withdrawals.entry(product, 400, "price", 3.99);

        JsonNode answer = stock.expect(send(withReason(from(part, 0.1, "kg"), body("stockEntryId", whole))), 200);

        JsonNode transaction = answer.get("transaction");
        assertThat(transaction.get("type").asString()).isEqualTo("SPOIL");
        assertThat(transaction.at("/key/id").asLong()).isEqualTo(mould);
        assertThat(rows(answer)).containsExactly(part + ":-100", whole + ":-400");
        assertThat(decimal(transaction.at("/rows/0/value"))).isEqualByComparingTo("-0.3333");
        assertThat(decimal(transaction.at("/rows/1/value"))).isEqualByComparingTo("-3.99");
        withdrawals.assertAmount(part, "200");
        withdrawals.assertAmount(whole, "0");
    }

    @Test // FM-BK-9, FM-BK-4, FM-K-2: the reason is required as shipped, and it is one of spoilage
    void reason_isRequiredAsShipped() throws Exception {
        long entry = withdrawals.entry(product, 100);
        long snack = keys.findShipped(ShippedKey.CONSUMPTION_REASON_SNACK).orElseThrow().id();
        Map<String, Object> request = request(from(entry, 1, "g"));

        stock.assertViolations(send(request), "keyId:REQUIRED");
        request.put("keyId", snack);
        stock.assertViolations(send(request), "keyId:UNKNOWN_ID");
        withdrawals.assertAmount(entry, "100");
    }

    @Test // FM-BK-4, FM-BK-9: the key type decides whether a reason is required
    void reason_isOptionalWhenItsKeyTypeSaysSo() throws Exception {
        long entry = withdrawals.entry(product, 100);
        withoutRequiredReason(() -> assertThat(stock.expect(send(request(from(entry, 1, "g"))), 200)
                .get("transaction").has("key")).isFalse());
    }

    private void withoutRequiredReason(ThrowingRunnable action) throws Exception {
        long typeId = bookingTypes.setup(BookingType.SPOIL).keyType().id();
        setRequired(typeId, false);
        try {
            action.run();
        } finally {
            setRequired(typeId, true);
        }
    }

    private interface ThrowingRunnable {

        void run() throws Exception;
    }

    private void setRequired(long typeId, boolean required) {
        KeyTypeView type = keyTypes.get(typeId);
        keyTypes.update(typeId, type.version(), new KeyTypeChange(type.name(), required,
                List.copyOf(type.bookingTypes())));
    }

    @Test // FM-BK-9: never chosen by the server: a product is no entry
    void line_namesAnEntry() throws Exception {
        withdrawals.entry(product, 100);

        stock.assertViolations(send(withReason(body("amount", 1, "unit", "g"))), "lines[0].stockEntryId:NOT_NULL");
        stock.assertViolations(send(withReason(of(product, 1, "g"))), "lines[0].productId:UNKNOWN_PROPERTY");
    }

    @Test // FM-BK-9, FM-S-2: the same refusals as for a consumption of a named entry
    void moreThanTheEntryHas_isRefused() throws Exception {
        long entry = withdrawals.entry(product, 100);
        withdrawals.entry(product, 100);

        JsonNode problem = stock.assertProblem(send(withReason(from(entry, 60, "g"), from(entry, 0.05, "kg"))), 422,
                "STOCK_AMOUNT_EXCEEDED");

        assertThat(errors(problem)).containsExactly("lines[1].amount:STOCK_AMOUNT_EXCEEDED");
        assertThat(decimal(problem.at("/shortages/0/availableAsEntered/amount"))).isEqualByComparingTo("0.04");
        assertThat(problem.at("/shortages/0").has("inOtherStates")).isFalse();
        withdrawals.assertAmount(entry, "100");
    }

    @Test // FM-BK-9, W19.3: proposes the whole entry with its value; says that a reason is needed without asking for it
    void preview_needsNoReason() throws Exception {
        long entry = withdrawals.entry(product, 400, "price", 3.99);

        JsonNode preview = stock.expect(stock.post(SPOILAGES + PREVIEW, request(body("stockEntryId", entry)), null,
                stock.user()), 200).get("preview");

        assertThat(preview.get("keyRequired").asBoolean()).isTrue();
        assertThat(decimal(preview.at("/lines/0/entries/0/taken/amount"))).isEqualByComparingTo("400");
        assertThat(decimal(preview.at("/lines/0/entries/0/value"))).isEqualByComparingTo("3.99");
        withdrawals.assertAmount(entry, "400");
    }

    @Test // FM-BK-3: the entry is there again; blocked while a later booking of it counts
    void spoilage_isReversed() throws Exception {
        long entry = withdrawals.entry(product, 100);
        long partly = id(stock.expect(send(withReason(from(entry, 40, "g"))), 200).get("transaction"));
        long rest = id(stock.expect(send(withReason(body("stockEntryId", entry))), 200).get("transaction"));

        assertThat(stock.assertProblem(stock.reverse(partly), 422, "REVERSAL_BLOCKED").at("/blockedBy/0/type")
                .asString()).isEqualTo("SPOIL");
        stock.expect(stock.reverse(rest), 200);
        withdrawals.assertAmount(entry, "60");
        stock.expect(stock.reverse(partly), 200);
        withdrawals.assertAmount(entry, "100");
    }

    @Test // FM-BK-6: booked once
    void repetition_booksOnce() throws Exception {
        long entry = withdrawals.entry(product, 100);
        String key = newKey();
        Map<String, Object> request = withReason(from(entry, 60, "g"));

        JsonNode first = stock.expect(stock.post(SPOILAGES, request, key, stock.user()), 200);

        assertThat(stock.expect(stock.post(SPOILAGES, request, key, stock.user()), 200)).isEqualTo(first);
        withdrawals.assertAmount(entry, "40");
    }

    @Test // FM-BK-6: the endpoint is part of the request: the same body under the same key is another booking
    void sameBodyAtTheOtherEndpoint_isAnotherRequest() throws Exception {
        long entry = withdrawals.entry(product, 100);
        Map<String, Object> request = request(from(entry, 60, "g"));
        for (List<String> paths : List.of(List.of(SPOILAGES, WithdrawalClient.CONSUMPTIONS),
                List.of(WithdrawalClient.CONSUMPTIONS, SPOILAGES))) {
            String key = newKey();
            withoutRequiredReason(() -> {
                JsonNode first = stock.expect(stock.post(paths.get(0), request, key, stock.user()), 200);
                stock.assertProblem(stock.post(paths.get(1), request, key, stock.user()), 409,
                        "IDEMPOTENCY_KEY_REUSED");
                stock.expect(stock.reverse(id(first.get("transaction"))), 200);
            });
        }
        withdrawals.assertAmount(entry, "100");
    }

    @Test // FM-BK-1: Id of the record it belongs to
    void referenceId_isPositive() throws Exception {
        Map<String, Object> request = withReason(body("stockEntryId", withdrawals.entry(product, 1)));
        request.putAll(body("referenceType", "COOKING", "referenceId", 0));

        stock.assertViolations(send(request), "referenceId:POSITIVE");
    }

    @Test // FM-BK-9, FM-S-2: a used up entry is said before the missing reason
    void closedEntry_isReportedBeforeTheHead() throws Exception {
        long entry = withdrawals.entry(product, 1);
        stock.expect(send(withReason(body("stockEntryId", entry))), 200);
        Map<String, Object> request = request(body("stockEntryId", entry));
        request.put("occurredAt", "2999-01-01T00:00:00Z");

        stock.assertProblem(send(request), 422, "STOCK_ENTRY_CLOSED");
        stock.assertProblem(stock.post(SPOILAGES + PREVIEW, request, null, stock.user()), 422, "STOCK_ENTRY_CLOSED");
    }
}
