package de.tiktak.grocman.importing.domain;

import static de.tiktak.grocman.stock.api.StockClient.id;
import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.common.domain.BookingType;
import de.tiktak.grocman.key.domain.BookingKeyService;
import de.tiktak.grocman.key.domain.KeyDraft;
import de.tiktak.grocman.key.domain.KeyView;
import de.tiktak.grocman.key.domain.ShippedKey;
import de.tiktak.grocman.masterdata.domain.LocationDraft;
import de.tiktak.grocman.masterdata.domain.LocationType;
import de.tiktak.grocman.masterdata.domain.ProductBehaviour;
import de.tiktak.grocman.masterdata.domain.ProductDraft;
import de.tiktak.grocman.masterdata.domain.StoredProduct;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.stock.api.StockClient;
import de.tiktak.grocman.stock.domain.BookingSource;
import de.tiktak.grocman.stock.domain.EntryContent;
import de.tiktak.grocman.stock.domain.LedgerActions;
import de.tiktak.grocman.stock.domain.StockEntry;
import de.tiktak.grocman.stock.domain.StockTransaction;
import de.tiktak.grocman.testsupport.HeldTransactions;
import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

/** The import of the present stock from Grocy (FM-IMP-3, FM-IMP-5, D84), and products that never expire (D35). */
class GrocyImportStockIT extends ImportTestBase {

    /** Numbers of {@link #basics} in Grocy. */
    private static final long GRAM = 1;
    private static final long PACK = 2;
    private static final long KILO = 3;
    private static final long CELLAR = 1;
    private static final long KITCHEN = 2;
    private static final long FREEZER = 3;
    private static final long SHOP = 1;
    private static final long FLOUR = 1;
    private static final long RICE = 2;
    private static final int FEW = 45;
    private static final int MANY = 500;
    private static final String LOCATION_QUESTION = "STOCK_ENTRY:0:STOCK_LOCATION";
    private static final String CONSUMPTIONS = "/api/v1/stock/consumptions";
    private static final String CORRECTIONS = "/api/v1/stock/corrections";
    private static final String TRANSFERS = "/api/v1/stock/transfers";

    @Autowired
    private StockStage stage;
    @Autowired
    private BookingKeyService keys;
    @Autowired
    private ApplicationContext context;

    private StockClient stock;
    private Set<Long> transactionsBefore;

    @BeforeEach
    void client() {
        stock = new StockClient(mvc, json, units, users);
        transactionsBefore = stockTransactions.findAll().stream().map(StockTransaction::getId)
                .collect(Collectors.toCollection(HashSet::new));
    }

    // --- What the tests look at --------------------------------------------------------------------------------------

    /** Flour and rice in grams, imported; nothing in stock. From here on only the stock is imported. */
    private void basics() throws Exception {
        units("Gramm", "Packung", "Kilogramm");
        location(CELLAR, "Keller", 0);
        location(KITCHEN, "Küche", 0);
        location(FREEZER, "Truhe", 1);
        grocy.add(STORES, SHOP, "{\"name\":\"Laden\",\"active\":1}");
        grocy.product(FLOUR, "Mehl", GRAM).put("location_id", KITCHEN);
        grocy.product(RICE, "Reis", GRAM);
        imported(ImportBehaviour.UPDATE, Map.of());
        scope = List.of(ImportScope.STOCK);
    }

    private void location(long number, String name, int freezer) {
        grocy.add(LOCATIONS, number, "{\"name\":\"" + name + "\",\"active\":1,\"is_freezer\":" + freezer + "}");
    }

    /** Unopened stock in the cellar of which nothing else is said. */
    private ObjectNode stockRow(long number, long product, double amount) {
        grocy.add(STOCK, number, "{\"best_before_date\":null,\"purchased_date\":null,\"price\":null,\"open\":0,"
                + "\"opened_date\":null,\"shopping_location_id\":null,\"note\":null}");
        return grocy.row(STOCK, number).put("product_id", product).put("amount", amount)
                .put("stock_id", "s" + number).put("location_id", CELLAR);
    }

    private JsonNode update() throws Exception {
        return completed(imported(ImportBehaviour.UPDATE, Map.of()));
    }

    private static JsonNode completed(JsonNode run) {
        assertThat(run.path("status").asString()).startsWith("COMPLETED");
        return run;
    }

    private static String stockCounts(JsonNode run) {
        return counts(run, ImportEntity.STOCK_ENTRY);
    }

    /** The messages of one code: the number of the record and its text. */
    private List<String> said(JsonNode run, String code) throws Exception {
        List<String> found = new ArrayList<>();
        for (JsonNode message : log(run.path("id").asLong(), "en")) {
            if (message.path("code").asString().equals(code)) {
                found.add(message.path("externalId").asString("-") + ": " + message.path("text").asString());
            }
        }
        return found;
    }

    private static String plain(BigDecimal number) {
        return number == null ? "-" : number.signum() == 0 ? "0" : number.stripTrailingZeros().toPlainString();
    }

    /** A JSON object from alternating names and values. */
    private static Map<String, Object> fields(Object... namesAndValues) {
        return StockClient.body(namesAndValues);
    }

    private static String or(Object value) {
        return value == null ? "-" : value.toString();
    }

