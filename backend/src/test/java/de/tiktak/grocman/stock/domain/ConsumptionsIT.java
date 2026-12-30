package de.tiktak.grocman.stock.domain;

import static de.tiktak.grocman.stock.api.StockClient.TRANSACTIONS;
import static de.tiktak.grocman.stock.api.StockClient.body;
import static de.tiktak.grocman.stock.api.StockClient.decimal;
import static de.tiktak.grocman.stock.api.StockClient.id;
import static de.tiktak.grocman.stock.api.StockClient.newKey;
import static de.tiktak.grocman.stock.api.WithdrawalClient.CONSUMPTIONS;
import static de.tiktak.grocman.stock.api.WithdrawalClient.PREVIEW;
import static de.tiktak.grocman.stock.api.WithdrawalClient.errors;
import static de.tiktak.grocman.stock.api.WithdrawalClient.from;
import static de.tiktak.grocman.stock.api.WithdrawalClient.of;
import static de.tiktak.grocman.stock.api.WithdrawalClient.request;
import static de.tiktak.grocman.stock.api.WithdrawalClient.rows;
import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.key.domain.BookingKeyService;
import de.tiktak.grocman.key.domain.ShippedKey;
import de.tiktak.grocman.masterdata.domain.UnitService;
import de.tiktak.grocman.stock.api.StockClient;
import de.tiktak.grocman.stock.api.WithdrawalClient;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.TestUsers;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.transaction.PlatformTransactionManager;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Consumption, the choice of its entries and its preview (FM-BK-8, FM-S-4, FM-ST-2, FM-U-5). */
@IntegrationTest
class ConsumptionsIT {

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
    private WithdrawalClient withdrawals;
    private LedgerActions actions;
    private JsonNode product;

    @BeforeEach
    void setUp() throws Exception {
        stock = new StockClient(mvc, json, units, users);
        withdrawals = new WithdrawalClient(stock);
        actions = new LedgerActions(ledger, entityManager, transactionManager);
        product = stock.product();
    }

    private JsonNode refused(String code, Map<String, Object> request) throws Exception {
        return stock.assertProblem(withdrawals.send(request), 422, code);
    }

    /** A part of the entry in a state of its own. */
    private long boiled(long entry, String part, JsonNode state) throws Exception {
        long booking = actions.splitOff(entry, part, id(state));
        return stock.transaction(booking).at("/rows/1/stockEntryId").asLong();
    }

    @Test // FM-BK-8, FM-S-4: opened first, then by due date; used up entries are closed, the last keeps its rest
    void product_isTakenFromTheEntriesInTheirOrder() throws Exception {
        long never = withdrawals.entry(product, 100);
        long late = withdrawals.entry(product, 100, "dueDate", "2030-02-01");
        long early = withdrawals.entry(product, 100, "dueDate", "2030-01-01", "price", 1.99);
        long opened = withdrawals.entry(product, 50, "dueDate", "2030-03-01", "opened", true);
        long other = withdrawals.entry(stock.product(), 100, "opened", true);

        JsonNode answer = withdrawals.consume(of(product, 0.2, "kg"));

        assertThat(rows(answer)).containsExactly(opened + ":-50", early + ":-100", late + ":-50");
        withdrawals.assertAmount(opened, "0");
        withdrawals.assertAmount(early, "0");
        withdrawals.assertAmount(late, "50");
        withdrawals.assertAmount(never, "100");
        withdrawals.assertAmount(other, "100");
        JsonNode transaction = answer.get("transaction");
        assertThat(transaction.get("type").asString()).isEqualTo("CONSUME");
        assertThat(transaction.has("key")).isFalse(); // FM-BK-4: not required
        assertThat(decimal(transaction.at("/rows/0/enteredAmount"))).isEqualByComparingTo("0.05"); // FM-U-5
        assertThat(decimal(transaction.at("/rows/1/enteredAmount"))).isEqualByComparingTo("0.1");
        assertThat(transaction.at("/rows/1/enteredUnit/abbreviation").asString()).isEqualTo("kg");
        assertThat(decimal(transaction.at("/rows/1/value"))).isEqualByComparingTo("-1.99"); // D50
        assertThat(answer.get("entries")).hasSize(3);
        assertThat(answer.at("/entries/2")).isEqualTo(stock.entry(late));
        assertThat(answer.has("preview")).isFalse();
        assertThat(stock.transaction(id(transaction))).isEqualTo(transaction);
    }

