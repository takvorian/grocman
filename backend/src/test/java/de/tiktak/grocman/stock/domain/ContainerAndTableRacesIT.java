package de.tiktak.grocman.stock.domain;

import static de.tiktak.grocman.stock.api.StockClient.body;
import static de.tiktak.grocman.stock.api.StockClient.id;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeFalse;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import de.tiktak.grocman.common.api.Patch;
import de.tiktak.grocman.common.error.ConflictException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.GrocmanException;
import de.tiktak.grocman.masterdata.domain.ContainerType;
import de.tiktak.grocman.masterdata.domain.ContainerTypeService;
import de.tiktak.grocman.masterdata.domain.LocationService;
import de.tiktak.grocman.masterdata.domain.RecordReferences;
import de.tiktak.grocman.masterdata.domain.ShippedUnit;
import de.tiktak.grocman.masterdata.domain.UnitService;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.stock.api.DivisionClient;
import de.tiktak.grocman.stock.api.StockClient;
import de.tiktak.grocman.testsupport.HeldTransactions;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.TestUsers;
import de.tiktak.grocman.testsupport.TestDatabaseInitializer;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** W06.6, W08.4, Q-NF-2: a table of entries and a changed tare against bookings at the same time. */
@IntegrationTest
class ContainerAndTableRacesIT {

