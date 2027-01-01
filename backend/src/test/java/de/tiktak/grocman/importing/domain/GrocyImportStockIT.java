package de.tiktak.grocman.importing.domain;

import static de.tiktak.grocman.stock.api.StockClient.id;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mockingDetails;

import de.tiktak.grocman.barcode.domain.LookupFailure;
import de.tiktak.grocman.common.domain.BookingType;
import de.tiktak.grocman.key.domain.BookingKeyService;
import de.tiktak.grocman.key.domain.KeyDraft;
import de.tiktak.grocman.key.domain.KeyView;
import de.tiktak.grocman.key.domain.ShippedKey;
import de.tiktak.grocman.masterdata.domain.ContainerType;
import de.tiktak.grocman.masterdata.domain.LocationDraft;
import de.tiktak.grocman.masterdata.domain.LocationType;
import de.tiktak.grocman.masterdata.domain.ProductBehaviour;
import de.tiktak.grocman.masterdata.domain.ProductDraft;
import de.tiktak.grocman.masterdata.domain.ProductLinks;
import de.tiktak.grocman.masterdata.domain.ProductSync;
import de.tiktak.grocman.masterdata.domain.ShelfLife;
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
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.test.util.AopTestUtils;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

/** The import of the present stock from Grocy (FM-IMP-3, FM-IMP-5, D84), and products that never expire (D35). */
class GrocyImportStockIT extends ImportTestBase {

    /** Numbers of {@link #basics} in Grocy. */
    private static final long BUSHEL = 4;
    private static final long CAN = 5;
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

    @Override
    JsonNode update() throws Exception {
        return completed(super.update());
    }

    private static JsonNode completed(JsonNode run) {
        assertThat(run.path("status").asString()).startsWith("COMPLETED");
        return run;
    }