    @Test // FM-BK-8, FM-S-4: the user may choose any other entry; only that one is touched
    void namedEntry_isTheOnlyOneTakenFrom() throws Exception {
        long first = withdrawals.entry(product, 100, "opened", true);
        long chosen = withdrawals.entry(product, 100, "price", 1);

        JsonNode answer = withdrawals.consume(from(chosen, 33.3333, "g"));

        assertThat(rows(answer)).containsExactly(chosen + ":-33.3333");
        assertThat(decimal(answer.at("/transaction/rows/0/value"))).isEqualByComparingTo("-0.3333");
        withdrawals.assertAmount(first, "100");
        withdrawals.assertAmount(chosen, "66.6667");
    }

    @Test // FM-BK-8, W19.2 "everything": without amount and unit the whole entry
    void entryWithoutAmount_isUsedUp() throws Exception {
        long entry = withdrawals.entry(product, 12.5);

        JsonNode answer = withdrawals.consume(body("stockEntryId", entry));

        assertThat(rows(answer)).containsExactly(entry + ":-12.5");
        assertThat(answer.at("/transaction/rows/0").has("enteredAmount")).isFalse();
        withdrawals.assertAmount(entry, "0");
    }

    @Test // FM-S-2, FM-BK-8: exactly everything can be taken, one unit of the fourth decimal place more cannot
    void wholeStock_isTheLimit() throws Exception {
        long first = withdrawals.entry(product, 100);
        long second = withdrawals.entry(product, 0.5);

        JsonNode problem = refused("INSUFFICIENT_STOCK", request(of(product, 100.5001, "g")));
        assertThat(decimal(problem.at("/shortages/0/available/amount"))).isEqualByComparingTo("100.5");
        assertThat(decimal(problem.at("/shortages/0/missing/amount"))).as("exact").isEqualByComparingTo("0.0001");
        withdrawals.assertAmount(first, "100");

        withdrawals.consume(of(product, 100.5, "g"));
        withdrawals.assertAmount(first, "0");
        withdrawals.assertAmount(second, "0");

        assertThat(decimal(refused("INSUFFICIENT_STOCK", request(of(product, 1, "g")))
                .at("/shortages/0/available/amount"))).isZero();
    }

    @Test // FM-BK-8: what is there is named exactly in the stock unit and, for display, in the unit entered
    void insufficientStock_namesTheAvailableAmount() throws Exception {
        withdrawals.entry(product, 1250);
        JsonNode never = stock.product();

        JsonNode problem = refused("INSUFFICIENT_STOCK", request(of(product, 1.5, "kg"), of(never, 1, "g"),
                of(product, 1, "g")));

        assertThat(errors(problem)).containsExactly("lines[0].amount:INSUFFICIENT_STOCK",
                "lines[1].amount:INSUFFICIENT_STOCK", "lines[2].amount:INSUFFICIENT_STOCK");
        assertThat(problem.at("/errors/0/message").asString()).contains("1250 g")
                .contains(product.get("name").asString());
        JsonNode shortage = problem.at("/shortages/0");
        assertThat(shortage.get("field").asString()).isEqualTo("lines[0].amount");
        assertThat(decimal(shortage.at("/requested/amount"))).isEqualByComparingTo("1500");
        assertThat(decimal(shortage.at("/available/amount"))).isEqualByComparingTo("1250");
        assertThat(shortage.at("/available/unit")).isEqualTo(product.get("stockUnit"));
        assertThat(decimal(shortage.at("/missing/amount"))).isEqualByComparingTo("250");
        assertThat(shortage.at("/missing/unit")).isEqualTo(product.get("stockUnit"));
        assertThat(shortage.at("/missing/unit/kind").asString()).isEqualTo("WEIGHT"); // FM-U
        assertThat(decimal(shortage.at("/availableAsEntered/amount"))).isEqualByComparingTo("1.25");
        assertThat(shortage.at("/availableAsEntered/unit/abbreviation").asString()).isEqualTo("kg");
        assertThat(shortage.has("inOtherStates")).isFalse();
        assertThat(decimal(problem.at("/shortages/2/available/amount"))).isZero(); // the first line has it all
        assertThat(problem.has("blockedBy")).isFalse();
    }