    private static final BookingHead HEAD = new BookingHead(null, null, null, BookingSource.SYSTEM);
    private static final String CONTAINER_TYPES = "/api/v1/container-types/";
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
    private PurchaseService purchases;
    @Autowired
    private StockEntryDetails details;
    @Autowired
    private LocationService locations;
    @Autowired
    private ContainerTypeService containerTypes;
    @Autowired
    private EntityManager entityManager;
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
        try {
            stock.expect(sendChangedTare(), 200);
        } catch (Exception failed) {
            throw new IllegalStateException(failed);
        }
    }

    private Map<String, Object> changedTare() {
        return body("name", tin.get("name"), "tareWeight", 200, "active", true, "version", 0, "stockEntriesFollow",
                true);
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
     * that wrote the type first would hold it while it waits for the product. PostgreSQL cannot show a wrong order here:
     * the lock its foreign keys take ({@code FOR KEY SHARE}) does not conflict with an update of other columns.
     */
    @Test
    void changedTareDuringANewEntry_doesNotDeadlock() throws Exception {
        held.race(() -> {
            references.lockProducts(List.of(id(product)));
            whenWaitedFor(this::splitOff);
        }, this::changeTare);

        assertThat(tares(product)).containsExactly("200", "200");
    }

    /** 100 g of the entry become an entry of their own, in the same tin. */
    private void splitOff() {
        splits.book(new SplitDraft(HEAD, id(entry), List.of(new SplitDraft.Part(new BigDecimal("100"), "g",
                new SplitDraft.Changes(null, null, null, null, false))), null, true));
    }

    /** Of the entries of the product, in the order of their ids. */
    private List<String> tares(JsonNode ofProduct) throws Exception {
        String query = StockClient.ENTRIES + "?sort=id&productId=" + id(ofProduct);
        return stock.expect(stock.getAs(query, stock.user()), 200).get("content").valueStream()
                .map(read -> read.has("tareWeight")
                        ? read.get("tareWeight").decimalValue().stripTrailingZeros().toPlainString() : "none").toList();
    }

    @Test // W08.4, FM-CT-2, FM-BK-13: what is split off while the change waits follows like the rest
    void entrySplitOffMeanwhile_follows() throws Exception {
        held.race(this::splitOff, this::changeTare);

        assertThat(tares(product)).containsExactly("200", "200");
    }

    @Test // W08.4, FM-CT-2: put into the tin while the change waits
    void entryAssignedMeanwhile_follows() throws Exception {
        JsonNode loose = stock.purchase("productId", id(product), "amount", 1, "unit", "g").at("/entries/0");

        held.race(() -> details.change(id(loose), loose.get("version").asLong(), new StockEntryChanges(Patch.absent(),
                Patch.of(id(tin)), Patch.absent())), this::changeTare);

        assertThat(tares(product)).containsExactly("200", "200");
    }

    private void buyInTin(JsonNode bought) {
        purchases.book(new PurchaseDraft(HEAD, List.of(new PurchaseDraft.Line(id(bought), null, BigDecimal.ONE, "g",
                null, null, null, null, null, null, false, id(tin), null, null, false)), true));
    }

    private ResultActions sendChangedTare() {
        try {
            return stock.putAs(CONTAINER_TYPES + id(tin), changedTare(), stock.userWith(Permission.MASTERDATA_WRITE,
                    Permission.STOCK_BOOK));
        } catch (Exception failed) {
            throw new IllegalStateException(failed);
        }
    }

    private void assertChangedTareRefused() {
        try {
            stock.assertProblem(sendChangedTare(), 409, ErrorCodes.CONCURRENT_MODIFICATION);
        } catch (Exception failed) {
            throw new IllegalStateException(failed);
        }
    }

    /** W08.4: its product is not locked and cannot be any more in the order of the ids; the next attempt succeeds. */
    @Test
    void entryOfAnotherProductMeanwhile_refusesTheChange() throws Exception {
        JsonNode another = stock.product();
        long there = id(stock.location());

        held.race(() -> {
            move(entry, there);
            buyInTin(another);
        }, this::assertChangedTareRefused);

        assertMovedWithTare(there, "100");
        changeTare();
        assertThat(tares(product)).containsExactly("200");
        assertThat(tares(another)).containsExactly("200");
    }

    private static void assumeDatabase(String database) {
        assumeTrue(database.equals(System.getProperty(TestDatabaseInitializer.DATABASE_PROPERTY, "h2")),
                "The locks of foreign keys differ between the databases");
    }

    @Test // W08.4: the written entry holds the container type, so the change waits for it at last and sees it
    void entryWrittenBeforeTheChange_isNoticedOnMariaDb() throws Exception {
        assumeDatabase("mariadb");
        JsonNode another = stock.product();

        held.race(() -> buyInTin(another), this::assertChangedTareRefused);

        assertThat(tares(product)).containsExactly("100");
    }

    /** Runs the change of the tare from its beginning to its end while a transaction is open. */
    private void changeTareBetween(Runnable before, Runnable after) {
        TransactionTemplate open = new TransactionTemplate(transactionManager);
        open.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        open.executeWithoutResult(status -> {
            before.run();
            CompletableFuture.runAsync(this::changeTare).join();
            after.run();
        });
    }

    @Test // W08.4: the known limit on PostgreSQL: nothing tells the change of an entry that is not committed yet
    void entryNotYetCommitted_keepsTheOldTareOnPostgres() throws Exception {
        assumeDatabase("postgres");
        JsonNode another = stock.product();

        changeTareBetween(() -> buyInTin(another), () -> { });

        assertThat(tares(another)).containsExactly("100");
    }

    @Test // W08.4: the known limit everywhere: a booking that has read the old tare and writes it after the change
    void bookingThatHasReadTheOldTare_keepsIt() throws Exception {
        JsonNode another = stock.product();

        changeTareBetween(() -> assertThat(entityManager.find(ContainerType.class, id(tin)).getTareWeight())
                .isEqualByComparingTo("100"), () -> buyInTin(another));

        assertThat(tares(another)).containsExactly("100");
        assertThat(tares(product)).containsExactly("200");
    }

    /** W08.4: the known limit everywhere: a change of the tare alone does not lock the type, not even on MariaDB. */
    @Test
    void presentTareTypedButNotYetCommitted_isKept() throws Exception {
        JsonNode another = stock.product();
        JsonNode typed = stock.purchase("productId", id(another), "amount", 1, "unit", "g", "containerTypeId", id(tin),
                "tareWeight", 150).at("/entries/0");

        changeTareBetween(() -> details.change(id(typed), typed.get("version").asLong(), new StockEntryChanges(
                Patch.absent(), Patch.absent(), Patch.of(new BigDecimal("100")))), () -> { });

        assertThat(tares(another)).containsExactly("100");
        assertThat(tares(product)).containsExactly("200");
    }

    private static void assertRefused(Runnable action, String code) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(GrocmanException.class,
                refused -> assertThat(refused.getCode()).isEqualTo(code));
    }

    private static void assumeForeignKeysSeeOpenTransactions() {
        assumeFalse("h2".equals(System.getProperty(TestDatabaseInitializer.DATABASE_PROPERTY, "h2")),
                "H2 does not see the uncommitted rows of a concurrent transaction in its foreign keys");
    }

    /**
     * W06.6, FM-L-1, Q-NF-2: a location is deleted or gets the entry, never both. The table only changes entries, and
     * Hibernate inserts the booking rows before it updates the entries: so it is always the row's foreign key that
     * refuses, never that of the entry. That one refuses new entries ({@code BookingRacesIT}, {@code DivisionsIT}).
     */
    @Test
    void tableAndDeletionOfTheLocation_excludeEachOther() throws Exception {
        assumeForeignKeysSeeOpenTransactions();
        long deleted = id(stock.location());
        held.race(() -> locations.delete(deleted, 0), () -> assertRefused(
                () -> saveTable(moveInTable(entry, deleted)), ErrorCodes.CONCURRENT_MODIFICATION));
        assertThat(stock.entry(id(entry))).isEqualTo(entry);

        long used = id(stock.location());
        held.race(() -> saveTable(moveInTable(entry, used)),
                () -> assertRefused(() -> locations.delete(used, 0), ErrorCodes.LOCATION_IN_USE));
        assertMovedWithTare(used, "100");
    }

    private void repackInTable(JsonNode repacked, long containerTypeId) {
        saveTable(new StockEntryEdits.Line(id(repacked), repacked.get("version").asLong(), Patch.absent(),
                Patch.absent(), null, false, new StockEntryChanges(Patch.absent(), Patch.of(containerTypeId),
                        Patch.absent())));
    }

    @Test // W06.6, FM-CT-1, Q-NF-2: a container type is deleted or gets the entry, never both
    void tableAndDeletionOfTheContainerType_excludeEachOther() throws Exception {
        assumeForeignKeysSeeOpenTransactions();
        long deleted = id(stock.containerType(5));
        held.race(() -> containerTypes.delete(deleted, 0), () -> assertRefused(() -> repackInTable(entry, deleted),
                ErrorCodes.CONCURRENT_MODIFICATION));
        assertThat(stock.entry(id(entry))).isEqualTo(entry);

        long used = id(stock.containerType(5));
        held.race(() -> repackInTable(entry, used),
                () -> assertRefused(() -> containerTypes.delete(used, 0), ErrorCodes.CONTAINER_TYPE_IN_USE));
        assertThat(tares(product)).containsExactly("5");
    }

    /** FM-U-6: the product gets the stock unit kilogram. */
    private void restock() {
        try {
            stock.expect(stock.patchJson(StockClient.PRODUCTS, body("products", List.of(body("id", id(product),
                    "version", product.get("version"), "stockUnitId", stock.unit(ShippedUnit.KILOGRAM)))),
                    StockClient.MASTER), 200);
        } catch (Exception failed) {
            throw new IllegalStateException(failed);
        }
    }

    @Test // W06.6, FM-U-6, API-C-6: the converted entry is no longer the one the user has seen
    void tableAfterAChangedStockUnit_isRefusedAsChanged() throws Exception {
        long there = id(stock.location());

        held.race(this::restock, () -> assertRefused(() -> saveTable(moveInTable(entry, there)),
                ErrorCodes.CONCURRENT_MODIFICATION));

        assertThat(stock.entry(id(entry)).get("location")).isEqualTo(entry.get("location"));
    }

    @Test // W06.6, FM-U-6: the change of the unit waits and converts the entry where it is then
    void changedStockUnitAfterATable_convertsTheMovedEntry() throws Exception {
        long there = id(stock.location());

        held.race(() -> saveTable(moveInTable(entry, there)), this::restock);

        assertMovedWithTare(there, "100");
        assertThat(DivisionClient.amount(stock.entry(id(entry)))).isEqualTo("0.5");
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
