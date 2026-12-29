package de.tiktak.grocman.stock.domain;

import static de.tiktak.grocman.stock.api.StockClient.decimal;
import static de.tiktak.grocman.stock.api.StockClient.id;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.tiktak.grocman.common.domain.BookingType;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.GrocmanException;
import de.tiktak.grocman.masterdata.domain.UnitService;
import de.tiktak.grocman.stock.api.StockClient;
import de.tiktak.grocman.stock.api.WithdrawalClient;
import de.tiktak.grocman.testsupport.HeldTransactions;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.ParallelRequests;
import de.tiktak.grocman.testsupport.TestUsers;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** FM-BK-8, FM-S-2, Q-NF-2: the entries are chosen on what is there once every other booking has ended. */
@IntegrationTest
class WithdrawalRacesIT {

    private static final BookingHead HEAD = new BookingHead(null, null, null, BookingSource.SYSTEM);

    @Autowired
    private MockMvc mvc;
    @Autowired
    private JsonMapper json;
    @Autowired
    private UnitService units;
    @Autowired
    private TestUsers users;
    @Autowired
    private WithdrawalService service;
    @Autowired
    private PurchaseService purchases;
    @Autowired
    private ReversalService reversals;
    @Autowired
    private PlatformTransactionManager transactionManager;

    private StockClient stock;
    private WithdrawalClient withdrawals;
    private HeldTransactions held;
    private JsonNode product;
    private long purchase;
    private long entry;

    @BeforeEach
    void setUp() throws Exception {
        stock = new StockClient(mvc, json, units, users);
        withdrawals = new WithdrawalClient(stock);
        held = HeldTransactions.readCommitted(transactionManager);
        product = stock.product();
        JsonNode booked = stock.purchase("productId", id(product), "amount", 100, "unit", "g");
        purchase = id(booked.get("transaction"));
        entry = id(booked.at("/entries/0"));
    }

    private static WithdrawalDraft.Line line(JsonNode product, String amount) {
        return new WithdrawalDraft.Line(null, id(product), null, null, new BigDecimal(amount), "g");
    }

    private void consume(WithdrawalDraft.Line... lines) {
        service.book(new WithdrawalDraft(BookingType.CONSUME, HEAD, null, null, List.of(lines)));
    }

    private void consume(String amount) {
        consume(line(product, amount));
    }

    private void buy(String amount) {
        purchases.book(new PurchaseDraft(HEAD, List.of(new PurchaseDraft.Line(id(product), null,
                new BigDecimal(amount), "g", null, null, null, null, null, null, false, null, null, null, false)),
                true));
    }

    private static void assertRefused(Runnable action, String code) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(GrocmanException.class,
                refused -> assertThat(refused.getCode()).isEqualTo(code));
    }

    @Test // FM-BK-8: together too much: only the first is booked
    void twoConsumptions_neverTakeMoreThanThereIs() throws Exception {
        held.race(() -> consume("60"), () -> assertRefused(() -> consume("60"), ErrorCodes.INSUFFICIENT_STOCK));

        withdrawals.assertAmount(entry, "40");
    }

    @Test // FM-BK-8, FM-S-4: the second goes on with the entry after the one the first has used up
    void twoConsumptions_shareTheEntries() throws Exception {
        long next = withdrawals.entry(product, 100);

        held.race(() -> consume("100"), () -> consume("60"));

        withdrawals.assertAmount(entry, "0");
        withdrawals.assertAmount(next, "40");
    }

    @Test // FM-BK-8: a purchase that came first counts, although its entry was not there when the request began
    void consumptionAfterAPurchase_seesTheNewEntry() throws Exception {
        held.race(() -> buy("50"), () -> consume("150"));

        withdrawals.assertAmount(entry, "0");
    }

    @Test // FM-BK-7, FM-BK-8: neither loses anything
    void purchaseAfterAConsumption_keepsBoth() throws Exception {
        held.race(() -> consume("100"), () -> buy("50"));

        withdrawals.assertAmount(entry, "0");
        assertThat(available()).isEqualByComparingTo("50");
    }

    private BigDecimal available() throws Exception {
        return decimal(withdrawals.preview(StockClient.body("productId", id(product)))
                .at("/lines/0/available/amount"));
    }

    @Test // FM-BK-3, FM-BK-8: the entry of a purchase that is being reversed is gone
    void consumptionAfterTheReversalOfThePurchase_findsNothing() throws Exception {
        held.race(() -> reversals.reverse(purchase, HEAD),
                () -> assertRefused(() -> consume("10"), ErrorCodes.INSUFFICIENT_STOCK));

        withdrawals.assertAmount(entry, "0");
    }

    @Test // FM-BK-3, FM-BK-8: a consumption that came first blocks the reversal
    void reversalOfThePurchaseAfterAConsumption_isBlocked() throws Exception {
        held.race(() -> consume("10"),
                () -> assertRefused(() -> reversals.reverse(purchase, HEAD), ErrorCodes.REVERSAL_BLOCKED));

        withdrawals.assertAmount(entry, "90");
    }

    /**
     * FM-BK-8, Q-NF-2: many consumptions of the same products. Two at once: a booking waits at most 3 s for the lock of
     * a product ({@code StoreRepository.LOCK_TIMEOUT_MILLIS}); in a longer queue the waits add up and a slow machine
     * alone could reach the limit.
     */
    @Test
    void manyConsumptions_addUp() throws Exception {
        withdrawals.entry(product, 50);
        JsonNode other = stock.product();
        long otherEntry = withdrawals.entry(other, 1000);

        List<Boolean> booked = new ArrayList<>();
        for (int round = 0; round < 3; round++) {
            booked.addAll(ParallelRequests.run(List.of(
                    () -> tryConsume(line(product, "30"), line(other, "1")),
                    () -> tryConsume(line(other, "1"), line(product, "30")))));
        }

        assertThat(booked).filteredOn(done -> done).hasSize(5);
        assertThat(available()).isZero();
        withdrawals.assertAmount(otherEntry, "995");
    }

    /**
     * FM-BK-8, Q-NF-2: the order of the lines does not decide the order of the locks. The first transaction has
     * consumed the first product and goes on with the second one, the order of every booking, once the consumption that
     * names them the other way round waits for it: one that locked them as named would hold the second product by then,
     * and neither could go on.
     */
    @Test
    void consumptionsOfTheSameProductsInOppositeOrder_doNotDeadlock() throws Exception {
        JsonNode other = stock.product();
        long otherEntry = withdrawals.entry(other, 100);

        held.race(() -> {
            consume("60");
            whenWaitedFor(() -> consume(line(other, "60")));
        }, () -> consume(line(other, "40"), line(product, "40")));

        withdrawals.assertAmount(entry, "0");
        withdrawals.assertAmount(otherEntry, "0");
    }

    /** What the first transaction still does once the second one waits for it. */
    private static void whenWaitedFor(Runnable action) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void beforeCommit(boolean readOnly) {
                action.run();
            }
        });
    }

    private boolean tryConsume(WithdrawalDraft.Line... lines) {
        try {
            consume(lines);
            return true;
        } catch (GrocmanException refused) {
            assertThat(refused.getCode()).isEqualTo(ErrorCodes.INSUFFICIENT_STOCK);
            return false;
        }
    }
}