    /** {@code number: amount location due opened openedOn purchasedOn price store note} of every entry with stock. */
    private List<String> inStock() {
        return entries().stream().filter(entry -> !entry.isClosed()).map(entry -> {
            EntryContent content = entry.getContent();
            return entry.getExternalRef() + ": " + String.join(" ", plain(content.amount()),
                    allLocations().stream().filter(view -> view.id() == content.location().getId()).findFirst()
                            .orElseThrow().name(), or(content.dueDate()), content.opened() ? "opened" : "closed",
                    or(content.openedOn()), or(content.purchasedOn()), plain(content.pricePerUnit()),
                    content.store() == null ? "-" : allStores().stream()
                            .filter(view -> view.id() == content.store().getId()).findFirst().orElseThrow().name(),
                    or(entry.getNote()));
        }).toList();
    }

    /** {@code number: amount} of every entry with stock. */
    private List<String> amounts() {
        return entries().stream().filter(entry -> !entry.isClosed())
                .map(entry -> entry.getExternalRef() + ": " + plain(entry.getContent().amount())).toList();
    }

    private List<StockEntry> entries() {
        return stockEntries.findAll().stream().sorted(Comparator.comparing(StockEntry::getId)).toList();
    }

    private StockEntry entry(long number) {
        return entries().stream().filter(entry -> Long.toString(number).equals(entry.getExternalRef()))
                .reduce((_, latest) -> latest).orElseThrow();
    }

    private StoredProduct product(String name) {
        return storedProducts().stream().filter(product -> product.draft().name().equals(name)).findFirst()
                .orElseThrow();
    }

    /** The transactions since the last call. */
    private List<StockTransaction> newTransactions() {
        List<StockTransaction> found = stockTransactions.findAll().stream()
                .filter(transaction -> transactionsBefore.add(transaction.getId())).toList();
        return found;
    }

    private void requireSecondImportChangesNothing() throws Exception {
        List<String> before = inStock();
        List<Long> versions = entries().stream().map(StockEntry::getVersion).toList();
        newTransactions();
        long mapped = mappings.count();
        assertThat(stockCounts(update())).matches("\\d+ 0 0 \\d+ \\d+ 0");
        assertThat(inStock()).isEqualTo(before);
        assertThat(entries().stream().map(StockEntry::getVersion).toList()).isEqualTo(versions);
        assertThat(newTransactions()).isEmpty();
        assertThat(mappings.count()).isEqualTo(mapped);
    }

    private long consume(long number, int amount) throws Exception {
        return stock.expect(stock.post(CONSUMPTIONS, fields("lines", List.of(fields("stockEntryId",
                entry(number).getId(), "amount", amount, "unit", "g"))), StockClient.newKey(), stock.user()), 200)
                .path("transaction").path("id").asLong();
    }

    private JsonNode read(String path) throws Exception {
        return stock.expect(stock.getAs(path, stock.userWith(Permission.STOCK_READ, Permission.MASTERDATA_READ)), 200);
    }

    // --- The recorded household -------------------------------------------------------------------------------------

    private JsonNode importedHousehold() throws Exception {
        scope = List.of(ImportScope.MASTER_DATA, ImportScope.STOCK);
        Map<String, String> answers = proposals();
        answers.put("PRODUCT_CONVERSION:9:CONVERSION_OF_ONE", "TAKE");
        return completed(imported(ImportBehaviour.UPDATE, answers));
    }

    @Test // FM-IMP-3, FM-IMP-5: the preview of the household counts its stock together with its master data
    void preview_ofTheHousehold() throws Exception {
        scope = List.of(ImportScope.STOCK);
        JsonNode alone = preview(ImportBehaviour.UPDATE);
        assertThat(stockCounts(alone)).isEqualTo("45 0 0 0 45 0");
        assertThat(codesOf(alone.path("hints"))).containsExactly("STOCK_WITHOUT_PRODUCTS");

        scope = List.of(ImportScope.MASTER_DATA, ImportScope.STOCK);
        JsonNode preview = preview(ImportBehaviour.UPDATE);

        assertThat(preview.path("stages").valueStream().map(stage -> stage.path("stage").asString()))
                .endsWith("STOCK");
        assertThat(stockCounts(preview)).isEqualTo("45 44 0 0 1 0");
        assertThat(preview.path("questions").valueStream().map(question -> question.path("entity").asString()))
                .doesNotContain("STOCK_ENTRY");
        assertThat(preview.path("hints").valueStream().map(hint -> hint.path("code").asString())
                .filter(code -> code.startsWith("STOCK_"))).containsExactlyInAnyOrder("STOCK_NEGATIVE_COUNT",
                "STOCK_LOCATION_REPLACED", "STOCK_PRICE_ZERO", "STOCK_STORE_MISSING", "STOCK_CREATED");
        assertThat(stockEntries.count()).isZero();
        assertThat(newTransactions()).isEmpty();
    }