    @Test // Q-I18N-3: the message has the decimal separator of its language
    void insufficientStock_isSaidInTheLanguageOfTheRequest() throws Exception {
        withdrawals.entry(product, 1.5);

        String answer = mvc.perform(MockMvcRequestBuilders.post(CONSUMPTIONS).with(stock.user())
                .contentType(MediaType.APPLICATION_JSON).header(HttpHeaders.ACCEPT_LANGUAGE, "de")
                .header("Idempotency-Key", newKey()).content(json.writeValueAsString(request(of(product, 2, "g")))))
                .andReturn().getResponse().getContentAsString();

        assertThat(json.readTree(answer).at("/errors/0/message").asString()).contains("nur 1,5 g");
    }

    @Test // FM-BK-8, FM-S-2: a named entry does not lend from others; a used up one is refused before anything else
    void namedEntry_isRefusedBeyondItsAmountAndWhenClosed() throws Exception {
        long entry = withdrawals.entry(product, 100);
        withdrawals.entry(product, 100);

        JsonNode exceeded = refused("STOCK_AMOUNT_EXCEEDED", request(from(entry, 100.0001, "g")));
        assertThat(errors(exceeded)).containsExactly("lines[0].amount:STOCK_AMOUNT_EXCEEDED");
        assertThat(decimal(exceeded.at("/shortages/0/available/amount"))).isEqualByComparingTo("100");
        assertThat(decimal(exceeded.at("/shortages/0/missing/amount"))).isEqualByComparingTo("0.0001");

        withdrawals.consume(body("stockEntryId", entry));
        assertThat(errors(refused("STOCK_ENTRY_CLOSED", request(of(product, 1, "nonsense"), from(entry, 1, "g")))))
                .containsExactly("lines[1].stockEntryId:STOCK_ENTRY_CLOSED");
        stock.assertProblem(stock.post(CONSUMPTIONS + PREVIEW, request(from(entry, 1, "g")), null, stock.user()),
                422, "STOCK_ENTRY_CLOSED");
    }

    @Test // FM-BK-8, FM-BK-1: lines share the stock, a named entry is served first; one row per entry
    void linesForTheSameStock_shareIt() throws Exception {
        long first = withdrawals.entry(product, 100, "opened", true);
        long second = withdrawals.entry(product, 100);

        JsonNode answer = withdrawals.consume(of(product, 50, "g"), of(product, 60, "g"), from(first, 0.08, "kg"));

        assertThat(rows(answer)).containsExactlyInAnyOrder(first + ":-100", second + ":-90");
        answer.at("/transaction/rows").forEach(row -> {
            boolean mixed = row.get("stockEntryId").asLong() == first; // 20 g and 0.08 kg
            assertThat(row.has("enteredAmount")).isEqualTo(!mixed);
        });
        withdrawals.assertAmount(second, "10");

        JsonNode problem = refused("INSUFFICIENT_STOCK", request(of(product, 6, "g"), of(product, 5, "g")));
        assertThat(errors(problem)).containsExactly("lines[1].amount:INSUFFICIENT_STOCK");
        assertThat(decimal(problem.at("/shortages/0/available/amount"))).isEqualByComparingTo("4");

        assertThat(errors(refused("STOCK_AMOUNT_EXCEEDED", request(body("stockEntryId", second),
                from(second, 1, "g"))))).containsExactly("lines[1].amount:STOCK_AMOUNT_EXCEEDED");
    }

    @Test // FM-ST-2, FM-ST-6: without a state only fresh stock, with one only stock in that state
    void state_decidesWhichEntriesCount() throws Exception {
        JsonNode state = stock.state();
        long fresh = withdrawals.entry(product, 100, "price", 1);
        long boiled = boiled(fresh, "30", state);

        assertThat(decimal(refused("INSUFFICIENT_STOCK", request(of(product, 71, "g")))
                .at("/shortages/0/available/amount"))).isEqualByComparingTo("70");
        withdrawals.consume(of(product, 70, "g"));
        withdrawals.assertAmount(fresh, "0");
        withdrawals.assertAmount(boiled, "30");

        stock.putMaster("/api/v1/states/" + id(state), body("name", state.get("name"), "color", "#AA3300", "active",
                false, "version", state.get("version"))); // what is there can still be used up
        Map<String, Object> line = of(product, 30, "g");
        line.put("stateId", id(state));
        assertThat(withdrawals.preview(line).at("/lines/0/state/id").asLong()).isEqualTo(id(state));
        assertThat(rows(withdrawals.consume(line))).containsExactly(boiled + ":-30");
    }

