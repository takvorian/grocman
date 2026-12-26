package de.tiktak.grocman.stock.domain;

import static de.tiktak.grocman.stock.api.StockClient.ENTRIES;
import static de.tiktak.grocman.stock.api.StockClient.STOCK_USER;
import static de.tiktak.grocman.stock.api.StockClient.body;
import static de.tiktak.grocman.stock.api.StockClient.decimal;
import static de.tiktak.grocman.stock.api.StockClient.id;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.tiktak.grocman.common.error.BusinessRuleException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.GrocmanException;
import de.tiktak.grocman.masterdata.domain.UnitService;
import de.tiktak.grocman.stock.api.StockClient;
import de.tiktak.grocman.testsupport.HeldTransactions;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.ParallelRequests;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Bookings on the same entry at the same time (Q-NF-2, FM-S-2, FM-BK-3). */
@IntegrationTest
class BookingRacesIT {

    private static final BookingHead HEAD = new BookingHead(null, null, null, BookingSource.SYSTEM);

    @Autowired
    private MockMvc mvc;
    @Autowired
    private JsonMapper json;
    @Autowired
    private UnitService units;
    @Autowired
    private StockLedger ledger;
    @Autowired
    private ReversalService reversals;
    @Autowired
    private EntityManager entityManager;
    @Autowired
    private PlatformTransactionManager transactionManager;

    private StockClient stock;
    private LedgerActions actions;
    private HeldTransactions held;
    private long purchase;
    private long entry;

    @BeforeEach
    void setUp() throws Exception {
        stock = new StockClient(mvc, json, units);
        actions = new LedgerActions(ledger, entityManager, transactionManager);
        held = HeldTransactions.readCommitted(transactionManager);
        JsonNode booked = stock.purchase("productId", id(stock.product()), "amount", 100, "unit", "g");
        purchase = id(booked.get("transaction"));
        entry = id(booked.get("entries").get(0));
    }

    private void assertAmount(String expected) throws Exception {
        assertThat(decimal(stock.entry(entry).at("/stockAmount/amount"))).isEqualByComparingTo(expected);
    }

    private static void assertRefused(Runnable action, String code) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(GrocmanException.class,
                refused -> assertThat(refused.getCode()).isEqualTo(code));
    }

    @Test // Q-NF-2: the second booking sees what the first left
    void twoBookings_loseNoUpdate() throws Exception {
        held.race(() -> actions.consume(entry, "60"), () -> actions.consume(entry, "40"));

        assertAmount("0");
    }

    @Test // FM-S-2: never negative
    void twoBookings_neverTakeMoreThanThereIs() throws Exception {
        held.race(() -> actions.consume(entry, "60"),
                () -> assertRefused(() -> actions.consume(entry, "60"), ErrorCodes.STOCK_AMOUNT_EXCEEDED));

        assertAmount("40");
    }

    @Test // FM-S-2: many at once
    void manyBookings_addUp() throws Exception {
        List<Boolean> booked = ParallelRequests.run(6, () -> {
            try {
                actions.consume(entry, "30");
                return true;
            } catch (BusinessRuleException refused) {
                return false;
            }
        });

        assertThat(booked).filteredOn(done -> done).hasSize(3);
        assertAmount("10");
    }

    @Test // FM-BK-3: a booking that came first blocks the reversal
    void reversalAfterABooking_isBlocked() throws Exception {
        held.race(() -> actions.consume(entry, "10"),
                () -> assertRefused(() -> reversals.reverse(purchase, HEAD), ErrorCodes.REVERSAL_BLOCKED));

        assertAmount("90");
    }

    @Test // FM-BK-3: a reversal that came first leaves nothing to book
    void bookingAfterAReversal_isRefused() throws Exception {
        held.race(() -> reversals.reverse(purchase, HEAD),
                () -> assertRefused(() -> actions.consume(entry, "10"), ErrorCodes.STOCK_ENTRY_CLOSED));

        assertAmount("0");
    }

    @Test // FM-BK-3: at most once
    void twoReversals_happenOnce() throws Exception {
        held.race(() -> reversals.reverse(purchase, HEAD),
                () -> assertRefused(() -> reversals.reverse(purchase, HEAD), ErrorCodes.ALREADY_REVERSED));

        assertAmount("0");
    }

    @Test // Q-NF-2, FM-S-2: a note changed on an entry read before the booking does not undo the booking
    void changedDetails_neverOverwriteABooking() throws Exception {
        long version = stock.entry(entry).get("version").asLong();
        AtomicReference<Integer> status = new AtomicReference<>();
        held.race(() -> actions.consume(entry, "25"), () -> status.set(patchStatus(version)));

        assertThat(status.get()).isEqualTo(409);
        assertAmount("75");
        assertThat(stock.entry(entry).has("note")).isFalse();
    }

    private int patchStatus(long version) {
        try {
            return stock.patchJson(ENTRIES + "/" + entry, body("version", version, "note", "late"), STOCK_USER)
                    .andReturn().getResponse().getStatus();
        } catch (Exception failed) {
            throw new IllegalStateException(failed);
        }
    }
}