    @Test // FM-IMP-1, FM-IMP-3, D84: the household twice: one transaction, and none at the second run
    void household_importedTwice() throws Exception {
        JsonNode run = importedHousehold();

        assertThat(stockCounts(run)).isEqualTo("45 44 0 0 1 0");
        assertThat(newTransactions()).singleElement().satisfies(transaction -> {
            assertThat(transaction.getBookingType()).isEqualTo(BookingType.INVENTORY);
            assertThat(transaction.getSource()).isEqualTo(BookingSource.IMPORT_STOCK);
            assertThat(transaction.getKeyId())
                    .isEqualTo(keys.findShipped(ShippedKey.INVENTORY_REASON_INITIAL_STOCK).orElseThrow().id());
        });
        assertThat(stockBookings.count()).isEqualTo(44);
        requireHousehold();
        assertThat(said(run, "STOCK_NEGATIVE")).containsExactly("18: Grocy contradicts itself. At the location "
                + "\"Vorratskammer\" it has 3 Flasche and at the same time -1 Flasche; 2 Flasche are imported there. "
                + "Please count this stock.");
        assertThat(said(run, "STOCK_LOCATION_REPLACED")).containsExactly("47: The location no. 8 no longer exists in "
                + "Grocy or was left out. The stock goes to the default location \"Vorratskammer\".");
        assertThat(said(run, "STOCK_PRICE_ZERO")).hasSize(1);
        assertThat(codes(run)).doesNotContain("STOCK_THERE_ALREADY", "STOCK_WITHOUT_KEY", "STOCK_CHANGED");
        assertThat(mappings.findBySourceAndEntity(ImportSource.GROCY, ImportEntity.STOCK_ENTRY)).hasSize(44);
        requireSecondImportChangesNothing();
    }

    private void requireHousehold() {
        List<String> stock = inStock();
        assertThat(stock).hasSize(44).contains(
                "6: 1 Kühlschrank 2027-01-02 opened 2026-12-30 2026-12-30 1.19 Supermarkt am Beispielplatz -",
                "7: 500 Spice shelf - closed - 2023-06-01 0.0012 - -",
                "17: 10 Keller 2035-04-15 closed - 2024-07-20 1.1583 Getränkemarkt Beispiel -",
                "18: 2 Vorratskammer 2027-01-06 opened 2026-12-30 2024-07-20 1.1583 Getränkemarkt Beispiel -",
                "25: 250 Vorratskammer 2035-08-31 closed - 2026-12-30 0.00079 - Nachgezählt",
                "27: 15 Vorratskammer 2036-12-31 closed - 2026-12-30 - - -");
        assertThat(entries()).allSatisfy(entry -> {
            JsonNode row = grocy.row(STOCK, Long.parseLong(Objects.requireNonNull(entry.getExternalRef())));
            EntryContent content = entry.getContent();
            assertThat(entry.getProduct().getId()).isEqualTo(mappingOf(ImportEntity.PRODUCT,
                    row.path("product_id").asLong()).getInternalId());
            assertThat(content.chillFrom()).isNull(); // nothing is proposed
            assertThat(content.frozenOn()).isNull();
            assertThat(content.containerType()).isNull();
            assertThat(content.tareWeight()).isNull();
            assertThat(content.state()).isNull();
            assertThat(content.productBarcodeId()).isNull();
        });
    }

    // --- What it means for the rest of GrocMan ----------------------------------------------------------------------

    @Test // FM-IMP-3, FM-BK-3, FM-BK-18, W04.2: it counts nowhere, is no purchase and cannot be reversed
    void importedStock_countsNowhereAndIsNotReversible() throws Exception {
        basics();
        stockRow(1, FLOUR, 500).put("price", 0.002).put("purchased_date", "2026-12-01");
        stockRow(2, FLOUR, 300);
        update();
        grocy.row(STOCK, 1).put("amount", 200);
        grocy.remove(STOCK, 2);
        update();
        long flour = product("Mehl").id();

        JsonNode totals = read("/api/v1/stock-transactions/totals?productId=" + flour);
        for (String part : List.of("/receipts", "/consumption", "/spoilage", "/corrections/increase",
                "/corrections/decrease")) {
            assertThat(totals.at(part + "/amounts")).as(part).isEmpty();
            assertThat(totals.at(part + "/rowsWithoutPrice").asLong()).as(part).isZero();
        }
        JsonNode figures = read("/api/v1/stock/products/" + flour);
        assertThat(figures.has("lastPurchase")).isFalse();
        assertThat(figures.at("/stock/stockAmount/amount").decimalValue()).isEqualByComparingTo("200");
        assertThat(figures.at("/usage/consumption").toString() + figures.at("/usage/spoilage"))
                .doesNotContain("300", "500");
        JsonNode rows = read("/api/v1/stock-transactions?productId=" + flour).path("content");
        assertThat(rows).hasSize(4).allSatisfy(row -> {
            assertThat(row.path("source").asString()).isEqualTo("IMPORT_STOCK");
            assertThat(row.path("reversible").asBoolean()).isFalse();
        });
        for (StockTransaction transaction : newTransactions()) {
            stock.assertProblem(stock.reverse(transaction.getId()), 422, "REVERSAL_IMPORTED");
        }
        consume(1, 50);
        assertThat(read("/api/v1/stock-transactions/totals?productId=" + flour)
                .at("/consumption/amounts/0/amount").decimalValue()).isEqualByComparingTo("50");
    }

    @Test // FM-P-6: no other key takes the place of "initial stock"
    void keyThatIsNotOffered_isLeftOut() throws Exception {
        basics();
        stockRow(1, FLOUR, 500);
        setActive(false);
        try {
            assertThat(codesOf(preview(ImportBehaviour.UPDATE).path("hints"))).contains("STOCK_WITHOUT_KEY");
            assertThat(said(update(), "STOCK_WITHOUT_KEY")).hasSize(1);
            assertThat(newTransactions()).singleElement().extracting(StockTransaction::getKeyId).isNull();
            assertThat(codes(update())).as("nothing is booked").doesNotContain("STOCK_WITHOUT_KEY");
        } finally {
            setActive(true);
        }
    }