    @Test // FM-U-3, FM-P-4: a package counts as its barcode says: that of the entry, or the one scanned
    void packages_areConvertedWithTheirBarcode() throws Exception {
        JsonNode pack = stock.packageUnit();
        JsonNode penne = stock.product("purchaseUnitId", id(pack));
        long barcode = id(stock.barcode(penne, 500));
        String unit = pack.get("abbreviation").asString();
        long entry = id(stock.purchase("productId", id(penne), "productBarcodeId", barcode, "amount", 3)
                .at("/entries/0"));

        withdrawals.consume(from(entry, 1, unit));
        withdrawals.assertAmount(entry, "1000");
        stock.assertViolations(withdrawals.send(request(of(penne, 1, unit))), "lines[0].unit:CONVERSION_NOT_FOUND");
        Map<String, Object> scanned = of(penne, 1, unit);
        scanned.put("productBarcodeId", barcode);
        withdrawals.consume(scanned);
        withdrawals.assertAmount(entry, "500");
    }

    @Test // FM-BK-8, FM-P-3, API-C-9: everything wrong with a request is named together
    void violations_areReportedTogether() throws Exception {
        long entry = withdrawals.entry(product, 100);
        JsonNode salt = stock.product("stockTracked", false);
        long foreign = id(stock.barcode(stock.product(), 10));
        Map<String, Object> request = request(
                body("amount", 1, "unit", "g"),
                body("productId", Long.MAX_VALUE, "stateId", Long.MAX_VALUE, "amount", 1, "unit", "g"),
                of(salt, 1, "g"),
                body("productId", id(product), "unit", "g"),
                body("productId", id(product), "amount", 1),
                of(product, 1, "nonsense"),
                of(product, 1, "ml"),
                of(product, 99999999999L, "kg"),
                body("productId", id(product), "productBarcodeId", foreign, "amount", 1, "unit", "g"),
                body("stockEntryId", entry, "productId", id(product), "stateId", 1, "productBarcodeId", foreign),
                body("stockEntryId", Long.MAX_VALUE),
                body("stockEntryId", entry, "unit", "g"));
        request.putAll(body("keyId", Long.MAX_VALUE, "occurredAt", "2999-01-01T00:00:00Z", "referenceType",
                "STOCKTAKING"));

        stock.assertViolations(withdrawals.send(request), "keyId:UNKNOWN_ID", "occurredAt:DATE_IN_FUTURE",
                "referenceType:INVALID", "referenceId:REQUIRED",
                "lines[0].productId:REQUIRED", "lines[1].productId:UNKNOWN_ID", "lines[1].stateId:UNKNOWN_ID",
                "lines[2].productId:PRODUCT_NOT_STOCK_TRACKED", "lines[3].amount:REQUIRED",
                "lines[4].unit:REQUIRED", "lines[5].unit:UNIT_UNKNOWN", "lines[6].unit:CONVERSION_NOT_FOUND",
                "lines[7].amount:CONVERSION_OUT_OF_RANGE", "lines[8].productBarcodeId:BARCODE_NOT_OF_PRODUCT",
                "lines[9].productId:INVALID", "lines[9].stateId:INVALID", "lines[9].productBarcodeId:INVALID",
                "lines[10].stockEntryId:UNKNOWN_ID", "lines[11].amount:REQUIRED");
        withdrawals.assertAmount(entry, "100");
    }

    @Test // API-C-9: values that are wrong by themselves
    void amounts_areCheckedByThemselves() throws Exception {
        stock.assertViolations(withdrawals.send(body("lines", List.of())), "lines:NOT_EMPTY");
        stock.assertViolations(withdrawals.send(request(of(product, 0, "g"), of(product, -1, "g"),
                of(product, 0.00001, "g"))), "lines[0].amount:POSITIVE", "lines[1].amount:POSITIVE",
                "lines[2].amount:AMOUNT");
    }

