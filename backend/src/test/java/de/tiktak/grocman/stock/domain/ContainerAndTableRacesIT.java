package de.tiktak.grocman.stock.domain;

import static de.tiktak.grocman.stock.api.StockClient.body;
import static de.tiktak.grocman.stock.api.StockClient.id;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.tiktak.grocman.common.api.Patch;
import de.tiktak.grocman.common.error.ConflictException;
import de.tiktak.grocman.masterdata.domain.RecordReferences;
import de.tiktak.grocman.masterdata.domain.UnitService;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.stock.api.DivisionClient;
import de.tiktak.grocman.stock.api.StockClient;
import de.tiktak.grocman.testsupport.HeldTransactions;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.TestUsers;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** W06.6, W08.4, Q-NF-2: a table of entries and a changed tare against bookings at the same time. */
@IntegrationTest
class ContainerAndTableRacesIT {

    private static final BookingHead HEAD = new BookingHead(null, null, null, BookingSource.SYSTEM);
    private static final StockEntryChanges NO_DETAILS =
            new StockEntryChanges(Patch.absent(), Patch.absent(), Patch.absent());

    @Autowired
    private MockMvc mvc;
    @Autowired
    private JsonMapper json;
    @Autowired
    private UnitService units;
    @Autowired
    private TestUsers users;
    @Autowired
    private StockEntryBulkService bulk;
    @Autowired
    private TransferService transfers;
    @Autowired
    private SplitService splits;
    @Autowired
    private RecordReferences references;
    @Autowired
    private PlatformTransactionManager transactionManager;

    private StockClient stock;
    private HeldTransactions held;
    private JsonNode product;
    private JsonNode tin;
    private JsonNode entry;

    @BeforeEach
    void setUp() throws Exception {
        DivisionClient client = new DivisionClient(mvc, json, units, users);
        stock = client.stock();
        held = HeldTransactions.readCommitted(transactionManager);
        product = stock.product();
        tin = stock.containerType(100);
        entry = inTin(client, product);
    }

    private JsonNode inTin(DivisionClient client, JsonNode ofProduct) throws Exception {
        return client.entry(ofProduct, "containerTypeId", id(tin)); // 500 g
    }

    /** The tin weighs 200 g from now on, and its entries follow. */
    private void changeTare() {
        Map<String, Object> request = body("name", tin.get("name"), "tareWeight", 200, "active", true, "version", 0,
                "stockEntriesFollow", true);
        try {
            stock.expect(stock.putAs("/api/v1/container-types/" + id(tin), request,
                    stock.userWith(Permission.MASTERDATA_WRITE, Permission.STOCK_BOOK)), 200);
        } catch (Exception failed) {
            throw new IllegalStateException(failed);
        }
    }

    private void move(JsonNode moved, long locationId) {
        transfers.book(new TransferDraft(HEAD, List.of(new TransferDraft.Line(id(moved), null, null, locationId, null,
                false)), true));
    }

    private static StockEntryEdits.Line moveInTable(JsonNode moved, long locationId) {
        return new StockEntryEdits.Line(id(moved), moved.get("version").asLong(), Patch.<LocalDate>absent(),
                Patch.<LocalDate>absent(), locationId, false, NO_DETAILS);
    }