    private void setActive(boolean active) {
        KeyView key = keys.findShipped(ShippedKey.INVENTORY_REASON_INITIAL_STOCK).orElseThrow();
        keys.update(key.keyType().id(), key.id(), key.version(), new KeyDraft(key.name(), key.color(), false, active));
    }

    // --- Again (D84) ------------------------------------------------------------------------------------------------

    @Test // FM-IMP-1, D84: untouched stock follows Grocy in every property but the note
    void untouchedStock_followsGrocy() throws Exception {
        basics();
        stockRow(1, FLOUR, 500).put("note", "mine");
        stockRow(2, FLOUR, 300);
        stockRow(3, RICE, 100);
        update();
        StockEntry kept = entry(3);
        newTransactions();
        grocy.row(STOCK, 1).put("amount", 450).put("best_before_date", "2027-03-01").put("location_id", KITCHEN)
                .put("open", 1).put("opened_date", "2026-12-29").put("purchased_date", "2026-12-24")
                .put("price", 0.004).put("shopping_location_id", SHOP).put("note", "theirs");
        grocy.remove(STOCK, 2);
        stockRow(4, RICE, 70);

        JsonNode run = update();

        assertThat(stockCounts(run)).isEqualTo("3 1 2 1 0 0");
        assertThat(inStock()).containsExactly(
                "1: 450 Küche 2027-03-01 opened 2026-12-29 2026-12-24 0.004 Laden mine",
                "3: 100 Keller - closed - - - - -", "4: 70 Keller - closed - - - - -");
        assertThat(entry(3).getVersion()).isEqualTo(kept.getVersion());
        assertThat(newTransactions()).hasSize(1);
        assertThat(said(run, "STOCK_NOTE_DIFFERS")).containsExactly(
                "-: Stock entries with another note in Grocy: 1. The notes in GrocMan stay.");
        assertThat(said(run, "STOCK_CREATED")).singleElement().asString().contains("entries: 1, worth 0 EUR");
        assertThat(said(run, "STOCK_CHANGED")).singleElement().asString().contains("Grocy: 1. ", ": 1.8 EUR");
        assertThat(said(run, "STOCK_CLOSED")).singleElement().asString().contains("closed: 1, worth 0 EUR");
        requireSecondImportChangesNothing();
        stockRow(2, FLOUR, 20); // there again: a used-up entry is not opened again
        assertThat(stockCounts(update())).isEqualTo("4 1 0 3 0 0");
        assertThat(amounts()).containsExactly("1: 450", "3: 100", "4: 70", "2: 20");
        requireSecondImportChangesNothing();
    }

    @Test // D84: what was booked on in GrocMan stays and is named, a reversed booking does not count
    void bookedOnStock_isKept() throws Exception {
        basics();
        for (long number = 1; number <= 7; number++) {
            stockRow(number, number <= 5 ? FLOUR : RICE, 100 * number);
        }
        update();
        consume(1, 10);
        consume(2, 10);
        consume(3, 10);
        stock.expect(stock.reverse(consume(4, 10)), 200);
        consume(5, 500);
        stock.expect(stock.patchJson(StockClient.ENTRIES + "/" + entry(6).getId(), fields("note", "own", "version",
                entry(6).getVersion()), stock.user()), 200);
        consume(7, 700);
        List.of(1L, 4L, 6L).forEach(number -> grocy.row(STOCK, number).put("amount", 1));
        List.of(3L, 5L, 7L).forEach(number -> grocy.remove(STOCK, number));
        newTransactions();

        JsonNode run = update();

        assertThat(stockCounts(run)).isEqualTo("4 0 2 0 2 0");
        assertThat(amounts()).containsExactly("1: 90", "2: 190", "3: 290", "4: 1", "6: 1");
        assertThat(entry(6).getNote()).isEqualTo("own");
        assertThat(said(run, "STOCK_KEPT_CHANGED")).containsExactly("1: This stock was booked on in GrocMan and stays "
                + "as it is: 90 Gramm. Grocy has 1 Gramm, another amount than at the last import. Part of it may now "
                + "be counted twice; please check it.");
        assertThat(said(run, "STOCK_KEPT")).containsExactly("2: This stock was booked on in GrocMan and stays as it "
                + "is: 190 Gramm. Grocy has 200 Gramm.");
        assertThat(said(run, "STOCK_KEPT_GONE")).as("one that is used up here too says nothing").containsExactly(
                "3: This stock was booked on in GrocMan and stays as it is: 290 Gramm. Grocy no longer has it.");
        requireSecondImportChangesNothing();

        stockRow(8, FLOUR, 5);
        run = update();
        assertThat(said(run, "STOCK_KEPT_REPLACED")).hasSize(2).allMatch(text -> text.contains("counted twice"))
                .anyMatch(text -> text.startsWith("3: ")).anyMatch(text -> text.startsWith("5: "));
    }