    private static String stockCounts(JsonNode run) {
        return counts(run, ImportEntity.STOCK_ENTRY);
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
                + "\"Vorratskammer\" it has 3 Flasche and at the same time -1 Flasche; the import goes by 2 "
                + "Flasche there. "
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
        assertThat(said(run, "STOCK_KEPT")).as("at every run").isEqualTo(said(update(), "STOCK_KEPT"))
                .containsExactly("2: This stock was booked on in GrocMan and stays as it "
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
        assertThat(said(run, "STOCK_LEFT_REPLACED")).containsExactly("2: This stock stays in GrocMan as it is, because "
                + "the import only adds: 200 Gramm. Grocy no longer has it, but has new stock of this product. It may "
                + "now be counted twice; please check it.");
        assertThat(codes(completed(imported(ImportBehaviour.SKIP, Map.of())))).as("nothing is added")
                .doesNotContain("STOCK_LEFT_REPLACED");
    }

    @Test // FM-IMP-5, D84: the preview says it too, only of the product with new stock, also of stock booked on
    void skip_saysWhatMayBeCountedTwice() throws Exception {
        basics();
        stockRow(1, FLOUR, 100);
        stockRow(2, FLOUR, 200);
        stockRow(3, RICE, 300);
        update();
        consume(2, 10);
        List.of(1L, 2L, 3L).forEach(number -> grocy.remove(STOCK, number));
        stockRow(4, FLOUR, 300);

        assertThat(codesOf(preview(ImportBehaviour.SKIP).path("hints")))
                .containsExactlyInAnyOrder("STOCK_LEFT_REPLACED", "STOCK_KEPT_REPLACED", "STOCK_CREATED");
        JsonNode run = completed(imported(ImportBehaviour.SKIP, Map.of()));
        assertThat(said(run, "STOCK_LEFT_REPLACED")).singleElement().asString().startsWith("1: ");
        assertThat(said(run, "STOCK_KEPT_REPLACED")).singleElement().asString().startsWith("2: ");
    }

    @Test // D84: under SKIP a row that names another product now adds nothing, and is said
    void skip_rowOfAnotherProduct() throws Exception {
        basics();
        stockRow(1, FLOUR, 100);
        update();
        grocy.row(STOCK, 1).put("product_id", RICE);

        JsonNode run = completed(imported(ImportBehaviour.SKIP, Map.of()));

        assertThat(stockCounts(run)).isEqualTo("1 0 0 0 1 0");
        assertThat(said(run, "STOCK_LEFT_OTHER_PRODUCT")).containsExactly("1: This stock stays in GrocMan as it is, "
                + "because the import only adds: 100 Gramm. In Grocy it now belongs to the product \"Reis\". Please "
                + "check it.");
        consume(1, 100);
        run = completed(imported(ImportBehaviour.SKIP, Map.of()));
        assertThat(stockCounts(run)).isEqualTo("1 0 0 0 1 0");
        assertThat(codes(run)).as("nothing is said about an entry that is used up")
                .doesNotContain("STOCK_LEFT_OTHER_PRODUCT");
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
        assertThat(said(run, "STOCK_KEPT_OTHER_PRODUCT")).containsExactly("2: This stock was booked on in GrocMan and "
                + "stays as it is: 199 Gramm. In Grocy it now belongs to the product \"Reis\". It may now be counted "
                + "twice; please check it.");
        assertThat(codes(run)).doesNotContain("STOCK_KEPT_GONE", "STOCK_KEPT_REPLACED");
        requireSecondImportChangesNothing();
    }

    @Test // D84, Q-NF-4: what is booked while the import waits for its locks counts as booked on
    void bookingDuringTheImport_isSeen() throws Exception {
        basics();
        stockRow(1, FLOUR, 100);
        update();
        grocy.row(STOCK, 1).put("amount", 40);
        StageReport report = new StageReport(stage.entities());
        ImportStage.StageData data = stage.read(access.open().client(), report, StageHandover.ofRun());
        long entry = entry(1).getId();

        HeldTransactions.readCommitted(transactions).race(() -> {
            StockEntry locked = entityManager.find(StockEntry.class, entry);
            entityManager.lock(locked.getProduct(), LockModeType.PESSIMISTIC_WRITE);
            LedgerActions.of(context).consume(entry, "30");
        }, () -> {
            TransactionTemplate importing = new TransactionTemplate(transactions);
            importing.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
            importing.executeWithoutResult(_ -> data.plan(new StageContext(ImportBehaviour.UPDATE,
                    ImportAnswers.of(Map.of(), Map.of()), report, StageHandover.ofRun()))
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
                + "\"Keller\" it has 500 Gramm and at the same time -100 Gramm; the import goes by 400 Gramm "
                + "there. Please "
                + "count this stock.", "3: Grocy contradicts itself. At the location \"Küche\" it has 0 Gramm and at "
                + "the same time -7 Gramm; the import goes by 0 Gramm there. Please count this stock.");
        requireSecondImportChangesNothing();
        stockRow(4, RICE, 10).put("stock_id", "y");
        run = update();
        assertThat(said(run, "STOCK_NEGATIVE_ELSEWHERE")).containsExactly("4: Grocy contradicts itself. At the "
                + "location \"Keller\" it has 10 Gramm, but less than 0 of the same stock at another one; the "
                + "import goes by 3 Gramm here. Please count this stock.");
        assertThat(amounts()).containsExactly("2: 400", "4: 3");
    }

    @Test // FM-IMP-3, D84: stock that stays although its row was set off is still in Grocy
    void stockThatStays_wasSetOff() throws Exception {
        basics();
        stockRow(1, FLOUR, 300).put("stock_id", "x");
        stockRow(2, RICE, 300).put("stock_id", "y");
        update();
        consume(1, 10);
        stockRow(3, FLOUR, -100).put("stock_id", "x");
        stockRow(4, RICE, -100).put("stock_id", "y");

        List<String> skipped = said(completed(imported(ImportBehaviour.SKIP, Map.of())), "STOCK_KEPT_SET_OFF");

        assertThat(skipped).hasSize(2).first().isEqualTo("1: This stock stays in GrocMan as it is: 290 Gramm. Grocy "
                + "still has a row for it, but nothing is left of that once what is below 0 of the same stock "
                + "is set off. It "
                + "may now be counted twice or be too much; please check it.");
        JsonNode run = update();
        assertThat(said(run, "STOCK_KEPT_SET_OFF")).containsExactly(skipped.getFirst());
        assertThat(codes(run)).doesNotContain("STOCK_KEPT_GONE", "STOCK_KEPT_REPLACED");
        assertThat(amounts()).containsExactly("1: 290", "3: 200", "4: 200");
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
        assertThat(said(run, "STOCK_VALUE_NOT_USABLE")).containsExactly(
                "5: Date of purchase stays empty: GrocMan cannot take over \"0024-01-01\".",
                "5: Price stays empty: GrocMan cannot take over \"-1\".",
                "6: Due date stays empty: GrocMan cannot take over \"soon\".",
                "7: Price stays empty: GrocMan cannot take over \"1000000000000000000\".");
        assertThat(said(run, "STOCK_PRICE_ZERO")).hasSize(1);
        assertThat(said(run, "STOCK_STORE_MISSING")).hasSize(1);
        assertThat(said(run, "STOCK_NOTE_SHORTENED")).containsExactly("7: The note is cut after 500 characters.");
        assertThat(said(run, "STOCK_NOTE_CHARACTERS_REMOVED")).hasSize(1);
        assertThat(said(run, "STOCK_NOTE_HOLDS_KEY")).hasSize(1);
        assertThat(log(run.path("id").asLong(), "en").toString()).doesNotContain(FakeGrocy.KEY);
        requireSecondImportChangesNothing();
    }

    // --- What cannot be read ----------------------------------------------------------------------------------------

    @Test // FM-IMP-3, D84: an amount that cannot be read closes and changes nothing, and new stock is left out
    void unreadableAmount_keepsTheEntry() throws Exception {
        basics();
        for (long number = 1; number <= 5; number++) {
            stockRow(number, FLOUR, 300);
        }
        update();
        List<String> before = inStock();
        newTransactions();
        grocy.row(STOCK, 1).put("amount", "many").put("location_id", KITCHEN);
        grocy.row(STOCK, 2).putNull("amount");
        grocy.row(STOCK, 3).put("amount", 1e120);
        grocy.row(STOCK, 4).put("amount", 1e14);
        grocy.row(STOCK, 5).remove("amount");
        stockRow(6, FLOUR, 0).put("amount", "many");

        assertThat(codesOf(preview(ImportBehaviour.UPDATE).path("hints"))).containsOnly("STOCK_AMOUNT_NOT_READABLE",
                "STOCK_AMOUNT_ABSENT", "STOCK_AMOUNT_NOT_USABLE");
        JsonNode run = update();

        assertThat(stockCounts(run)).isEqualTo("6 0 0 0 6 0");
        assertThat(inStock()).isEqualTo(before);
        assertThat(newTransactions()).isEmpty();
        assertThat(said(run, "STOCK_AMOUNT_NOT_READABLE")).extracting(text -> text.substring(0, 2))
                .containsExactlyInAnyOrder("1:", "3:", "6:");
        assertThat(said(run, "STOCK_AMOUNT_ABSENT")).containsExactlyInAnyOrder("2: Left out: Grocy has no amount for "
                + "this stock. If GrocMan has this stock, it stays as it is.", "5: Left out: Grocy has no amount for "
                + "this stock. If GrocMan has this stock, it stays as it is.");
        assertThat(said(run, "STOCK_AMOUNT_NOT_READABLE")).contains("1: Left out: Grocy has no readable amount for "
                + "this stock (\"many\"). If GrocMan has this stock, it stays as it is.");
        assertThat(said(run, "STOCK_AMOUNT_NOT_USABLE")).singleElement().asString().startsWith("4: ");
        assertThat(codes(run)).doesNotContain("STOCK_AMOUNT_TOO_SMALL", "STOCK_CLOSED");
        grocy.row(STOCK, 1).put("amount", 0.00001);
        run = update();
        assertThat(said(run, "STOCK_AMOUNT_TOO_SMALL")).as("a number that rounds to 0").hasSize(1);
        assertThat(amounts()).containsExactly("2: 300", "3: 300", "4: 300", "5: 300");
    }

    @Test // FM-IMP-3: what cannot be read also closes nothing of the same stock_id
    void unreadableRow_keepsItsWholeStock() throws Exception {
        basics();
        List.of(1L, 2L, 3L, 4L, 5L, 6L).forEach(number -> stockRow(number, FLOUR, 100 * number)
                .put("stock_id", number <= 2 ? "a" : number <= 4 ? "b" : "c"));
        update();
        List<String> before = inStock();
        grocy.row(STOCK, 1).put("amount", "?");
        grocy.row(STOCK, 2).put("amount", -5);
        grocy.row(STOCK, 3).put("product_id", "?");
        grocy.row(STOCK, 4).put("amount", 7);
        grocy.row(STOCK, 5).put("amount", -5).put("location_id", "?");

        JsonNode run = update();

        assertThat(inStock()).isEqualTo(before);
        assertThat(stockCounts(run)).isEqualTo("6 0 0 0 6 0");
        assertThat(said(run, "STOCK_AMOUNT_NOT_READABLE")).singleElement().asString().startsWith("1: ");
        assertThat(said(run, "STOCK_PRODUCT_NOT_READABLE")).singleElement().asString().startsWith("3: ");
        assertThat(said(run, "STOCK_UNSURE")).extracting(text -> text.substring(0, 2))
                .containsExactlyInAnyOrder("2:", "4:", "5:", "6:");
        assertThat(said(run, "STOCK_UNSURE")).contains("4: Left out: Grocy has 7 Gramm here, but a value of the same "
                + "stock is missing or cannot be read, so it is not certain how much of it there is. If GrocMan has "
                + "this stock, it stays as it is. Please count it.");
        assertThat(codes(run)).doesNotContain("STOCK_CLOSED", "STOCK_CHANGED", "STOCK_NEGATIVE",
                "STOCK_PRODUCT_NOT_IMPORTED");
    }

    /** Of flour. */
    private static String keptUnsure(int entries) {
        return "1: It is not certain how much of this product Grocy has; the messages about its stock say why. Entries "
                + "that Grocy no longer has therefore stay in GrocMan as they are: " + entries + ". Part of the stock "
                + "may now be counted twice; please check it.";
    }

    @Test // FM-IMP-3, D86: stock moved in Grocy beside a row that cannot be read is neither missing nor there twice
    void movedStockBesideAnUnreadableRow_isKept() throws Exception {
        basics();
        List.of(1L, 2L, 3L).forEach(number -> stockRow(number, FLOUR, 100 * number).put("stock_id", "a"));
        stockRow(5, FLOUR, 50);
        stockRow(6, RICE, 60);
        update();
        grocy.row(STOCK, 1).put("amount", "?");
        grocy.remove(STOCK, 3);
        grocy.remove(STOCK, 5);
        grocy.remove(STOCK, 6);
        stockRow(4, FLOUR, 300).put("stock_id", "a").put("location_id", KITCHEN);
        String kept = keptUnsure(2);

        assertThat(said(completed(imported(ImportBehaviour.SKIP, Map.of())), "STOCK_KEPT_UNSURE"))
                .containsExactly(kept);
        assertThat(hint(preview(ImportBehaviour.UPDATE).path("hints"), "STOCK_KEPT_UNSURE").path("recordName")
                .asString()).isEqualTo("Mehl");
        JsonNode run = update();

        assertThat(said(run, "STOCK_KEPT_UNSURE")).containsExactly(kept);
        assertThat(amounts()).as("only rice is closed").containsExactly("1: 100", "2: 200", "3: 300", "5: 50");
        assertThat(stockCounts(run)).isEqualTo("3 0 1 0 3 0");
        requireSecondImportChangesNothing();

        grocy.row(STOCK, 1).put("amount", 100);
        run = update();
        assertThat(inStock()).containsExactly("1: 100 Keller - closed - - - - -", "2: 200 Keller - closed - - - - -",
                "4: 300 Küche - closed - - - - -");
        assertThat(codes(run)).doesNotContain("STOCK_KEPT_UNSURE");
    }

    @Test // FM-IMP-3, D86: a row that no longer says its product leaves the stock of its entry unsure as well
    void unreadableProduct_keepsWhatIsGone() throws Exception {
        basics();
        stockRow(1, FLOUR, 100);
        stockRow(2, FLOUR, 200);
        update();
        grocy.row(STOCK, 1).put("product_id", "?");
        grocy.remove(STOCK, 2);

        JsonNode run = update();

        assertThat(amounts()).containsExactly("1: 100", "2: 200");
        assertThat(said(run, "STOCK_KEPT_UNSURE")).singleElement().asString().startsWith("1: ").contains("are: 1.");
    }

    /** Three rows of one stock; the first cannot be read any more, and the third was moved and is number 4 now. */
    private void unreadableBesideMoved(Object amountOfTheFirst) throws Exception {
        basics();
        List.of(1L, 2L, 3L).forEach(number -> stockRow(number, FLOUR, 100 * number).put("stock_id", "a"));
        update();
        grocy.row(STOCK, 1).set("amount", json.valueToTree(amountOfTheFirst));
        grocy.remove(STOCK, 3);
        stockRow(4, FLOUR, 300).put("stock_id", "a").put("location_id", KITCHEN);
    }

    private JsonNode requireAllKept(ImportBehaviour behaviour) throws Exception {
        List<String> before = inStock();
        newTransactions();
        JsonNode run = completed(imported(behaviour, Map.of()));
        assertThat(inStock()).isEqualTo(before);
        assertThat(newTransactions()).isEmpty();
        assertThat(stockCounts(run)).isEqualTo("3 0 0 0 3 0");
        assertThat(said(run, "STOCK_AMOUNT_NOT_READABLE")).singleElement().asString().startsWith("1: ")
                .contains("(\"?\")");
        assertThat(said(run, "STOCK_KEPT_UNSURE")).containsExactly(keptUnsure(1));
        assertThat(codes(run)).doesNotContain("STOCK_CLOSED");
        return run;
    }

    @ParameterizedTest // FM-IMP-3, D86: what cannot be read comes before the unit that is gone, whatever is asked for
    @EnumSource(ImportBehaviour.class)
    void unreadableAmount_ofAProductWithoutItsUnit(ImportBehaviour behaviour) throws Exception {
        unreadableBesideMoved("?");
        stockUnit(FLOUR, 99);

        List<String> hints = codesOf(preview(behaviour).path("hints"));
        assertThat(hints).contains("STOCK_KEPT_UNSURE", "STOCK_AMOUNT_NOT_READABLE", "STOCK_UNIT_NOT_IMPORTED")
                .doesNotContain("STOCK_CLOSED");
        JsonNode run = requireAllKept(behaviour);

        assertThat(said(run, "STOCK_UNIT_NOT_IMPORTED")).singleElement().asString().endsWith(" Rows: 3.");
        assertThat(said(run, "STOCK_UNSURE")).hasSize(2).last().asString()
                .startsWith("4: Left out: Grocy has 300 (unknown unit) here, but a value of the same stock ");
        assertThat(codes(run)).hasSize(5);
    }

    @ParameterizedTest // FM-IMP-3, D86: the same when GrocMan does not track the stock of the product any more
    @EnumSource(ImportBehaviour.class)
    void unreadableAmount_ofAProductThatIsNotTracked(ImportBehaviour behaviour) throws Exception {
        unreadableBesideMoved("?");
        stopTracking("Mehl");

        assertThat(codesOf(preview(behaviour).path("hints"))).contains("STOCK_KEPT_UNSURE");
        JsonNode run = requireAllKept(behaviour);

        assertThat(said(run, "STOCK_PRODUCT_NOT_TRACKED")).singleElement().asString().endsWith(" 3.");
        assertThat(codes(run)).hasSize(5);
    }

    /** How a record of an earlier import can be lost in Grocy. */
    enum Lost { ROW_GONE, NAME_UNREADABLE, NAME_TOO_LONG, NAME_WITH_KEY }

    static Stream<Arguments> lostProducts() {
        return Stream.of(Lost.values()).flatMap(lost -> Stream.of(ImportBehaviour.values())
                .map(behaviour -> Arguments.of(lost, behaviour)));
    }

    private void lose(String table, long number, Lost lost) {
        switch (lost) {
            case ROW_GONE -> grocy.remove(table, number);
            case NAME_UNREADABLE -> grocy.row(table, number).putArray("name").add("x");
            case NAME_TOO_LONG -> grocy.row(table, number).put("name", "x".repeat(101));
            case NAME_WITH_KEY -> grocy.row(table, number).put("name", "x" + FakeGrocy.KEY);
        }
    }

    /** {@code code number name arguments} of everything about stock. */
    private static List<String> aboutStock(JsonNode messages) {
        return messages.valueStream().filter(message -> message.path("code").asString().startsWith("STOCK_"))
                .map(message -> String.join(" ", message.path("code").asString(),
                        message.path("externalId").asString("-"), message.path("recordName").asString("-"),
                        message.path("arguments").toString())).sorted().toList();
    }

    /** An import of which the preview says the same about the stock, in messages and counts (FM-IMP-5). */
    private JsonNode importedAsPreviewed(ImportBehaviour behaviour) throws Exception {
        JsonNode preview = preview(behaviour);
        JsonNode run = completed(imported(behaviour, answersOf(preview)));
        assertThat(aboutStock(log(run.path("id").asLong(), "de"))).as("%s of %s", behaviour, scope)
                .isEqualTo(aboutStock(preview.path("hints")));
        assertThat(stockCounts(run)).as("%s of %s", behaviour, scope).isEqualTo(stockCounts(preview));
        return run;
    }

    private static List<List<ImportScope>> stockAloneAndWithMasterData() {
        return List.of(List.of(ImportScope.STOCK), List.of(ImportScope.MASTER_DATA, ImportScope.STOCK));
    }

    @ParameterizedTest // FM-IMP-3, D86: whatever becomes of its row, an imported product is the one it became before
    @MethodSource("lostProducts")
    void unreadableAmount_ofAProductGrocyHasNoMore(Lost lost, ImportBehaviour behaviour) throws Exception {
        basics();
        stockRow(2, FLOUR, 200);
        stockRow(3, FLOUR, 300);
        update();
        lose(PRODUCTS, FLOUR, lost);
        grocy.remove(STOCK, 3);
        stockRow(4, FLOUR, 300).put("amount", "?");
        for (List<ImportScope> chosen : stockAloneAndWithMasterData()) {
            scope = chosen;

            JsonNode run = importedAsPreviewed(behaviour);

            assertThat(aboutStock(log(run.path("id").asLong(), "en")))
                    .filteredOn(text -> !text.startsWith("STOCK_PRODUCT_NOT_IMPORTED")).containsExactly(
                            "STOCK_AMOUNT_NOT_READABLE 4 Mehl [\"?\"]", "STOCK_KEPT_UNSURE 1 Mehl [\"1\"]");
            assertThat(said(run, "STOCK_PRODUCT_NOT_IMPORTED")).hasSize(lost == Lost.ROW_GONE ? 1 : 0);
            assertThat(amounts()).containsExactly("2: 200", "3: 300");
        }
    }

    static Stream<Arguments> lostBasics() {
        return Stream.of(Map.entry(UNITS, GRAM), Map.entry(LOCATIONS, CELLAR), Map.entry(STORES, SHOP))
                .flatMap(basic -> lostProducts().map(Arguments::get)
                        .map(lost -> Arguments.of(basic.getKey(), basic.getValue(), lost[0], lost[1])));
    }

    @ParameterizedTest // FM-IMP-3, FM-IMP-5: so is a unit, a location or a store
    @MethodSource("lostBasics")
    void stockOfABasicRecordGrocyHasNoMore(String table, long number, Lost lost, ImportBehaviour behaviour)
            throws Exception {
        basics();
        stockRow(1, FLOUR, 100).put("shopping_location_id", SHOP);
        update();
        lose(table, number, lost);
        stockRow(2, RICE, -4).putNull("stock_id");
        long amount = 100;
        for (List<ImportScope> chosen : stockAloneAndWithMasterData()) {
            scope = chosen;
            amount += 50;
            grocy.row(STOCK, 1).put("amount", amount);
            stockRow(amount, FLOUR, amount).put("shopping_location_id", SHOP);

            JsonNode run = importedAsPreviewed(behaviour);

            boolean follows = behaviour == ImportBehaviour.UPDATE;
            assertThat(aboutStock(log(run.path("id").asLong(), "en"))).filteredOn(
                    text -> !text.startsWith("STOCK_UNIT_MISSING")) // about the values of the products
                    .containsExactlyElementsOf(Stream.of(
                            follows ? "STOCK_CHANGED - - [\"1\",\"0\",\"EUR\"]" : "",
                            "STOCK_CREATED - - [\"1\",\"0\",\"EUR\"]",
                            "STOCK_NEGATIVE_OF_UNKNOWN 2 Reis [\"-4\",\"Gramm\"]")
                            .filter(text -> !text.isEmpty()).toList());
            assertThat(inStock()).contains((follows ? "1: " + amount : "1: 100") + " Keller - closed - - - Laden -",
                    amount + ": " + amount + " Keller - closed - - - Laden -");
        }
    }

    @Test // FM-IMP-3, FM-IMP-5: what a location becomes in this import counts more than what it was before
    void stockOfALocationThatIsSeparated_movesInThePreviewToo() throws Exception {
        basics();
        scope = List.of(ImportScope.MASTER_DATA, ImportScope.STOCK);
        long hall = 4;
        location(hall, "keller", 0); // shares the record of "Keller"
        stockRow(1, FLOUR, 100);
        stockRow(2, FLOUR, 200).put("location_id", hall);
        update();
        assertThat(inStock()).containsExactly("1: 100 Keller - closed - - - - -", "2: 200 Keller - closed - - - - -");
        grocy.row(LOCATIONS, hall).put("name", "Flur");

        JsonNode run = importedAsPreviewed(ImportBehaviour.UPDATE);

        assertThat(codes(run)).contains("SEPARATED");
        assertThat(stockCounts(run)).isEqualTo("2 0 1 1 0 0");
        assertThat(inStock()).containsExactly("1: 100 Keller - closed - - - - -", "2: 200 Flur - closed - - - - -");
    }

    @ParameterizedTest // FM-IMP-3, FM-IMP-5: what an import made and somebody deleted since is nothing any more
    @EnumSource(ImportBehaviour.class)
    void stockOfAProductDeletedInBoth(ImportBehaviour behaviour) throws Exception {
        basics();
        StoredProduct rice = product("Reis");
        productService.delete(rice.id(), rice.version());
        grocy.remove(PRODUCTS, RICE);
        stockRow(1, RICE, 5);
        stockRow(2, RICE, 5).put("amount", "?");
        for (List<ImportScope> chosen : stockAloneAndWithMasterData()) {
            scope = chosen;

            JsonNode run = importedAsPreviewed(behaviour);

            assertThat(aboutStock(log(run.path("id").asLong(), "en"))).containsExactly(
                    "STOCK_AMOUNT_NOT_READABLE 2 2 [\"?\"]", "STOCK_PRODUCT_NOT_IMPORTED 2 2 [\"2\"]");
            assertThat(amounts()).isEmpty();
        }
    }

    @Test // FM-IMP-3: nobody knows whether a note differs that cannot be read
    void unreadableNote_ofAnEntryWithANote() throws Exception {
        basics();
        stockRow(1, FLOUR, 100).put("note", "hinten");
        update();
        grocy.row(STOCK, 1).put("amount", 90).putArray("note").add("vorn");

        JsonNode run = importedAsPreviewed(ImportBehaviour.UPDATE);

        assertThat(said(run, "STOCK_VALUE_KEPT")).containsExactly(
                "1: Note stays as it is in GrocMan: \"?\" from Grocy cannot be taken over.");
        assertThat(codes(run)).doesNotContain("STOCK_NOTE_DIFFERS");
        assertThat(inStock()).containsExactly("1: 90 Keller - closed - - - - hinten");
    }

    @Test // FM-IMP-3: "import the master data first" is no advice about products that are there
    void stockOfProductsThatAreAllGoneInGrocy() throws Exception {
        basics();
        stockRow(1, FLOUR, 100);
        update();
        grocy.clear(PRODUCTS);

        JsonNode run = update();

        assertThat(codes(run)).contains("STOCK_PRODUCT_NOT_IMPORTED").doesNotContain("STOCK_WITHOUT_PRODUCTS");
        assertThat(namedIn(run, "STOCK_PRODUCT_NOT_IMPORTED")).containsExactly("Mehl");
        assertThat(amounts()).containsExactly("1: 100");
    }

    @Test // FM-IMP-3, D86: a row that names a product nobody knows is still the entry it became
    void unreadableAmount_ofAnEntryWhoseProductIsUnknownNow() throws Exception {
        basics();
        stockRow(1, FLOUR, 100);
        stockRow(2, FLOUR, 200);
        update();
        grocy.row(STOCK, 1).put("product_id", 99).put("amount", "?");
        grocy.remove(STOCK, 2);

        JsonNode run = update();

        assertThat(namedIn(run, "STOCK_AMOUNT_NOT_READABLE")).containsExactly("Mehl");
        assertThat(said(run, "STOCK_KEPT_UNSURE")).containsExactly(keptUnsure(1));
        assertThat(amounts()).containsExactly("1: 100", "2: 200");
    }

    @Test // FM-IMP-3, D86: which stock it is matters only beside stock below 0, and then neither changes anything
    void unreadableStockId_isSaid() throws Exception {
        basics();
        stockRow(1, RICE, 10).put("stock_id", "z");
        stockRow(2, RICE, 20).put("stock_id", "z");
        stockRow(3, FLOUR, 5);
        update();
        grocy.row(STOCK, 1).putArray("stock_id").add("z");
        grocy.row(STOCK, 3).put("amount", 6).putArray("stock_id").add("s3");
        grocy.remove(STOCK, 2);
        stockRow(4, RICE, -4).put("stock_id", "z");
        stockRow(5, RICE, 3);
        String unreadable = "in Grocy \"stock_id\" is \"?\" here, which GrocMan cannot read.";

        assertThat(codesOf(preview(ImportBehaviour.UPDATE).path("hints"))).contains("ROW_NOT_READABLE",
                "VALUE_NOT_READABLE", "STOCK_KEPT_UNSURE").doesNotContain("STOCK_CLOSED", "STOCK_NEGATIVE_COUNT");
        JsonNode run = update();

        assertThat(amounts()).containsExactly("1: 10", "2: 20", "3: 6", "5: 3");
        assertThat(said(run, "ROW_NOT_READABLE")).containsExactly("1: Left out: " + unreadable);
        assertThat(said(run, "VALUE_NOT_READABLE")).containsExactly("3: \"stock_id\" is not taken over: Grocy has "
                + "\"?\" there, which GrocMan cannot read.");
        assertThat(said(run, "STOCK_UNSURE")).singleElement().asString().startsWith("4: Left out: Grocy has -4 ");
        assertThat(namedIn(run, "STOCK_KEPT_UNSURE")).containsExactly("Reis");
        requireSecondImportChangesNothing();
    }

    @Test // FM-IMP-3: "the import goes by ..." is not said of stock that is left out
    void contradictionsOfStockThatIsLeftOut_areNotSaid() throws Exception {
        basics();
        stockUnit(FLOUR, 99);
        stopTracking("Reis");
        for (long product : List.of(FLOUR, RICE)) {
            stockRow(10 * product, product, 10).put("stock_id", "n" + product);
            stockRow(10 * product + 1, product, -4).put("stock_id", "n" + product);
        }

        assertThat(codesOf(preview(ImportBehaviour.UPDATE).path("hints"))).doesNotContain("STOCK_NEGATIVE_COUNT");
        JsonNode run = update();

        assertThat(codes(run)).containsExactlyInAnyOrder("STOCK_UNIT_NOT_IMPORTED", "STOCK_PRODUCT_NOT_TRACKED");
        assertThat(amounts()).isEmpty();
    }

    @Test // FM-IMP-3, D86 n: known limit: rows left out for a reason that is known make nothing unsure
    void readableAmounts_ofAProductWithoutItsUnit() throws Exception {
        unreadableBesideMoved(100);
        stockUnit(FLOUR, 99);

        JsonNode run = update();

        assertThat(amounts()).containsExactly("1: 100", "2: 200");
        assertThat(codes(run)).contains("STOCK_UNIT_NOT_IMPORTED", "STOCK_CLOSED").doesNotContain("STOCK_KEPT_UNSURE");
    }

    @Test // FM-IMP-3, D86: an entry that is used up already is not kept, and nothing is said about it
    void entryThatIsClosed_isNotKeptAsUnsure() throws Exception {
        basics();
        stockRow(1, FLOUR, 100);
        stockRow(2, FLOUR, 200);
        update();
        grocy.remove(STOCK, 2);
        assertThat(said(update(), "STOCK_CLOSED")).singleElement().asString()
                .startsWith("-: Stock entries of which Grocy has nothing any more and that are closed: 1");
        grocy.row(STOCK, 1).put("amount", "?");

        JsonNode run = update();

        assertThat(codes(run)).contains("STOCK_AMOUNT_NOT_READABLE").doesNotContain("STOCK_KEPT_UNSURE");
        assertThat(amounts()).containsExactly("1: 100");
    }

    @Test // FM-IMP-3: a list or an object has no text: the message quotes "?"
    void valuesThatAreNoSingleValue_areQuotedAsUnknown() throws Exception {
        basics();
        stockRow(1, FLOUR, 100).putArray("amount").add(100);
        stockRow(2, FLOUR, 100).putObject("price").put("eur", 1);
        grocy.row(STOCK, 2).putArray("note").add("n");

        JsonNode run = update();

        assertThat(said(run, "STOCK_AMOUNT_NOT_READABLE")).containsExactly("1: Left out: Grocy has no readable amount "
                + "for this stock (\"?\"). If GrocMan has this stock, it stays as it is.");
        assertThat(said(run, "STOCK_VALUE_NOT_USABLE")).hasSize(2).allMatch(text -> text.contains("\"?\""))
                .anyMatch(text -> text.startsWith("2: Price stays empty"))
                .anyMatch(text -> text.startsWith("2: Note stays empty"));
        assertThat(inStock()).containsExactly("2: 100 Keller - closed - - - - -");
        run = update();
        assertThat(codes(run)).as("nobody knows whether it differs").doesNotContain("STOCK_NOTE_DIFFERS");
        assertThat(said(run, "STOCK_VALUE_KEPT")).containsExactlyInAnyOrder(
                "2: Price stays as it is in GrocMan: \"?\" from Grocy cannot be taken over.",
                "2: Note stays as it is in GrocMan: \"?\" from Grocy cannot be taken over.");
    }

    @Test // FM-IMP-3, D86: everything can be read, and yet nobody knows how much there is
    void negativeStockOfUnknownStock_keepsWhatIsGone() throws Exception {
        basics();
        stockRow(1, FLOUR, 100);
        stockRow(2, FLOUR, 200);
        update();
        grocy.remove(STOCK, 2);
        stockRow(3, FLOUR, -5).putNull("stock_id");

        JsonNode run = update();

        assertThat(said(run, "STOCK_KEPT_UNSURE")).containsExactly(keptUnsure(1));
        assertThat(amounts()).containsExactly("1: 100", "2: 200");
    }

    @Test // FM-IMP-3: of a row that is left out nothing else is claimed: no "imported as unopened"
    void valuesOfStockThatIsLeftOut_areNotSaid() throws Exception {
        basics();
        stockUnit(FLOUR, PACK);
        stockRow(1, FLOUR, 1).put("open", "?").put("price", 0).put("shopping_location_id", 77);
        stockRow(2, RICE, 0.00001).put("open", "?").put("price", 0).put("shopping_location_id", 77);
        stockRow(3, RICE, 5).put("price", 0);
        stockRow(4, RICE, 1e14).put("open", "?");
        stockRow(5, RICE, 1).put("stock_id", "n").put("open", "?");
        stockRow(6, RICE, -0.99999).put("stock_id", "n").put("open", "?"); // what Grocy says about itself stays true

        JsonNode run = update();

        assertThat(amounts()).containsExactly("3: 5");
        assertThat(codes(run)).containsExactlyInAnyOrder("STOCK_NOT_CONVERTIBLE", "STOCK_AMOUNT_TOO_SMALL",
                "STOCK_AMOUNT_NOT_USABLE", "STOCK_PRICE_ZERO", "STOCK_CREATED", "STOCK_NEGATIVE");
        assertThat(said(run, "STOCK_PRICE_ZERO")).singleElement().asString().endsWith(": 1.");
    }

    @Test // FM-IMP-3: messages about stock name its product as it is called after the import
    void messages_nameAProductWhoseNewNameWasRefused() throws Exception {
        basics();
        scope = List.of(ImportScope.MASTER_DATA, ImportScope.STOCK);
        stockRow(1, FLOUR, 100);
        stockRow(2, FLOUR, 200);
        update();
        grocy.row(PRODUCTS, FLOUR).put("name", "taken");
        grocy.row(PRODUCTS, RICE).put("name", "Basmati");
        grocy.row(STOCK, 1).put("amount", "?");
        grocy.remove(STOCK, 2);
        stockRow(3, RICE, 10).put("amount", "?");
        createdMeanwhile("TAKEN");

        JsonNode run = update();

        assertThat(said(run, "PRODUCT_REFUSED")).hasSize(1);
        assertThat(namedIn(run, "STOCK_KEPT_UNSURE")).containsExactly("Mehl");
        assertThat(namedIn(run, "STOCK_AMOUNT_NOT_READABLE")).containsExactly("Mehl", "Basmati");
    }

    @Test // FM-IMP-3, D84: below 0 without a word of which stock: everything can be read, and the message says so
    void negativeStockOfUnknownStock_isNamed() throws Exception {
        basics();
        stockRow(1, RICE, -5).putNull("stock_id");
        stockRow(2, FLOUR, 10).put("stock_id", "x").putNull("location_id");
        stockRow(3, FLOUR, -4).put("stock_id", "x").putNull("location_id");

        JsonNode run = update();

        assertThat(said(run, "STOCK_NEGATIVE_OF_UNKNOWN")).containsExactly("1: Left out: Grocy has -5 Gramm here, less "
                + "than 0, and does not say of which stock. If GrocMan has this stock, it stays as it is. Please count "
                + "the stock of this product.");
        assertThat(said(run, "STOCK_NEGATIVE_NOWHERE")).containsExactly("3: Grocy contradicts itself. Without a usable "
                + "location it has 10 Gramm and at the same time -4 Gramm of the same stock; the import goes by "
                + "6 Gramm. "
                + "Please count this stock.");
        assertThat(codes(run)).doesNotContain("STOCK_UNSURE", "STOCK_NEGATIVE");
        assertThat(hint(preview(ImportBehaviour.UPDATE).path("hints"), "STOCK_NEGATIVE_COUNT").path("arguments")
                .toString()).isEqualTo("[\"1\"]");
    }

    @Test // FM-IMP-3: a value that is missing is called missing, never quoted
    void absentValues_areNotQuoted() throws Exception {
        basics();
        fullRow(1);
        update();
        fullRow(2);
        List<String> columns = List.of("best_before_date", "purchased_date", "open", "price", "shopping_location_id");
        columns.forEach(column -> List.of(1, 2).forEach(number -> grocy.row(STOCK, number).remove(column)));

        JsonNode run = update();

        assertThat(said(run, "STOCK_VALUE_KEPT_ABSENT")).hasSize(columns.size()).contains(
                "1: Price stays as it is in GrocMan: Grocy does not say anything about it.");
        assertThat(said(run, "STOCK_VALUE_ABSENT")).hasSize(columns.size() - 1).contains(
                "2: Price stays empty: Grocy does not say anything about it.");
        assertThat(said(run, "STOCK_OPENED_ABSENT")).containsExactly(
                "2: Imported as unopened: Grocy does not say whether it is opened.");
        assertThat(log(run.path("id").asLong(), "en").toString()).doesNotContain("\\\"\\\"");
        assertThat(inStock()).containsExactly(FULL, "2: 100 Keller - closed - - - - -");
    }

    @Test // FM-IMP-3, D35: a due date that cannot be read stays, also of a product that never expires
    void unreadableDueDate_ofWhatNeverExpires() throws Exception {
        basics();
        fullRow(1);
        update();
        neverExpiresHere("Mehl");
        grocy.row(STOCK, 1).put("best_before_date", "?").put("amount", 90);

        JsonNode run = update();

        assertThat(inStock()).containsExactly(FULL.replace("1: 100", "1: 90"));
        assertThat(codes(run)).contains("STOCK_VALUE_KEPT").doesNotContain("STOCK_DUE_DATE_DROPPED");
    }

    @Test // FM-IMP-3, D84: an entry keeps every value that cannot be read, and follows in all others
    void unreadableValues_changeNothing() throws Exception {
        basics();
        fullRow(1);
        fullRow(2);
        update();
        for (String column : List.of("location_id", "best_before_date", "purchased_date", "open", "price",
                "shopping_location_id")) {
            grocy.row(STOCK, 1).put(column, "?");
        }
        grocy.row(STOCK, 1).put("amount", 90);
        grocy.row(STOCK, 2).put("opened_date", "?").put("price", 1e18).putNull("location_id");

        JsonNode run = update();

        assertThat(inStock()).containsExactly(
                "1: 90 Keller 2027-03-01 opened 2026-12-29 2026-12-24 0.004 Laden -",
                "2: 100 Keller 2027-03-01 opened 2026-12-29 2026-12-24 0.004 Laden -");
        assertThat(said(run, "STOCK_VALUE_KEPT")).containsExactlyInAnyOrder(Stream.concat(
                Stream.of("Location", "Due date", "Opened", "Date of purchase", "Price", "Store").map(label -> "1: "
                        + label + " stays as it is in GrocMan: \"?\" from Grocy cannot be taken over."),
                Stream.of("2: Date of opening stays as it is in GrocMan: \"?\" from Grocy cannot be taken over.",
                        "2: Price stays as it is in GrocMan: \"1000000000000000000\" from Grocy cannot be taken "
                                + "over.")).toArray(String[]::new));
        assertThat(codes(run)).doesNotContain("STOCK_VALUE_NOT_USABLE", "STOCK_LOCATION_DEFAULT",
                "STOCK_STORE_MISSING");
        requireSecondImportChangesNothing();
    }

    @Test // FM-IMP-3: new stock goes without what cannot be read, and each value is named
    void unreadableValuesOfNewStock_areNamed() throws Exception {
        basics();
        ObjectNode row = fullRow(1);
        for (String column : List.of("location_id", "best_before_date", "purchased_date", "open", "price",
                "shopping_location_id")) {
            row.put(column, "?");
        }

        JsonNode run = update();

        assertThat(inStock()).containsExactly("1: 100 Küche - closed - - - - -");
        assertThat(said(run, "STOCK_VALUE_NOT_USABLE")).extracting(text -> text.substring(3, text.indexOf(" stays")))
                .containsExactlyInAnyOrder("Due date", "Date of purchase", "Price", "Store");
        assertThat(said(run, "STOCK_OPENED_NOT_READABLE")).containsExactly("1: Imported as unopened: Grocy does not "
                + "say in a readable way whether it is opened (\"?\").");
        assertThat(said(run, "STOCK_LOCATION_DEFAULT")).containsExactly("1: Grocy names no usable location for this "
                + "stock. It goes to the default location \"Küche\".");
    }

    /** Opened stock of flour in the cellar of which everything is said. */
    private ObjectNode fullRow(long number) {
        return stockRow(number, FLOUR, 100).put("best_before_date", "2027-03-01").put("open", 1)
                .put("opened_date", "2026-12-29").put("purchased_date", "2026-12-24").put("price", 0.004)
                .put("shopping_location_id", SHOP);
    }

    private static final String FULL = "1: 100 Keller 2027-03-01 opened 2026-12-29 2026-12-24 0.004 Laden -";

    static Stream<Arguments> oneField() {
        return Stream.of(Arguments.of("amount", 90, FULL.replace("1: 100", "1: 90")),
                Arguments.of("best_before_date", "2027-03-02", FULL.replace("2027-03-01", "2027-03-02")),
                Arguments.of("price", 0.005, FULL.replace("0.004", "0.005")),
                Arguments.of("location_id", KITCHEN, FULL.replace("Keller", "Küche")),
                Arguments.of("shopping_location_id", null, FULL.replace("Laden", "-")),
                Arguments.of("purchased_date", "2026-12-25", FULL.replace("2026-12-24", "2026-12-25")),
                Arguments.of("opened_date", "2026-12-28", FULL.replace("2026-12-29", "2026-12-28")),
                Arguments.of("open", 0, FULL.replace("opened 2026-12-29", "closed -")));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("oneField") // FM-IMP-1, D84: one changed value is enough, and nothing else changes
    void oneChangedValue_isFollowed(String column, Object value, String expected) throws Exception {
        basics();
        fullRow(1);
        update();
        assertThat(inStock()).containsExactly(FULL);
        grocy.row(STOCK, 1).set(column, json.valueToTree(value));

        assertThat(stockCounts(update())).isEqualTo("1 0 1 0 0 0");

        assertThat(inStock()).containsExactly(expected);
        requireSecondImportChangesNothing();
    }

    @Test // D84: opened without a day in Grocy: that it is opened is enough
    void openedWithoutDay_isFollowed() throws Exception {
        basics();
        stockRow(1, FLOUR, 100);
        update();
        grocy.row(STOCK, 1).put("open", 1);

        assertThat(stockCounts(update())).isEqualTo("1 0 1 0 0 0");
        assertThat(inStock()).containsExactly("1: 100 Keller - opened - - - - -");
    }

    @Test // D84, FM-CT-1: Grocy knows neither container nor tare: they stay when the amount follows
    void containerAndTare_areKept() throws Exception {
        basics();
        stockRow(1, FLOUR, 100);
        update();
        JsonNode type = stock.containerType(50);
        stock.expect(stock.patchJson(StockClient.ENTRIES + "/" + entry(1).getId(), fields("containerTypeId", id(type),
                "tareWeight", 60, "version", entry(1).getVersion()), stock.user()), 200);
        grocy.row(STOCK, 1).put("amount", 90);

        update();

        assertThat(amounts()).containsExactly("1: 90");
        EntryContent content = entry(1).getContent();
        assertThat(content.tareWeight()).isEqualByComparingTo("60");
        assertThat(content.containerType()).isNotNull().extracting(ContainerType::getId).isEqualTo(id(type));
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
        assertThat(said(run, "STOCK_DUE_DATE_DROPPED")).as("Q-I18N-3").containsExactly(
                "1: The due date May 1, 2027 is not taken over: in GrocMan this product never expires.");
        assertThat(log(run.path("id").asLong(), "de").toString()).contains("Das Haltbarkeitsdatum 01.05.2027 wird");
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
        stockUnit(FLOUR, PACK);
        grocy.row(STOCK, 1).put("amount", 0.3333333333).put("price", 3);
        assertThat(stockCounts(preview(ImportBehaviour.UPDATE))).startsWith("1 0 ");
        update();
        assertThat(amounts()).containsExactly("1: 0.3333");
        requireSecondImportChangesNothing();
        stockUnit(FLOUR, GRAM);
        grocy.row(STOCK, 1).put("amount", 100).put("price", 0.01);
        newTransactions();
        update();
        assertThat(newTransactions()).hasSizeLessThanOrEqualTo(1);
        assertThat(inStock()).containsExactly("1: 100 Keller - closed - - 0.01 - -");
        requireSecondImportChangesNothing();
    }

    @Test // D84, FM-U-6: what was booked on is compared in the unit of the last import, else every run calls it changed
    void bookedOnStock_inAnotherStockUnit() throws Exception {
        basics();
        scope = List.of(ImportScope.MASTER_DATA, ImportScope.STOCK);
        grocy.add(CONVERSIONS, 77, "{\"from_qu_id\":" + PACK + ",\"to_qu_id\":" + GRAM
                + ",\"factor\":300,\"product_id\":" + FLOUR + "}");
        stockRow(1, FLOUR, 100);
        stockRow(2, FLOUR, 100);
        update();
        consume(1, 10);
        stock.expect(stock.post(TRANSFERS, fields("lines", List.of(fields("stockEntryId", entry(2).getId(),
                "locationId", location("Küche").id()))), StockClient.newKey(), stock.user()), 200);
        stockUnitHere("Packung");
        scope = List.of(ImportScope.STOCK);

        JsonNode run = update();

        assertThat(amounts()).containsExactly("1: 0.3", "2: 0.3333");
        assertThat(said(run, "STOCK_KEPT")).containsExactly("1: This stock was booked on in GrocMan and stays as it "
                + "is: 0.3 Packung. Grocy has 100 Gramm.");
        assertThat(said(run, "STOCK_KEPT_EQUAL")).as("compared in the unit of now").singleElement().asString()
                .endsWith(": 1.");
        assertThat(codes(run)).doesNotContain("STOCK_KEPT_CHANGED");
    }

    @Test // D84: what was booked on and is almost nothing in Grocy now was not set off, it has another amount
    void bookedOnStock_almostNothingInGrocy() throws Exception {
        basics();
        scope = List.of(ImportScope.MASTER_DATA, ImportScope.STOCK);
        grocy.add(CONVERSIONS, 77, "{\"from_qu_id\":" + PACK + ",\"to_qu_id\":" + GRAM
                + ",\"factor\":0.001,\"product_id\":" + FLOUR + "}");
        stockRow(1, FLOUR, 100);
        update();
        consume(1, 10);
        List.of("qu_id_stock", "qu_id_purchase", "qu_id_consume", "qu_id_price")
                .forEach(column -> grocy.row(PRODUCTS, FLOUR).put(column, PACK));
        scope = List.of(ImportScope.STOCK);
        grocy.row(STOCK, 1).put("amount", 0.01);

        JsonNode run = update();

        assertThat(said(run, "STOCK_KEPT_CHANGED")).containsExactly("1: This stock was booked on in GrocMan and stays "
                + "as it is: 90 Gramm. Grocy has 0.01 Packung, another amount than at the last import. Part of it may "
                + "now be counted twice; please check it.");
        assertThat(codes(run)).doesNotContain("STOCK_KEPT_SET_OFF", "STOCK_AMOUNT_TOO_SMALL");
        assertThat(amounts()).containsExactly("1: 90");
    }

    // --- Products that are refused or left out in the same run -------------------------------------------------------

    /** How often the products were saved, attempts that were taken back included. */
    private long savesOfProducts() {
        return mockingDetails(AopTestUtils.<ProductSync>getTargetObject(productSync)).getInvocations().stream()
                .filter(call -> call.getMethod().getName().equals("save")).count();
    }

    @Test // FM-IMP-3, FM-U-6: the products are done a second time; the stock is read once, and each row is said once
    void stockOfRefusedProduct_afterARepetition() throws Exception {
        basics();
        scope = List.of(ImportScope.MASTER_DATA, ImportScope.STOCK);
        grocy.add(CONVERSIONS, 77, "{\"from_qu_id\":3,\"to_qu_id\":" + GRAM + ",\"factor\":900,\"product_id\":"
                + FLOUR + "}");
        stockRow(1, FLOUR, 100);
        stockRow(2, RICE, 200);
        update();
        StoredProduct refused = product("Mehl");
        grocy.row(CONVERSIONS, 77).put("factor", 950);
        stockUnit(FLOUR, PACK); // no way from g
        grocy.row(STOCK, 1).put("amount", 7);
        stockRow(3, FLOUR, 5);
        grocy.row(STOCK, 2).put("amount", 190);
        grocy.product(8, "Zucker", 99); // a unit Grocy does not have
        stockRow(4, 8, 1);
        stockRow(5, 8, 1);
        grocy.product(9, "Salz", GRAM).put("default_best_before_days", -1);
        stockRow(6, 9, 40).put("best_before_date", "2027-05-01");
        List.of(FLOUR, RICE, 8L, 9L).forEach(product -> barcode(product, "code" + product));
        long saves = savesOfProducts();
        Map<String, Long> readings = readingsOfTables();

        JsonNode run = update();

        assertThat(savesOfProducts() - saves).as("a real repetition").isEqualTo(2);
        readingsOfTables().forEach((table, times) -> assertThat(times - readings.get(table)).as(table).isEqualTo(1));
        assertThat(counts(run, ImportEntity.BARCODE)).as("the stage between them").isEqualTo("4 3 0 0 1 0");
        assertThat(said(run, "BARCODES_WITHOUT_PRODUCT")).singleElement().asString().contains("product No. 8 ");
        assertThat(product("Mehl")).isEqualTo(refused);
        assertThat(counts(run, ImportEntity.PRODUCT)).isEqualTo("4 1 0 1 2 0");
        assertThat(stockCounts(run)).isEqualTo("6 1 1 0 4 0");
        assertThat(amounts()).containsExactly("1: 100", "2: 190", "6: 40");
        assertThat(said(run, "PRODUCT_REFUSED")).singleElement().asString().startsWith("1: ");
        assertThat(said(run, "STOCK_NOT_CONVERTIBLE")).containsExactly("1: The stock of this product is left out: "
                + "GrocMan knows no conversion from Packung (Grocy) to its stock unit Gramm. Rows: 2.");
        assertThat(said(run, "STOCK_PRODUCT_NOT_IMPORTED")).containsExactly("8: The stock of this product is left out, "
                + "because the product was not imported or no longer exists in Grocy. Rows: 2.");
        assertThat(said(run, "NEVER_EXPIRES_BUT_DATED")).as("said by both attempts, kept of one").hasSize(1);
        assertThat(neverExpires("Salz")).isFalse();
        run = update();
        assertThat(stockCounts(run)).isEqualTo("6 0 0 2 4 0");
    }

    private void barcode(long product, String code) {
        grocy.add(BARCODES, 100 + product, "{\"barcode\":\"" + code + "\",\"amount\":null,\"qu_id\":null,"
                + "\"shopping_location_id\":null,\"last_price\":null,\"note\":null,\"product_id\":" + product + "}");
    }

    @Test // FM-IMP-3: stock of a new product the rules refuse stays out, once and truly, until the product is there
    void stockOfNewRefusedProduct_isLeftOut() throws Exception {
        basics();
        scope = List.of(ImportScope.MASTER_DATA, ImportScope.STOCK);
        grocy.product(9, "Salz", GRAM);
        stockRow(1, 9, 40);
        stockRow(2, RICE, 20);
        doAnswer(call -> {
            CompletableFuture.runAsync(this::saltByHand).join(); // after the products were read
            return call.callRealMethod();
        }).doCallRealMethod().when(AopTestUtils.<ProductSync>getTargetObject(productSync)).save(any(), any(), any());

        JsonNode run = update();

        assertThat(said(run, "PRODUCT_REFUSED")).singleElement().asString().startsWith("9: ");
        assertThat(said(run, "STOCK_PRODUCT_NOT_IMPORTED")).singleElement().asString().startsWith("9: ");
        assertThat(stockCounts(run)).isEqualTo("2 1 0 0 1 0");
        assertThat(amounts()).containsExactly("2: 20");
        assertThat(stockCounts(update())).as("it is recognised now").isEqualTo("2 1 0 1 0 0");
        assertThat(amounts()).containsExactly("2: 20", "1: 40");
    }

    private void saltByHand() {
        try {
            stock.product("name", "SALZ");
        } catch (Exception failure) {
            throw new IllegalStateException(failure);
        }
    }

    @Test // FM-IMP-3, FM-IMP-5: Grocy's unit of a product that keeps its own is not there: that is said, not "no way"
    void stockInAUnitThatIsNotThere_isLeftOut() throws Exception {
        basics();
        scope = List.of(ImportScope.MASTER_DATA, ImportScope.STOCK);
        stockRow(1, FLOUR, 100);
        update();
        stockUnit(FLOUR, 99);

        JsonNode run = update();

        assertThat(amounts()).containsExactly("1: 100");
        assertThat(stockCounts(run)).isEqualTo("1 0 0 0 1 0");
        assertThat(said(run, "STOCK_UNIT_NOT_IMPORTED")).containsExactly("1: The stock of this product is left out: "
                + "the unit Grocy has it in is missing there, cannot be read or is not in GrocMan. Rows: 1.");
        assertThat(codes(run)).doesNotContain("STOCK_NOT_CONVERTIBLE");
    }

    private void stockUnitHere(String unit) {
        StoredProduct product = product("Mehl");
        ProductDraft draft = product.draft();
        ProductLinks links = draft.links();
        productService.update(product.id(), product.version(), new ProductDraft(draft.name(), draft.description(),
                draft.kind(), draft.labelText(), draft.active(), new ProductLinks(links.productGroupId(),
                        links.parentProductId(), unit(unit).id(), links.purchaseUnitId(), links.consumeUnitId(),
                        links.defaultContainerTypeId(), links.defaultLocationId(), links.consumeLocationId(),
                        links.defaultStoreId()),
                draft.behaviour(), draft.amounts(), draft.shelfLife(), draft.nutrition(), draft.keyIds()));
    }

    @Test // FM-IMP-5: a preview refuses nothing whose way only this import creates: a conversion, or a unit with it
    void plannedWay_isNotRefused() throws Exception {
        units("Gramm", "Packung", "Kilogramm", "Scheffel", "Dose");
        location(CELLAR, "Keller", 0);
        for (String name : List.of("Reis", "Mehl", "Salz")) {
            stock.product("name", name, "stockUnitId", unit(name.equals("Mehl") ? "Gramm" : "Packung").id());
        }
        grocy.product(RICE, "Reis", GRAM);
        grocy.product(FLOUR, "Mehl", BUSHEL);
        grocy.product(9, "Salz", CAN);
        conversion(70, PACK, GRAM, "500");
        conversion(71, BUSHEL, GRAM, "20000");
        stockRow(1, RICE, 1000);
        stockRow(2, FLOUR, 2);
        stockRow(3, 9, 5).put("open", "?");
        grocy.row(STOCK, 1).put("open", "?"); // is imported: what is said about its values stays
        scope = List.of(ImportScope.MASTER_DATA, ImportScope.STOCK);
        JsonNode hints = preview(ImportBehaviour.UPDATE).path("hints");

        assertThat(hint(hints, "STOCK_WAY_PLANNED").path("arguments").toString()).isEqualTo("[\"2\"]");
        assertThat(hint(hints, "STOCK_NOT_CONVERTIBLE").path("arguments").get(2).asString()).isEqualTo("1");
        assertThat(hint(hints, "STOCK_OPENED_NOT_READABLE").path("recordName").asString()).isEqualTo("Reis");
        JsonNode run = completed(imported(ImportBehaviour.UPDATE, proposals()));

        assertThat(amounts()).containsExactly("1: 2", "2: 40000");
        assertThat(codes(run)).doesNotContain("STOCK_WAY_PLANNED");
        assertThat(said(run, "STOCK_NOT_CONVERTIBLE")).singleElement().asString().startsWith("9: ");
    }

    /**
     * FM-IMP-3, FM-U-3: Grocy gives rice a parent with a way from packages to grams, but the rules refuse rice, so it
     * has neither parent nor way. What was planned for it must not be said of a run: nothing is planned any more.
     */
    @Test
    void wayPlannedForARefusedProduct_isNoWayInARun() throws Exception {
        basics();
        scope = List.of(ImportScope.MASTER_DATA, ImportScope.STOCK);
        conversion(70, PACK, GRAM, "500");
        grocy.row(CONVERSIONS, 70).put("product_id", FLOUR);
        grocy.row(PRODUCTS, RICE).put("name", "taken").put("parent_product_id", FLOUR);
        stockUnit(RICE, PACK);
        stockRow(1, RICE, 2);
        createdMeanwhile("TAKEN");

        JsonNode run = update();

        assertThat(namedIn(run, "PRODUCT_REFUSED")).hasSize(1);
        assertThat(codes(run)).doesNotContain("STOCK_WAY_PLANNED");
        assertThat(said(run, "STOCK_NOT_CONVERTIBLE")).containsExactly("2: The stock of this product is left out: "
                + "GrocMan knows no conversion from Packung (Grocy) to its stock unit Gramm. Rows: 1.");
        assertThat(amounts()).isEmpty();
    }

    /** The only one with this code. */
    private static JsonNode hint(JsonNode hints, String code) {
        List<JsonNode> found = hints.valueStream().filter(hint -> hint.path("code").asString().equals(code)).toList();
        assertThat(found).as(code).hasSize(1);
        return found.getFirst();
    }

    private void stockUnit(long product, long unit) {
        List.of("qu_id_stock", "qu_id_purchase", "qu_id_consume", "qu_id_price")
                .forEach(column -> grocy.row(PRODUCTS, product).put(column, unit));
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
        assertThat(said(run, "NEVER_EXPIRES_BUT_DATED")).singleElement().asString().startsWith("11: ");
        assertThat(said(run, "NEVER_EXPIRES_BUT_DATED_HERE")).singleElement().asString().startsWith("14: ");
        grocy.row(STOCK, 1).put("best_before_date", "2999-12-31");
        grocy.row(STOCK, 2).put("best_before_date", "2027-05-01");
        update();
        assertThat(List.of(neverExpires("P11"), neverExpires("P12"))).containsExactly(true, false);
    }

    @Test // D35: known limit: when the last dated row is used up in Grocy, only the next import sets it
    void neverExpires_settlesOneRunLate() throws Exception {
        basics();
        scope = List.of(ImportScope.MASTER_DATA, ImportScope.STOCK);
        grocy.product(11, "P11", GRAM).put("default_best_before_days", -1);
        stockRow(1, 11, 5).put("best_before_date", "2027-05-01");
        stockRow(2, 11, 5).put("best_before_date", "2999-12-31");
        assertThat(said(update(), "NEVER_EXPIRES_BUT_DATED")).hasSize(1);
        grocy.remove(STOCK, 1);

        JsonNode run = update();
        assertThat(neverExpires("P11")).isFalse();
        assertThat(said(run, "NEVER_EXPIRES_BUT_DATED_HERE")).singleElement().asString()
                .contains("the next import does that once this stock is gone");
        assertThat(codes(run)).doesNotContain("NEVER_EXPIRES_BUT_DATED");

        run = update();
        assertThat(neverExpires("P11")).isTrue();
        assertThat(codes(run)).doesNotContain("NEVER_EXPIRES_BUT_DATED_HERE");
        assertThat(amounts()).containsExactly("2: 5");
    }

    @Test // D35: a product that never expires already follows Grocy alone, whatever dated stock GrocMan has beside it
    void neverExpiresAlready_staysSo() throws Exception {
        basics();
        scope = List.of(ImportScope.MASTER_DATA);
        grocy.product(11, "P11", GRAM);
        update();
        stock.purchase("productId", product("P11").id(), "amount", 5, "unit", "g", "dueDate", "2027-06-01",
                "locationId", location("Keller").id());
        neverExpiresHere("P11");
        grocy.row(PRODUCTS, 11).put("default_best_before_days", -1);

        JsonNode run = update();

        assertThat(neverExpires("P11")).isTrue();
        assertThat(codes(run)).doesNotContain("NEVER_EXPIRES_BUT_DATED", "NEVER_EXPIRES_BUT_DATED_HERE");
    }

    private void neverExpiresHere(String name) {
        StoredProduct product = product(name);
        ProductDraft draft = product.draft();
        productService.update(product.id(), product.version(), new ProductDraft(draft.name(), draft.description(),
                draft.kind(), draft.labelText(), draft.active(), draft.links(), draft.behaviour(), draft.amounts(),
                new ShelfLife(draft.shelfLife().dueType(), true, null, null, null, null, draft.shelfLife().chillMode(),
                        null),
                draft.nutrition(), draft.keyIds()));
    }

    // --- How much it takes (Q-NF-1) ---------------------------------------------------------------------------------

    private void manyRows(int from, int number) {
        for (int row = from; row < from + number; row++) {
            stockRow(row, row % 2 == 0 ? FLOUR : RICE, row).put("price", 0.01).put("location_id", 1 + row % 3)
                    .put("shopping_location_id", SHOP);
        }
    }

    @Test // FM-IMP-3, D35: all stages judge the same state of the products and the stock, each read once
    void allScopes_readEveryTableOnce() throws Exception {
        basics();
        stockRow(1, FLOUR, 100);
        barcode(FLOUR, "flour");
        scope = List.of(ImportScope.PICTURES, ImportScope.STOCK, ImportScope.MASTER_DATA);
        Map<String, Long> before = readingsOfTables();
        assertThat(stagesOf(preview(ImportBehaviour.UPDATE))).isEqualTo(ALL_STAGES);
        readingsOfTables().forEach((table, times) -> assertThat(times - before.get(table)).as(table).isEqualTo(1));
        assertThat(stagesOf(update())).isEqualTo(ALL_STAGES);
        readingsOfTables().forEach((table, times) -> assertThat(times - before.get(table)).as(table).isEqualTo(2));
        assertThat(amounts()).containsExactly("1: 100");
    }

    @Test // FM-IMP-2: the pictures come last, each saved by itself: that Grocy is gone by then costs no stock
    void failedPictures_keepTheStock() throws Exception {
        basics();
        stockRow(1, FLOUR, 100);
        for (int product = 10; product < 20; product++) {
            grocy.product(product, "P" + product, GRAM).put("picture_file_name", product + ".jpg");
            grocy.fails(FakeGrocy.pictureOf(product + ".jpg"), LookupFailure.UNREACHABLE);
        }
        grocy.beforeAnswer(path -> {
            if (path.startsWith(FakeGrocy.PICTURES)) {
                grocy.fails(FakeGrocy.INFO, LookupFailure.UNREACHABLE);
            }
        });
        scope = List.of(ImportScope.MASTER_DATA, ImportScope.STOCK, ImportScope.PICTURES);

        JsonNode run = imported(ImportBehaviour.UPDATE, Map.of());

        assertThat(run.path("stages").valueStream().map(stage -> stage.path("status").asString()))
                .containsExactly("COMPLETED", "COMPLETED", "COMPLETED", "COMPLETED", "FAILED");
        assertThat(amounts()).containsExactly("1: 100");
    }

    private static final List<String> ALL_STAGES =
            List.of("BASIC_MASTER_DATA", "PRODUCTS", "BARCODES", "STOCK", "PICTURES");

    private static List<String> stagesOf(JsonNode run) {
        return run.path("stages").valueStream().map(stage -> stage.path("stage").asString()).toList();
    }

    /** How often each table that several stages could need was read, and that of the stage between them. */
    private Map<String, Long> readingsOfTables() {
        return Stream.of(PRODUCTS, BARCODES, STOCK).collect(Collectors.toMap(Function.identity(),
                table -> grocy.requests().stream()
                        .filter(call -> call.address().getPath().endsWith("/objects/" + table)).count()));
    }

    // --- Another address (FM-IMP-1, D84 r, s) -----------------------------------------------------------------------

    @Test // FM-IMP-1, D84 r, s: stock saved from another address mixes the records; only the master data settle it
    void stockOfAnotherAddress_isAWarningEverywhere() throws Exception {
        basics();
        connectTo(OTHER);
        stockRow(1, FLOUR, 100);
        assertThat(previewed()).containsExactly(CHANGED);

        assertThat(logged(update())).containsExactly(CHANGED);

        assertThat(amounts()).containsExactly("1: 100");
        assertThat(previewed()).as("there").containsExactly(MIXED);
        connectTo(FakeGrocy.ADDRESS);
        assertThat(previewed()).as("and here").containsExactly(MIXED);
        assertThat(logged(update())).as("which the stock alone does not settle").containsExactly(MIXED);
        assertThat(previewed()).containsExactly(MIXED);
        scope = List.of(ImportScope.MASTER_DATA);
        assertThat(logged(update())).as("the run that settles it").containsExactly(MIXED);
        scope = List.of(ImportScope.STOCK);
        assertThat(previewed()).isEmpty();
        assertThat(logged(update())).isEmpty();
        connectTo(OTHER);
        assertThat(previewed()).containsExactly(CHANGED);
    }

    @Test // FM-IMP-1, D84 s: a run of the stock that saved no origin, or was taken back, mixes nothing
    void stockOfAnotherAddress_thatSavedNothing() throws Exception {
        basics();
        stockRow(1, FLOUR, 100);
        update();
        connectTo(OTHER);

        assertThat(stockCounts(update())).isEqualTo("1 0 0 1 0 0");
        assertThat(previewed()).as("still the same warning").containsExactly(CHANGED);
        grocy.row(STOCK, 1).put("amount", 60);
        assertThat(stockCounts(update())).as("an entry known already").isEqualTo("1 0 1 0 0 0");
        stockRow(2, FLOUR, 5);
        stockRow(3, RICE, 5).putNull("location_id"); // a question nobody answers
        assertThat(imported(ImportBehaviour.UPDATE, Map.of()).path("status").asString()).isEqualTo("FAILED");

        assertThat(previewed()).containsExactly(CHANGED);
        connectTo(FakeGrocy.ADDRESS);
        assertThat(previewed()).isEmpty();
        assertThat(amounts()).containsExactly("1: 60");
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
        assertThat(many - few).isLessThanOrEqualTo(10);
        assertThat(manyAgain - fewAgain).isLessThanOrEqualTo(2);
    }
}