    private void saveTable(StockEntryEdits.Line... lines) {
        bulk.change(new StockEntryEdits(new StockEntryEdits.Head(null, null, null, null, BookingSource.SYSTEM),
                List.of(lines), true));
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

    private void assertMovedWithTare(long locationId, String tare) throws Exception {
        JsonNode after = stock.entry(id(entry));
        assertThat(after.at("/location/id").asLong()).isEqualTo(locationId);
        assertThat(after.get("tareWeight").decimalValue()).isEqualByComparingTo(tare);
    }

    @Test // W08.4, FM-BK-11: the change waits for the booking and takes the entry along as it is then
    void changedTareAfterABooking_followsTheMovedEntry() throws Exception {
        long there = id(stock.location());
        held.race(() -> move(entry, there), this::changeTare);
        assertMovedWithTare(there, "200");
    }

    @Test // W08.4, FM-BK-11: the booking waits for the change and is neither refused nor undoes it
    void bookingAfterAChangedTare_keepsTheNewTare() throws Exception {
        long there = id(stock.location());
        held.race(this::changeTare, () -> move(entry, there));
        assertMovedWithTare(there, "200");
    }

    @Test // W08.4: an entry whose tare was typed while the change waited is not taken along
    void tareTypedMeanwhile_isKept() throws Exception {
        held.race(() -> bulk.change(new StockEntryEdits(new StockEntryEdits.Head(null, null, null, null,
                BookingSource.SYSTEM), List.of(new StockEntryEdits.Line(id(entry), entry.get("version").asLong(),
                        Patch.absent(), Patch.absent(), null, false, new StockEntryChanges(Patch.absent(),
                                Patch.absent(), Patch.of(new BigDecimal("150"))))), true)), this::changeTare);

        assertThat(stock.entry(id(entry)).get("tareWeight").decimalValue()).isEqualByComparingTo("150");
    }

    /**
     * W08.4, Q-NF-2: products before entries, as every booking. A change that locked the entries first would hold them
     * while it waits for the product, and the booking could not go on.
     */
    @Test
    void changedTareDuringABooking_doesNotDeadlock() throws Exception {
        long there = id(stock.location());

        held.race(() -> {
            references.lockProducts(List.of(id(product)));
            whenWaitedFor(() -> move(entry, there));
        }, this::changeTare);

        assertMovedWithTare(there, "200");
    }

    /**
     * W08.4, Q-NF-2: the container type last. On MariaDB a new entry locks the container type it refers to, so a change
     * that wrote the type first would hold it while it waits for the product.
     */
    @Test
    void changedTareDuringANewEntry_doesNotDeadlock() throws Exception {
        held.race(() -> {
            references.lockProducts(List.of(id(product)));
            whenWaitedFor(() -> splits.book(new SplitDraft(HEAD, id(entry), List.of(new SplitDraft.Part(
                    new BigDecimal("100"), "g", new SplitDraft.Changes(null, null, null, null, false))), null, true)));
        }, this::changeTare);

        assertThat(stock.entry(id(entry)).get("tareWeight").decimalValue()).isEqualByComparingTo("200");
    }

    @Test // W06.6, API-C-6: the second table was made from what is no longer there
    void twoTables_areNotMixed() throws Exception {
        long there = id(stock.location());
        long elsewhere = id(stock.location());

        held.race(() -> saveTable(moveInTable(entry, there)), () -> assertThatThrownBy(
                () -> saveTable(moveInTable(entry, elsewhere))).isInstanceOfSatisfying(ConflictException.class,
                refused -> assertThat(refused.getFieldViolations()).singleElement().satisfies(
                        violation -> assertThat(violation.field()).isEqualTo("entries[0].version"))));

        assertMovedWithTare(there, "100");
    }

    /**
     * W06.6, Q-NF-2: the order of the rows does not decide the order of the locks: a table that locked the products as
     * named would hold the second one while it waits for the first.
     */
    @Test
    void tableInOppositeOrder_doesNotDeadlock() throws Exception {
        JsonNode second = inTin(new DivisionClient(mvc, json, units, users), stock.product());
        long there = id(stock.location());
        long elsewhere = id(stock.location());

        held.race(() -> {
            references.lockProducts(List.of(id(product)));
            whenWaitedFor(() -> references.lockProducts(List.of(second.at("/product/id").asLong())));
        }, () -> saveTable(moveInTable(second, elsewhere), moveInTable(entry, there)));

        assertThat(Stream.of(entry, second).map(moved -> location(id(moved)))).containsExactly(there, elsewhere);
    }

    private long location(long entryId) {
        try {
            return stock.entry(entryId).at("/location/id").asLong();
        } catch (Exception failed) {
            throw new IllegalStateException(failed);
        }
    }
}