    @Test // D84: a correction and a move in GrocMan are bookings like a consumption
    void correctedAndMovedStock_isKept() throws Exception {
        basics();
        stockRow(1, FLOUR, 100);
        stockRow(2, FLOUR, 200);
        update();
        stock.expect(stock.post(CORRECTIONS, fields("lines", List.of(fields("stockEntryId", entry(1).getId(), "amount",
                80, "unit", "g", "version", entry(1).getVersion())), "keyId",
                keys.findShipped(ShippedKey.INVENTORY_REASON_FOUND).orElseThrow().id()), StockClient.newKey(),
                stock.user()), 200);
        stock.expect(stock.post(TRANSFERS, fields("lines", List.of(fields("stockEntryId", entry(2).getId(),
                "locationId", location("Küche").id()))), StockClient.newKey(), stock.user()), 200);
        List.of(1L, 2L).forEach(number -> grocy.row(STOCK, number).put("best_before_date", "2027-01-01"));

        assertThat(stockCounts(update())).isEqualTo("2 0 0 0 2 0");
        assertThat(inStock()).containsExactly("1: 80 Keller - closed - - - - -", "2: 200 Küche - closed - - - - -");
    }

    @Test // FM-IMP-1: SKIP only adds
    void skip_onlyAdds() throws Exception {
        basics();
        stockRow(1, FLOUR, 100);
        stockRow(2, FLOUR, 200);
        update();
        grocy.row(STOCK, 1).put("amount", 1).put("location_id", 99);
        grocy.remove(STOCK, 2);
        stockRow(3, FLOUR, 300);

        JsonNode run = completed(imported(ImportBehaviour.SKIP, Map.of()));

        assertThat(stockCounts(run)).isEqualTo("2 1 0 0 1 0");
        assertThat(amounts()).containsExactly("1: 100", "2: 200", "3: 300");
        assertThat(codes(run)).doesNotContain("STOCK_LOCATION_REPLACED", "STOCK_CLOSED");
    }

    @Test // FM-IMP-1: a number that names another product now is another thing
    void otherProduct_isANewEntry() throws Exception {
        basics();
        stockRow(1, FLOUR, 100);
        stockRow(2, FLOUR, 200);
        update();
        consume(2, 1);
        List.of(1L, 2L).forEach(number -> grocy.row(STOCK, number).put("product_id", RICE));

        JsonNode run = update();

        assertThat(stockCounts(run)).isEqualTo("2 2 1 0 0 0");
        assertThat(entries().stream().filter(entry -> !entry.isClosed())
                .map(entry -> entry.getProduct().getId().equals(product("Reis").id()) + " "
                        + plain(entry.getContent().amount()))).containsExactly("false 199", "true 100", "true 200");
        assertThat(said(run, "STOCK_KEPT_GONE")).hasSize(1);
        requireSecondImportChangesNothing();
    }

    @Test // D84, Q-NF-4: what is booked while the import waits for its locks counts as booked on
    void bookingDuringTheImport_isSeen() throws Exception {
        basics();
        stockRow(1, FLOUR, 100);
        update();
        grocy.row(STOCK, 1).put("amount", 40);
        StageReport report = new StageReport(stage.entities());
        ImportStage.StageData data = stage.read(access.open().client(), report);
        long entry = entry(1).getId();

        HeldTransactions.readCommitted(transactions).race(() -> {
            StockEntry locked = entityManager.find(StockEntry.class, entry);
            entityManager.lock(locked.getProduct(), LockModeType.PESSIMISTIC_WRITE);
            LedgerActions.of(context).consume(entry, "30");
        }, () -> {
            TransactionTemplate importing = new TransactionTemplate(transactions);
            importing.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
            importing.executeWithoutResult(_ -> data.plan(new StageContext(false, ImportBehaviour.UPDATE,
                    ImportAnswers.of(Map.of(), Map.of()), report, new StageHandover()))
                    .forEach(change -> change.action().get()));
        });

        assertThat(amounts()).containsExactly("1: 70");
    }

    // --- Below 0 ----------------------------------------------------------------------------------------------------

    @Test // FM-IMP-3: what is set off is named for every location; an entry of a row set off later is closed
    void negativeStock_isSetOff() throws Exception {
        basics();
        stockRow(1, FLOUR, 500).put("stock_id", "x");
        update();
        stockRow(2, FLOUR, -100).put("stock_id", "x").put("open", 1).put("best_before_date", "2027-02-02");
        stockRow(3, RICE, -7).put("stock_id", "y").put("location_id", KITCHEN);

        JsonNode preview = preview(ImportBehaviour.UPDATE);
        assertThat(preview.path("hints").valueStream()
                .filter(hint -> hint.path("code").asString().startsWith("STOCK_NEG")).toList()).singleElement()
                .satisfies(hint -> assertThat(hint.path("arguments").toString()).isEqualTo("[\"2\"]"));
        JsonNode run = update();

        assertThat(stockCounts(run)).isEqualTo("3 1 1 0 2 0");
        assertThat(inStock()).containsExactly("2: 400 Keller 2027-02-02 opened - - - - -");
        assertThat(said(run, "STOCK_NEGATIVE")).containsExactly("2: Grocy contradicts itself. At the location "
                + "\"Keller\" it has 500 Gramm and at the same time -100 Gramm; 400 Gramm are imported there. Please "
                + "count this stock.", "3: Grocy contradicts itself. At the location \"Küche\" it has 0 Gramm and at "
                + "the same time -7 Gramm; 0 Gramm are imported there. Please count this stock.");
        requireSecondImportChangesNothing();
        stockRow(4, RICE, 10).put("stock_id", "y");
        run = update();
        assertThat(said(run, "STOCK_NEGATIVE_ELSEWHERE")).containsExactly("4: Grocy contradicts itself. At the "
                + "location \"Keller\" it has 10 Gramm, but less than 0 of the same stock at another one; 3 Gramm are "
                + "imported here. Please count this stock.");
        assertThat(amounts()).containsExactly("2: 400", "4: 3");
    }