    @Test // FM-P-3, FM-P-8: what is left of a product that is inactive, or no longer tracked, can be used up
    void leftoversOfRetiredProducts_canBeConsumed() throws Exception {
        long entry = withdrawals.entry(product, 100);
        stock.patchMaster(StockClient.PRODUCTS, body("products", List.of(body("id", id(product),
                "version", product.get("version"), "active", false))));
        withdrawals.consume(of(product, 10, "g"));

        long version = stock.master(StockClient.PRODUCTS + "/" + id(product)).get("version").asLong();
        stock.patchMaster(StockClient.PRODUCTS, body("products", List.of(body("id", id(product), "version", version,
                "stockTracked", false))));
        stock.assertViolations(withdrawals.send(request(of(product, 10, "g"))),
                "lines[0].productId:PRODUCT_NOT_STOCK_TRACKED");
        withdrawals.consume(body("stockEntryId", entry));
        withdrawals.assertAmount(entry, "0");
    }

    @Test // FM-BK-1, FM-BK-4, FM-BK-5, FM-BK-8: key, time, note and the cooking session it belongs to
    void head_isStored() throws Exception {
        withdrawals.entry(product, 100);
        long reason = keys.findShipped(ShippedKey.CONSUMPTION_REASON_COOKING).orElseThrow().id();
        Map<String, Object> request = request(of(product, 10, "g"));
        request.putAll(body("keyId", reason, "occurredAt", "2026-02-03T10:00:00Z", "note", " soup ",
                "referenceType", "COOKING", "referenceId", 7));

        JsonNode transaction = stock.expect(withdrawals.send(request), 200).get("transaction");

        assertThat(transaction.at("/key/id").asLong()).isEqualTo(reason);
        assertThat(transaction.get("occurredAt").asString()).isEqualTo("2026-02-03T10:00:00Z");
        assertThat(transaction.get("note").asString()).isEqualTo("soup");
        assertThat(transaction.get("referenceType").asString()).isEqualTo("COOKING");
        assertThat(transaction.get("referenceId").asInt()).isEqualTo(7);

        Map<String, Object> onlyId = request(of(product, 10, "g"));
        onlyId.put("referenceId", 7);
        stock.assertViolations(withdrawals.send(onlyId), "referenceType:REQUIRED");
        for (long invalid : new long[] {0, -7}) {
            onlyId.putAll(body("referenceType", "COOKING", "referenceId", invalid));
            stock.assertViolations(withdrawals.send(onlyId), "referenceId:POSITIVE");
        }
    }

    @Test // FM-U-5: the second entry gives 0.04 g to the first line, nothing in kg, and 500 g to the second
    void sharesThatRoundToZero_loseNoEnteredAmount() throws Exception {
        long first = withdrawals.entry(product, 999.96, "dueDate", "2030-01-01");
        long second = withdrawals.entry(product, 600);

        JsonNode answer = withdrawals.consume(of(product, 1, "kg"), of(product, 0.5, "kg"));

        assertThat(rows(answer)).containsExactly(first + ":-999.96", second + ":-500.04");
        assertThat(decimal(answer.at("/transaction/rows/0/enteredAmount"))).isEqualByComparingTo("1");
        assertThat(decimal(answer.at("/transaction/rows/1/enteredAmount"))).isEqualByComparingTo("0.5");
    }

    @Test // FM-U-5: whatever is rounded, the rows together record exactly what was entered
    void enteredAmountsOfTheRows_addUp() throws Exception {
        for (double grams : new double[] {333.33, 0.04, 333.37, 0.04, 900}) {
            withdrawals.entry(product, grams);
        }

        JsonNode answer = withdrawals.consume(of(product, 0.5, "kg"), of(product, 0.7777, "kg"));

        BigDecimal entered = BigDecimal.ZERO;
        for (JsonNode row : answer.at("/transaction/rows")) {
            entered = entered.add(row.has("enteredAmount") ? decimal(row.get("enteredAmount")) : BigDecimal.ZERO);
        }
        assertThat(entered).isEqualByComparingTo("1.2777");
    }

