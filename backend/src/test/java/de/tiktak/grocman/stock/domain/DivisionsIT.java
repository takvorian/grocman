package de.tiktak.grocman.stock.domain;

import static de.tiktak.grocman.stock.api.StockClient.decimal;
import static de.tiktak.grocman.stock.api.StockClient.id;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import de.tiktak.grocman.common.domain.BookingType;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.GrocmanException;
import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.masterdata.domain.LocationService;
import de.tiktak.grocman.masterdata.domain.State;
import de.tiktak.grocman.masterdata.domain.UnitService;
import de.tiktak.grocman.stock.api.DivisionClient;
import de.tiktak.grocman.stock.api.StockClient;
import de.tiktak.grocman.testsupport.HeldTransactions;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.ParallelRequests;
import de.tiktak.grocman.testsupport.TestDatabaseInitializer;
import de.tiktak.grocman.testsupport.TestUsers;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Divided entries: at the same time as other changes (Q-NF-2), and as the state change will use them (FM-ST-4). */
@IntegrationTest
class DivisionsIT {

    private static final String H2 = "h2";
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
    private StockLedger ledger;
    @Autowired
    private TransferService transfers;
    @Autowired
    private OpeningService openings;
    @Autowired
    private SplitService splits;
    @Autowired
    private LocationService locations;
    @Autowired
    private EntityManager entityManager;
    @Autowired
    private PlatformTransactionManager transactionManager;

    private DivisionClient client;
    private StockClient stock;
    private HeldTransactions held;
    private JsonNode product;
    private long entry;

    @BeforeEach
    void setUp() throws Exception {
        client = new DivisionClient(mvc, json, units, users);
        stock = client.stock();
        held = HeldTransactions.readCommitted(transactionManager);
        product = stock.product();
        entry = id(client.entry(product)); // 500 g
    }

    private BookingView move(long entryId, @Nullable String grams, long locationId) {
        return transfers.book(new TransferDraft(HEAD, List.of(new TransferDraft.Line(entryId,
                grams == null ? null : new BigDecimal(grams), grams == null ? null : "g", locationId, null, false)),
                true));
    }

    private BookingView open(@Nullable String grams) {
        return openings.book(new OpeningDraft(HEAD, entry, grams == null ? null : new BigDecimal(grams),
                grams == null ? null : "g", null, null, null, false, true));
    }

    private BookingView split(String grams) {
        return split(entry, grams);
    }

    private BookingView split(long entryId, String grams) {
        return splits.book(new SplitDraft(HEAD, entryId, List.of(new SplitDraft.Part(new BigDecimal(grams), "g",
                new SplitDraft.Changes(null, null, null, null, false))), null, true));
    }

    private String amount() throws Exception {
        return DivisionClient.amount(stock.entry(entry));
    }