    // --- Where it is ------------------------------------------------------------------------------------------------

    @Test // FM-IMP-3, FM-IMP-5: asked once for all rows, with the name as answer, which is remembered
    void missingLocation_isAskedOnce() throws Exception {
        basics();
        stockRow(1, FLOUR, 100).put("location_id", 99); // has a default location
        stockRow(2, RICE, 200).put("location_id", 99);
        stockRow(3, RICE, 300).putNull("location_id");

        JsonNode preview = preview(ImportBehaviour.UPDATE);
        JsonNode question = question(preview, LOCATION_QUESTION);
        assertThat(question.path("required").asBoolean()).isTrue();
        assertThat(question.has("proposal")).isFalse();
        assertThat(question.path("recordName").asString()).isEqualTo("Reis");
        assertThat(question.path("text").asString()).contains(": 2.");
        assertThat(question.path("choices").valueStream().map(choice -> choice.path("label").asString()))
                .containsExactly("Keller", "Küche", "Truhe");
        JsonNode unanswered = imported(ImportBehaviour.UPDATE, Map.of());
        assertThat(unanswered.path("status").asString()).isEqualTo("FAILED");
        assertThat(stockEntries.count()).isZero();
        String kitchen = question.path("choices").get(1).path("choice").asString();

        JsonNode run = completed(imported(ImportBehaviour.UPDATE, Map.of(LOCATION_QUESTION, kitchen)));

        assertThat(inStock()).extracting(text -> text.substring(0, 12)).containsExactly("1: 100 Küche",
                "2: 200 Küche", "3: 300 Küche");
        assertThat(said(run, "STOCK_LOCATION_REPLACED")).hasSize(1);
        requireSecondImportChangesNothing(); // the answer is remembered
        scope = List.of(ImportScope.MASTER_DATA);
        grocy.product(9, "Salz", GRAM);
        update();
        scope = List.of(ImportScope.STOCK);
        stockRow(4, 9, 400).put("location_id", 98);
        assertThat(stockCounts(update())).as("also for other stock").isEqualTo("4 1 0 3 0 0");
    }

    @Test // FM-IMP-3: an inactive location is where the stock is; without any active one nothing can be asked
    void inactiveLocations() throws Exception {
        basics();
        allLocations().forEach(view -> locations.update(view.id(), view.version(), new LocationDraft(view.name(),
                view.description(), view.type(), false)));
        stockRow(1, FLOUR, 100);
        stockRow(2, FLOUR, 200).put("location_id", 99);

        JsonNode run = update();

        assertThat(stockCounts(run)).isEqualTo("2 1 0 0 1 0");
        assertThat(amounts()).containsExactly("1: 100");
        assertThat(said(run, "STOCK_WITHOUT_LOCATION")).hasSize(1);
        requireSecondImportChangesNothing();
    }

    @Test // FM-S-6, FM-IMP-3: frozen stock is taken as it is, also of a product nobody should freeze
    void freezer_withoutDay() throws Exception {
        basics();
        assertThat(location("Truhe").type()).isEqualTo(LocationType.FREEZER);
        scope = List.of(ImportScope.MASTER_DATA);
        grocy.row(PRODUCTS, RICE).put("should_not_be_frozen", 1);
        update();
        scope = List.of(ImportScope.STOCK);
        stockRow(1, FLOUR, 100).put("location_id", FREEZER).put("best_before_date", "2027-05-01");
        stockRow(2, RICE, 200).put("location_id", FREEZER);

        JsonNode run = update();

        assertThat(inStock()).containsExactly("1: 100 Truhe 2027-05-01 closed - - - - -",
                "2: 200 Truhe - closed - - - - -");
        assertThat(entry(1).getContent().frozenOn()).isNull();
        assertThat(said(run, "STOCK_NOT_FREEZABLE")).singleElement().asString().contains("frozen: 1.");
    }

    // --- What Grocy says about it -----------------------------------------------------------------------------------