    @Test // FM-BK-8, FM-ST-5, FM-ST-6: says which stock was looked at, and what there is in other states
    void shortage_namesTheStockInOtherStates() throws Exception {
        JsonNode state = stock.state();
        long fresh = withdrawals.entry(product, 100);
        boiled(fresh, "30", state);
        Map<String, Object> inState = of(product, 31, "g");
        inState.put("stateId", id(state));

        JsonNode problem = refused("INSUFFICIENT_STOCK", request(of(product, 71, "g")));
        assertThat(problem.at("/errors/0/message").asString()).contains("70 g").contains("without a state");
        assertThat(decimal(problem.at("/shortages/0/available/amount"))).isEqualByComparingTo("70");
        assertThat(decimal(problem.at("/shortages/0/inOtherStates/amount"))).isEqualByComparingTo("30");
        assertThat(problem.at("/shortages/0/inOtherStates/unit")).isEqualTo(product.get("stockUnit"));

        JsonNode ofState = refused("INSUFFICIENT_STOCK", request(inState));
        assertThat(errors(ofState)).containsExactly("lines[0].amount:INSUFFICIENT_STOCK_IN_STATE");
        assertThat(ofState.at("/errors/0/message").asString()).contains("30 g")
                .contains(state.get("name").asString());
        assertThat(decimal(ofState.at("/shortages/0/inOtherStates/amount"))).isEqualByComparingTo("70");

        JsonNode both = refused("INSUFFICIENT_STOCK", request(of(product, 71, "g"), inState));
        assertThat(both.at("/shortages/0").has("inOtherStates")).isFalse(); // the other line takes it
    }

    @Test // FM-BK-8, FM-ST-6: nothing without a state, but something in one; preview and refusal say the same
    void stockOnlyInAState_isNamedByPreviewAndRefusal() throws Exception {
        long entry = withdrawals.entry(product, 30);
        boiled(entry, "30", stock.state());

        JsonNode shortage = refused("INSUFFICIENT_STOCK", request(of(product, 0.01, "kg"))).at("/shortages/0");
        JsonNode line = withdrawals.preview(of(product, 0.01, "kg")).at("/lines/0");

        assertThat(decimal(shortage.at("/available/amount"))).isZero();
        assertThat(decimal(shortage.at("/inOtherStates/amount"))).isEqualByComparingTo("30");
        for (String name : List.of("requested", "available", "availableAsEntered", "inOtherStates")) {
            assertThat(line.get(name)).as(name).isNotNull().isEqualTo(shortage.get(name));
        }
        assertThat(decimal(line.at("/missing/amount"))).isEqualByComparingTo("10");
        assertThat(line.get("entries")).isEmpty();
    }

    @Test // FM-BK-8, FM-ST-6: per line only its own product, only the states it does not take from, never for an entry
    void inOtherStates_isThatOfTheLine() throws Exception {
        JsonNode state = stock.state();
        long fresh = withdrawals.entry(product, 100);
        boiled(fresh, "30", state);
        JsonNode scarce = stock.product();
        boiled(withdrawals.entry(scarce, 20), "5", state);

        JsonNode lines = withdrawals.preview(of(product, 50, "g"), of(scarce, 40, "g"), from(fresh, 10, "g"))
                .get("lines");

        assertThat(lines.get(0).has("missing")).isFalse();
        assertThat(decimal(lines.at("/0/inOtherStates/amount"))).isEqualByComparingTo("30");
        assertThat(decimal(lines.at("/1/missing/amount"))).isEqualByComparingTo("25");
        assertThat(decimal(lines.at("/1/inOtherStates/amount"))).isEqualByComparingTo("5");
        assertThat(lines.get(2).has("inOtherStates")).isFalse();
    }

    @Test // FM-BK-8, FM-S-2: the entry named is what counts, whatever state it is in
    void exceededEntryInAState_isAnEntryWithTooLittle() throws Exception {
        long boiled = boiled(withdrawals.entry(product, 100), "30", stock.state());

        JsonNode problem = refused("STOCK_AMOUNT_EXCEEDED", request(from(boiled, 31, "g")));

        assertThat(errors(problem)).containsExactly("lines[0].amount:STOCK_AMOUNT_EXCEEDED");
        assertThat(decimal(problem.at("/shortages/0/available/amount"))).isEqualByComparingTo("30");
        assertThat(problem.at("/shortages/0").has("inOtherStates")).isFalse();
    }