    private static void assertRefused(Runnable action, String code) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(GrocmanException.class,
                refused -> assertThat(refused.getCode()).isEqualTo(code));
    }

    private static void assertViolation(Runnable action, String field, String code) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(ValidationException.class,
                refused -> assertThat(refused.getViolations()).extracting(FieldViolation::field, FieldViolation::code)
                        .containsExactly(tuple(field, code)));
    }

    private static Runnable unchecked(ThrowingCallable action) {
        return () -> {
            try {
                action.call();
            } catch (Throwable failed) {
                throw new IllegalStateException(failed);
            }
        };
    }

    // --- at the same time ----------------------------------------------------------------------------------------

    @Test // FM-BK-11, FM-S-2, Q-NF-2: together they would take more than there is
    void twoTransfers_neverMoveMoreThanThereIs() throws Exception {
        long there = id(stock.location());
        held.race(() -> move(entry, "300", there),
                () -> assertRefused(() -> move(entry, "300", there), ErrorCodes.STOCK_AMOUNT_EXCEEDED));
        assertThat(amount()).isEqualTo("200");

        held.race(() -> move(entry, null, there),
                () -> assertViolation(() -> move(entry, null, there), "lines[0].locationId",
                        ErrorCodes.FIELD_SAME_LOCATION));
    }

    @Test // FM-BK-11, FM-BK-13, D72, API-C-6: a change between reading and booking is refused, never booked over
    void entryChangedMeanwhile_isRefusedByItsVersion() throws Exception {
        long there = id(stock.location());
        long seen = stock.entry(entry).get("version").asLong();
        held.race(() -> move(entry, "100", there), () -> assertRefused(() -> transfers.book(new TransferDraft(HEAD,
                List.of(new TransferDraft.Line(entry, seen, BigDecimal.TEN, "g", there,
                        EnteredDates.ofDueDate(null), false)), true)),
                ErrorCodes.CONCURRENT_MODIFICATION));
        assertThat(amount()).isEqualTo("400");

        long seenNext = stock.entry(entry).get("version").asLong();
        SplitDraft.Part part = new SplitDraft.Part(BigDecimal.TEN, "g",
                new SplitDraft.Changes(null, null, null, null, false));
        held.race(() -> open(null), () -> assertRefused(() -> splits.book(new SplitDraft(HEAD, entry, seenNext,
                List.of(part), null, true)), ErrorCodes.CONCURRENT_MODIFICATION));
        assertThat(amount()).isEqualTo("400");
    }

    /**
     * FM-BK-11, Q-NF-2: locks are taken in the order of the ids, not of the lines. One transfer against one transaction
     * that takes the second entry once the transfer waits for it: more transfers in a queue could reach the lock limit
     * of a product (3 s, {@code StoreRepository.LOCK_TIMEOUT_MILLIS}) on a slow machine without any deadlock.
     */
    @Test
    void transfersOfTheSameEntriesInOppositeOrder_doNotDeadlock() throws Exception {
        long other = id(client.entry(stock.product()));
        long there = id(stock.location());

        held.race(() -> {
            move(entry, "1", there);
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void beforeCommit(boolean readOnly) {
                    ledger.lock(List.of(other));
                }
            });
        }, () -> move(other, entry, there));

        assertThat(amount()).isEqualTo("498");
        assertThat(DivisionClient.amount(stock.entry(other))).isEqualTo("499");
    }

    private BookingView move(long first, long second, long locationId) {
        return transfers.book(new TransferDraft(HEAD, List.of(gram(first, locationId), gram(second, locationId)),
                true));
    }

    private static TransferDraft.Line gram(long entryId, long locationId) {
        return new TransferDraft.Line(entryId, BigDecimal.ONE, "g", locationId, null, false);
    }

    @Test // FM-BK-10, Q-NF-2: opened once
    void twoOpenings_openOnce() throws Exception {
        held.race(() -> open(null), () -> assertRefused(() -> open(null), ErrorCodes.STOCK_ENTRY_OPENED));
    }

    @Test // FM-BK-13, FM-S-2, Q-NF-2
    void twoSplits_neverTakeMoreThanThereIs() throws Exception {
        held.race(() -> split("300"), () -> assertRefused(() -> split("300"), ErrorCodes.STOCK_AMOUNT_EXCEEDED));
        held.race(() -> split("100"), () -> assertRefused(() -> split("100"), ErrorCodes.SPLIT_NOTHING_LEFT));
        assertThat(amount()).isEqualTo("100");
    }

    @Test // FM-L-1, Q-NF-2: a location is not locked; its foreign key decides
    void locationDeletion_racingWithATransfer() throws Exception {
        assumeFalse(H2.equals(System.getProperty(TestDatabaseInitializer.DATABASE_PROPERTY, H2)),
                "The foreign keys of H2 do not see uncommitted rows of other transactions");
        for (String grams : new String[] {"100", null}) {
            long deleted = id(stock.location());
            held.race(() -> locations.delete(deleted, 0),
                    () -> assertRefused(() -> move(entry, grams, deleted), ErrorCodes.CONCURRENT_MODIFICATION));

            long used = id(stock.location());
            held.race(() -> move(entry, grams, used),
                    () -> assertRefused(() -> locations.delete(used, 0), ErrorCodes.LOCATION_IN_USE));
        }
    }

    @Test // FM-BK-11, Q-NF-2: before the deactivation it is booked, after it refused, never anything between
    void locationDeactivation_racingWithATransfer() throws Exception {
        for (int time = 0; time < 5; time++) {
            JsonNode target = stock.location();
            List<Boolean> done = ParallelRequests.run(List.of(() -> {
                try {
                    move(entry, "10", id(target));
                    return true;
                } catch (ValidationException refused) {
                    assertThat(refused.getViolations()).extracting(FieldViolation::code)
                            .containsExactly(ErrorCodes.FIELD_REFERENCE_INACTIVE);
                    return false;
                }
            }, () -> {
                client.deactivateLocation(target);
                return true;
            }));

            int moved = stock.expect(stock.getAs(StockClient.ENTRIES + "?locationId=" + id(target), stock.user()),
                    200).get("totalElements").asInt();
            assertThat(moved).isEqualTo(done.getFirst() ? 1 : 0);
            assertViolation(() -> move(entry, "10", id(target)), "lines[0].locationId",
                    ErrorCodes.FIELD_REFERENCE_INACTIVE);
        }
    }

    @Test // FM-BK-10, Q-NF-2: an opening waits for the change of its product and follows the new rules
    void changedRulesOfTheProduct_countForAnOpeningThatWaited() throws Exception {
        AtomicReference<BookingView> opened = new AtomicReference<>();
        held.race(unchecked(() -> stock.patchMaster(StockClient.PRODUCTS, StockClient.body("products",
                List.of(StockClient.body("id", id(product), "version", product.get("version"), "dueDaysAfterOpen",
                        4))))), () -> opened.set(open(null)));

        StockEntryView after = opened.get().entries().getFirst();
        assertThat(after.dueDate()).isEqualTo(after.openedOn().plusDays(4));
    }

    // --- what a part inherits ---------------------------------------------------------------------------------------

    /** An entry with a value in every field, as it was imported. */
    private long fullEntry(boolean opened) throws Exception {
        LedgerActions actions = new LedgerActions(ledger, entityManager, transactionManager);
        JsonNode packed = stock.product("purchaseUnitId", id(stock.packageUnit()));
        long bought = id(client.entry(packed, "opened", !opened, "productBarcodeId", id(stock.barcode(packed, 250))));
        long full = actions.imported(bought, "17");
        actions.changeEverything(full, id(stock.state()), id(stock.location()), id(stock.containerType(90)),
                id(stock.store()), id(stock.barcode(packed, 100)));
        assertThat(actions.allFields(full)).doesNotContainValue("none").containsEntry("opened", opened);
        return full;
    }

    /** Books it with {@code booking} and names the fields in which the part and the rest differ from the origin. */
    private void assertInherited(boolean opened, Function<Long, BookingView> booking, String... changedOfThePart)
            throws Exception {
        LedgerActions actions = new LedgerActions(ledger, entityManager, transactionManager);
        long origin = fullEntry(opened);
        Map<String, Object> before = actions.allFields(origin);

        List<StockEntryView> after = booking.apply(origin).entries();

        assertThat(after).hasSize(2);
        assertThat(after.getFirst().id()).isEqualTo(origin);
        assertThat(changed(before, actions.allFields(origin))).containsExactly("amount");
        Map<String, Object> part = actions.allFields(after.get(1).id());
        assertThat(changed(before, part)).containsExactly(changedOfThePart);
        assertThat(part).containsEntry("externalRef", "none"); // it names the entry imported, not its parts
    }

    private static List<String> changed(Map<String, Object> before, Map<String, Object> after) {
        assertThat(after).hasSameSizeAs(before);
        return before.keySet().stream().filter(field -> !before.get(field).equals(after.get(field))).toList();
    }

    @Test // FM-BK-11, FM-CT-4, FM-ST-2: state and everything else but the location
    void transferredPart_inheritsEveryField() throws Exception {
        long there = id(stock.location());
        assertInherited(true, origin -> move(origin, "100", there), "amount", "externalRef", "location");
    }

    @Test // FM-BK-10, FM-ST-2
    void openedPart_inheritsEveryField() throws Exception {
        assertInherited(false, origin -> openings.book(new OpeningDraft(HEAD, origin, new BigDecimal("100"), "g", null,
                null, null, false, true)), "amount", "externalRef", "opened", "openedOn");
    }

    @Test // FM-BK-13, FM-ST-2
    void splitPart_inheritsEveryField() throws Exception {
        assertInherited(true, origin -> split(origin, "100"), "amount", "externalRef");
    }

    // --- the building block --------------------------------------------------------------------------------------

    /** FM-ST-4: x of the entry becomes x × 1.5 in another state, worth the same. */
    private long cook(BigDecimal taken, long stateId) {
        return new LedgerActions(ledger, entityManager, transactionManager).inTransaction(() -> {
            StockEntry raw = ledger.lock(List.of(entry)).getFirst();
            EntryContent old = raw.getContent();
            BigDecimal result = taken.multiply(new BigDecimal("1.5"));
            EntryContent cooked = new EntryContent(result.setScale(4), entityManager.getReference(State.class,
                    stateId), old.location(), LocalDate.of(2026, 4, 1), old.chillFrom(), old.purchasedOn(),
                    EntryPrice.perUnit(old.pricePerUnit().multiply(taken), result), false, null, old.frozenOn(),
                    old.containerType(), old.tareWeight(), old.store(), old.productBarcodeId());
            EntryDivision division = EntryDivision.of(raw, new EntryDivision.Part(taken, null, cooked));
            return ledger.book(new TransactionDraft(BookingType.STATE_CHANGE, null, Instant.EPOCH,
                    BookingSource.SYSTEM, null, null, null), division.toChanges()).transaction().getId();
        });
    }

    @Test // FM-ST-4, FM-BK-3: another amount and state for the part, the rest loses what was taken
    void partWithAnotherAmount_isBookedAndReversed() throws Exception {
        Map<String, JsonNode> before = client.content(entry);
        long state = id(stock.state());

        for (String taken : List.of("200", "500")) {
            JsonNode booked = stock.transaction(cook(new BigDecimal(taken), state));
            boolean whole = taken.equals("500");
            assertThat(booked.get("rows")).hasSize(whole ? 1 : 2);
            JsonNode cooked = stock.entry(booked.at(whole ? "/rows/0" : "/rows/1").get("stockEntryId").asLong());
            assertThat(DivisionClient.amount(cooked)).isEqualTo(whole ? "750" : "300");
            assertThat(cooked.at("/state/id").asLong()).isEqualTo(state);
            assertThat(decimal(cooked.get("value"))).isEqualByComparingTo(whole ? "1.99" : "0.796");
            assertThat(amount()).isEqualTo(whole ? "750" : "300");
            stock.expect(stock.reverse(id(booked)), 200);
            assertThat(client.content(entry)).isEqualTo(before);
        }
    }

    @Test // FM-ST-4, FM-S-2: a yield that rounds to 0 is for the state change to refuse; here it is a defect
    void partWithoutAmount_isRefusedForAPartAndForTheWhole() {
        for (String taken : List.of("200", "500")) {
            assertThatThrownBy(() -> new LedgerActions(ledger, entityManager, transactionManager).inTransaction(() -> {
                StockEntry raw = ledger.lock(List.of(entry)).getFirst();
                return EntryDivision.of(raw, new EntryDivision.Part(new BigDecimal(taken), null,
                        raw.getContent().withAmount(BigDecimal.ZERO))).toChanges();
            })).as(taken).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("amount above 0");
        }
    }

    @Test // FM-BK-13, FM-S-2: parts that take everything leave a closed entry
    void severalPartsOfEverything_closeTheEntry() {
        List<EntryChange> changes = new LedgerActions(ledger, entityManager, transactionManager).inTransaction(() -> {
            StockEntry whole = ledger.lock(List.of(entry)).getFirst();
            BigDecimal half = new BigDecimal("250");
            EntryDivision.Part part = new EntryDivision.Part(half, null, whole.getContent().withAmount(half));
            return new EntryDivision(whole, List.of(part, part), whole.getContent()).toChanges();
        });

        assertThat(changes).hasSize(3);
        assertThat(((EntryChange.Change) changes.getFirst()).after().amount()).isZero();
    }
}