    @Test // FM-IMP-3, FM-S-2: amounts, dates, prices, stores and notes GrocMan cannot take over
    void valuesGrocManCannotTakeOver() throws Exception {
        basics();
        stockRow(1, FLOUR, 0.1 + 0.2).put("open", 0).put("opened_date", "2026-12-01");
        stockRow(2, FLOUR, 1.23456).put("open", 1);
        stockRow(3, FLOUR, 0.00001);
        stockRow(4, FLOUR, 1e14);
        stockRow(5, FLOUR, 1).put("best_before_date", "2999-12-31").put("purchased_date", "0024-01-01")
                .put("price", -1).put("shopping_location_id", 99).put("note", "  ");
        stockRow(6, FLOUR, 1).put("best_before_date", "soon").put("price", 0).put("note", "a\u0000b");
        stockRow(7, FLOUR, 1).put("price", 1e18).put("note", "x".repeat(600));
        stockRow(8, FLOUR, 1).put("note", "key " + FakeGrocy.KEY);

        JsonNode run = update();

        assertThat(stockCounts(run)).isEqualTo("8 6 0 0 2 0");
        assertThat(inStock()).containsExactly("1: 0.3 Keller - closed - - - - -", "2: 1.2346 Keller - opened - - - - -",
                "5: 1 Keller - closed - - - - -", "6: 1 Keller - closed - - - - ab",
                "7: 1 Keller - closed - - - - " + "x".repeat(StockEntry.NOTE_MAX_LENGTH),
                "8: 1 Keller - closed - - - - -");
        assertThat(said(run, "STOCK_AMOUNT_ROUNDED")).containsExactly("2: The amount 1.23456 is rounded to 1.2346.");
        assertThat(said(run, "STOCK_AMOUNT_TOO_SMALL")).singleElement().asString().endsWith(" 1.");
        assertThat(said(run, "STOCK_AMOUNT_NOT_USABLE")).singleElement().asString().startsWith("4: ");
        assertThat(said(run, "STOCK_DATE_NOT_USABLE")).containsExactly(
                "5: Date of purchase stays empty: GrocMan cannot take over \"0024-01-01\".",
                "6: Due date stays empty: GrocMan cannot take over \"soon\".");
        assertThat(said(run, "STOCK_PRICE_NOT_USABLE")).extracting(text -> text.substring(0, 2))
                .containsExactly("5:", "7:");
        assertThat(said(run, "STOCK_PRICE_ZERO")).hasSize(1);
        assertThat(said(run, "STOCK_STORE_MISSING")).hasSize(1);
        assertThat(said(run, "STOCK_NOTE_SHORTENED")).containsExactly("7: The note is cut after 500 characters.");
        assertThat(said(run, "STOCK_NOTE_CHARACTERS_REMOVED")).hasSize(1);
        assertThat(said(run, "STOCK_NOTE_HOLDS_KEY")).hasSize(1);
        assertThat(log(run.path("id").asLong(), "en").toString()).doesNotContain(FakeGrocy.KEY);
        requireSecondImportChangesNothing();
    }

    // --- Which product ----------------------------------------------------------------------------------------------

    @Test // FM-IMP-3: stock needs its product, and one whose stock is tracked
    void productsWithoutStock() throws Exception {
        basics();
        stopTracking("Reis");
        grocy.product(9, "Neu", GRAM);
        stockRow(1, FLOUR, 100);
        stockRow(2, RICE, 100);
        stockRow(3, 9, 100);
        stockRow(4, 9, 100);

        JsonNode run = update();

        assertThat(stockCounts(run)).isEqualTo("4 1 0 0 3 0");
        assertThat(said(run, "STOCK_PRODUCT_NOT_TRACKED")).singleElement().asString().startsWith("2: ")
                .endsWith(": 1.");
        assertThat(said(run, "STOCK_PRODUCT_NOT_IMPORTED")).singleElement().asString().startsWith("9: ")
                .endsWith(": 2.");
        stopTracking("Mehl");
        assertThat(stockCounts(update())).isEqualTo("4 0 0 0 4 0");
        assertThat(amounts()).as("what GrocMan refuses is not gone").containsExactly("1: 100");
    }

    private void stopTracking(String name) {
        StoredProduct product = product(name);
        ProductDraft draft = product.draft();
        ProductBehaviour now = draft.behaviour();
        productService.update(product.id(), product.version(), new ProductDraft(draft.name(), draft.description(),
                draft.kind(), draft.labelText(), draft.active(), draft.links(), new ProductBehaviour(false,
                        now.checkStockInRecipes(), now.freezable(), now.openedCountsAsMissing(), now.moveOnOpen()),
                draft.amounts(), draft.shelfLife(), draft.nutrition(), draft.keyIds()));
    }

    @Test // FM-IMP-3, D35, FM-U-3: a product GrocMan had already, with stock, in another unit and without due dates
    void productOfGrocMan_getsTheStock() throws Exception {
        units("Gramm", "Packung", "Kilogramm");
        location(CELLAR, "Keller", 0);
        JsonNode flour = stock.product("name", "Mehl", "stockUnitId", unit("Kilogramm").id(), "neverExpires", true);
        JsonNode rice = stock.product("name", "Reis", "stockUnitId", unit("Packung").id());
        stock.purchase("productId", id(flour), "amount", 2, "unit", "kg");
        grocy.product(FLOUR, "Mehl", GRAM);
        grocy.product(RICE, "Reis", GRAM);
        stockRow(1, FLOUR, 500).put("price", 0.0025).put("best_before_date", "2027-05-01");
        stockRow(2, RICE, 500);
        stockRow(3, RICE, 600);
        scope = List.of(ImportScope.MASTER_DATA, ImportScope.STOCK);
        JsonNode preview = preview(ImportBehaviour.UPDATE);
        assertThat(stockCounts(preview)).isEqualTo("3 1 0 0 2 0");

        JsonNode run = update();

        assertThat(stockCounts(run)).isEqualTo("3 1 0 0 2 0");
        assertThat(inStock()).last().isEqualTo("1: 0.5 Keller - closed - - 2.5 - -");
        assertThat(said(run, "STOCK_DUE_DATE_DROPPED")).hasSize(1);
        assertThat(said(run, "STOCK_THERE_ALREADY")).singleElement().asString().contains("GrocMan: 1.");
        assertThat(said(run, "STOCK_NOT_CONVERTIBLE")).containsExactly("2: The stock of this product is left out: "
                + "GrocMan knows no conversion from Gramm (Grocy) to its stock unit Packung. Rows: 2.");
        requireSecondImportChangesNothing();
        stockRow(4, FLOUR, 0.01);
        assertThat(said(update(), "STOCK_AMOUNT_TOO_SMALL")).as("0.00001 kg").hasSize(1);
        assertThat(id(rice)).isPositive();
    }