    @Test // FM-BK-8, FM-S-2: who names a used up entry sees an old state: said before key and time are judged
    void closedEntry_isReportedBeforeTheHead() throws Exception {
        long entry = withdrawals.entry(product, 1);
        withdrawals.consume(body("stockEntryId", entry));
        Map<String, Object> request = request(body("stockEntryId", entry));
        request.putAll(body("keyId", Long.MAX_VALUE, "occurredAt", "2999-01-01T00:00:00Z", "referenceId", 1));

        refused("STOCK_ENTRY_CLOSED", request);
        stock.assertProblem(stock.post(CONSUMPTIONS + PREVIEW, request, null, stock.user()), 422,
                "STOCK_ENTRY_CLOSED");
    }

    @Test // FM-BK-8, API-STOCK: the preview shows what the booking does, entry by entry, and books nothing
    void preview_showsTheProposal() throws Exception {
        long late = withdrawals.entry(product, 100, "dueDate", "2030-02-01");
        long early = withdrawals.entry(product, 100, "dueDate", "2030-01-01", "price", 1.99);
        long unused = withdrawals.entry(product, 100);

        JsonNode preview = withdrawals.preview(of(product, 0.15, "kg"), of(product, 20, "g"));

        assertThat(preview.get("keyRequired").asBoolean()).isFalse();
        JsonNode line = preview.at("/lines/0");
        assertThat(line.at("/product/id").asLong()).isEqualTo(id(product));
        assertThat(line.has("state")).isFalse();
        assertThat(line.has("missing")).isFalse();
        assertThat(decimal(line.get("amount"))).isEqualByComparingTo("0.15");
        assertThat(line.at("/unit/abbreviation").asString()).isEqualTo("kg");
        assertThat(decimal(line.at("/requested/amount"))).isEqualByComparingTo("150");
        assertThat(decimal(line.at("/available/amount"))).isEqualByComparingTo("300");
        assertThat(decimal(line.at("/availableAsEntered/amount"))).isEqualByComparingTo("0.3");
        assertThat(line.at("/availableAsEntered/unit")).isEqualTo(line.get("unit"));
        assertThat(line.get("entries")).hasSize(3);
        assertThat(line.at("/entries/0/entry")).isEqualTo(stock.entry(early));
        assertThat(decimal(line.at("/entries/0/taken/amount"))).isEqualByComparingTo("100");
        assertThat(decimal(line.at("/entries/0/value"))).isEqualByComparingTo("1.99");
        assertThat(decimal(line.at("/entries/0/rest/amount"))).isZero();
        assertThat(id(line.at("/entries/1/entry"))).isEqualTo(late);
        assertThat(decimal(line.at("/entries/1/taken/amount"))).isEqualByComparingTo("50");
        assertThat(line.at("/entries/1").has("value")).isFalse();
        assertThat(decimal(line.at("/entries/1/rest/amount"))).isEqualByComparingTo("30"); // after both lines
        assertThat(id(line.at("/entries/2/entry"))).isEqualTo(unused);
        assertThat(line.at("/entries/2").has("taken")).isFalse();
        assertThat(decimal(preview.at("/lines/1/available/amount"))).isEqualByComparingTo("150");
        withdrawals.assertAmount(early, "100");
        withdrawals.assertAmount(late, "100");
    }

    @Test // FM-BK-8: a shortfall is shown, not refused
    void preview_showsWhatIsMissing() throws Exception {
        long entry = withdrawals.entry(product, 100);

        JsonNode preview = withdrawals.preview(of(product, 130, "g"), from(entry, 0.13, "kg"));

        assertThat(decimal(preview.at("/lines/0/missing/amount"))).isEqualByComparingTo("130"); // the entry is served
        assertThat(decimal(preview.at("/lines/1/missing/amount"))).isEqualByComparingTo("30");
        assertThat(decimal(preview.at("/lines/1/available/amount"))).isEqualByComparingTo("100");
        assertThat(preview.at("/lines/1/stockEntryId").asLong()).isEqualTo(entry);
    }

    @Test // W19.2: before an amount is entered a product shows what there is, an entry proposes all of it
    void previewWithoutAmount_showsTheStock() throws Exception {
        long entry = withdrawals.entry(product, 100);

        JsonNode preview = withdrawals.preview(body("productId", id(product), "unit", "kg"));
        JsonNode line = preview.at("/lines/0");
        assertThat(line.has("requested")).isFalse();
        assertThat(line.has("missing")).isFalse();
        assertThat(decimal(line.at("/availableAsEntered/amount"))).isEqualByComparingTo("0.1");
        assertThat(line.at("/entries/0").has("taken")).isFalse();

        JsonNode whole = withdrawals.preview(body("stockEntryId", entry)).at("/lines/0");
        assertThat(decimal(whole.at("/requested/amount"))).isEqualByComparingTo("100");
        assertThat(whole.has("availableAsEntered")).isFalse();
        assertThat(decimal(whole.at("/entries/0/rest/amount"))).isZero();
        stock.assertViolations(stock.post(CONSUMPTIONS + PREVIEW, request(body("productId", id(product), "amount",
                1)), null, stock.user()), "lines[0].unit:REQUIRED");
    }

    @Test // FM-BK-4: the preview proposes the key and says when one is wrong
    void preview_checksTheKey() throws Exception {
        withdrawals.entry(product, 100);
        long reason = keys.findShipped(ShippedKey.CONSUMPTION_REASON_SNACK).orElseThrow().id();
        Map<String, Object> request = request(of(product, 1, "g"));
        request.put("keyId", reason);
        assertThat(stock.expect(stock.post(CONSUMPTIONS + PREVIEW, request, null, stock.user()), 200)
                .at("/preview/key/id").asLong()).isEqualTo(reason);

        request.put("keyId", Long.MAX_VALUE);
        stock.assertViolations(stock.post(CONSUMPTIONS + PREVIEW, request, null, stock.user()), "keyId:UNKNOWN_ID");
    }

    @Test // FM-BK-3: every entry has its amount again, the closed ones are open, and all of it counts again
    void consumptionOverSeveralEntries_isReversed() throws Exception {
        long first = withdrawals.entry(product, 100, "dueDate", "2030-01-01", "price", 1.99);
        long second = withdrawals.entry(product, 100);
        long booking = id(withdrawals.consume(of(product, 150, "g")).get("transaction"));

        JsonNode reversal = stock.expect(stock.reverse(booking), 200);

        assertThat(rows(reversal)).containsExactly(first + ":100", second + ":50");
        withdrawals.assertAmount(first, "100");
        withdrawals.assertAmount(second, "100");
        assertThat(decimal(stock.entry(first).get("value"))).isEqualByComparingTo("1.99");
        withdrawals.consume(of(product, 200, "g"));
    }

    @Test // FM-BK-3: a later booking of one of the entries is enough to block it
    void laterConsumption_blocksTheReversal() throws Exception {
        withdrawals.entry(product, 100, "dueDate", "2030-01-01");
        long second = withdrawals.entry(product, 100);
        long booking = id(withdrawals.consume(of(product, 150, "g")).get("transaction"));
        long later = id(withdrawals.consume(from(second, 1, "g")).get("transaction"));

        JsonNode problem = stock.assertProblem(stock.reverse(booking), 422, "REVERSAL_BLOCKED");

        assertThat(problem.at("/blockedBy/0/id").asLong()).isEqualTo(later);
        assertThat(problem.has("shortages")).isFalse();
        stock.expect(stock.reverse(later), 200);
        stock.expect(stock.reverse(booking), 200);
        withdrawals.assertAmount(second, "100");
    }

    @Test // FM-BK-6: repeated with the same key it is booked once; a refused one leaves the key free
    void repetition_booksOnce() throws Exception {
        long entry = withdrawals.entry(product, 100);
        String key = newKey();
        stock.assertProblem(stock.post(CONSUMPTIONS, request(of(product, 101, "g")), key, stock.user()), 422,
                "INSUFFICIENT_STOCK");
        Map<String, Object> request = request(of(product, 60, "g"));

        JsonNode first = stock.expect(stock.post(CONSUMPTIONS, request, key, stock.user()), 200);
        JsonNode second = stock.expect(stock.post(CONSUMPTIONS, request, key, stock.user()), 200);

        assertThat(second).isEqualTo(first);
        withdrawals.assertAmount(entry, "40");
        stock.assertViolations(stock.post(CONSUMPTIONS, request, null, stock.user()), "Idempotency-Key:REQUIRED");
        stock.assertProblem(stock.post(TRANSACTIONS + "/" + id(first.get("transaction")) + "/reversal", body(), key,
                stock.user()), 409, "IDEMPOTENCY_KEY_REUSED");
    }
}