    @Test // FM-U-6, D84: after a change of the stock unit there and back at most one correction, then rest
    void changedStockUnit_comesToRest() throws Exception {
        basics();
        scope = List.of(ImportScope.MASTER_DATA, ImportScope.STOCK);
        grocy.add(CONVERSIONS, 77, "{\"from_qu_id\":" + PACK + ",\"to_qu_id\":" + GRAM
                + ",\"factor\":300,\"product_id\":" + FLOUR + "}");
        stockRow(1, FLOUR, 100).put("price", 0.01);
        update();
        stockUnit(PACK);
        grocy.row(STOCK, 1).put("amount", 0.3333333333).put("price", 3);
        assertThat(stockCounts(preview(ImportBehaviour.UPDATE))).startsWith("1 0 ");
        update();
        assertThat(amounts()).containsExactly("1: 0.3333");
        requireSecondImportChangesNothing();
        stockUnit(GRAM);
        grocy.row(STOCK, 1).put("amount", 100).put("price", 0.01);
        newTransactions();
        update();
        assertThat(newTransactions()).hasSizeLessThanOrEqualTo(1);
        assertThat(inStock()).containsExactly("1: 100 Keller - closed - - 0.01 - -");
        requireSecondImportChangesNothing();
    }

    private void stockUnit(long unit) {
        List.of("qu_id_stock", "qu_id_purchase", "qu_id_consume", "qu_id_price")
                .forEach(column -> grocy.row(PRODUCTS, FLOUR).put(column, unit));
    }

    // --- Never expires (D35) ----------------------------------------------------------------------------------------

    private boolean neverExpires(String name) {
        return product(name).draft().shelfLife().neverExpires();
    }

    @Test // D35: never expires only without stock that has a due date, in Grocy or in GrocMan
    void neverExpires_onlyWithoutDatedStock() throws Exception {
        basics();
        scope = List.of(ImportScope.MASTER_DATA);
        for (long number = 11; number <= 14; number++) {
            grocy.product(number, "P" + number, GRAM).put("default_best_before_days", number == 14 ? 0 : -1);
        }
        stockRow(1, 11, 5).put("best_before_date", "2027-05-01");
        stockRow(2, 12, 5).put("best_before_date", "2999-12-31");
        stockRow(3, 11, 5).put("best_before_date", "2999-12-31");

        JsonNode run = update();

        assertThat(List.of(neverExpires("P11"), neverExpires("P12"), neverExpires("P13"), neverExpires("P14")))
                .containsExactly(false, true, true, false);
        assertThat(said(run, "NEVER_EXPIRES_BUT_DATED")).singleElement().asString().startsWith("11: ");
        assertThat(counts(update(), ImportEntity.PRODUCT)).isEqualTo("6 0 0 6 0 0");

        stock.purchase("productId", product("P14").id(), "amount", 5, "unit", "g", "dueDate", "2027-06-01",
                "locationId", location("Keller").id());
        grocy.row(PRODUCTS, 14).put("default_best_before_days", -1);
        run = update();
        assertThat(neverExpires("P14")).as("GrocMan has stock with a due date").isFalse();
        assertThat(said(run, "NEVER_EXPIRES_BUT_DATED")).hasSize(2);
        grocy.row(STOCK, 1).put("best_before_date", "2999-12-31");
        grocy.row(STOCK, 2).put("best_before_date", "2027-05-01");
        update();
        assertThat(List.of(neverExpires("P11"), neverExpires("P12"))).containsExactly(true, false);
    }

    // --- How much it takes (Q-NF-1) ---------------------------------------------------------------------------------

    private void manyRows(int from, int number) {
        for (int row = from; row < from + number; row++) {
            stockRow(row, row % 2 == 0 ? FLOUR : RICE, row).put("price", 0.01).put("location_id", 1 + row % 3)
                    .put("shopping_location_id", SHOP);
        }
    }

    @Test // Q-NF-1: nothing of the import's own per row: only batches of 50 grow with the number
    void rows_needNoStatementsOfTheirOwn() throws Exception {
        basics();
        manyRows(1, FEW);
        long few = statementsOfRun(ImportBehaviour.UPDATE, Map.of());
        long fewAgain = statementsOfRun(ImportBehaviour.UPDATE, Map.of());
        grocy.clear(STOCK);
        update();
        manyRows(1000, MANY);

        long many = statementsOfRun(ImportBehaviour.UPDATE, Map.of());
        long manyAgain = statementsOfRun(ImportBehaviour.UPDATE, Map.of());

        assertThat(entries().stream().filter(entry -> !entry.isClosed())).hasSize(MANY);
        assertThat(many - few).isLessThanOrEqualTo(45);
        assertThat(manyAgain - fewAgain).isLessThanOrEqualTo(4);
    }
}
