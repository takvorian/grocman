package de.tiktak.grocman.stock.api;

import static de.tiktak.grocman.stock.api.StockClient.ENTRIES;
import static de.tiktak.grocman.stock.api.StockClient.PURCHASES;
import static de.tiktak.grocman.stock.api.StockClient.body;
import static de.tiktak.grocman.stock.api.StockClient.id;
import static de.tiktak.grocman.stock.api.StockClient.newKey;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import de.tiktak.grocman.key.domain.BookingKeyService;
import de.tiktak.grocman.key.domain.ShippedKey;
import de.tiktak.grocman.masterdata.domain.ShippedUnit;
import de.tiktak.grocman.masterdata.domain.Store;
import de.tiktak.grocman.masterdata.domain.UnitService;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.TestUsers;
import jakarta.persistence.EntityManagerFactory;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Q-NF-1: stock loads nothing per row, however many different records the rows name. */
@IntegrationTest
class StockStatementCountsIT {

    private static final int FEW = 2;
    private static final int MANY = 12;
    /**
     * Writes go to the database in batches, so more lines need no more statements, except at most one new block of ids
     * for each of the three sequences whose number of ids depends on the lines (entries, rows, prices).
     */
    private static final long NEW_BLOCKS = 3;

    @Autowired
    private MockMvc mvc;
    @Autowired
    private JsonMapper json;
    @Autowired
    private UnitService units;
    @Autowired
    private TestUsers users;
    @Autowired
    private EntityManagerFactory entityManagerFactory;
    @Autowired
    private BookingKeyService keys;

    private StockClient stock;
    private JsonNode pack;

    @BeforeEach
    void setUp() throws Exception {
        stock = new StockClient(mvc, json, units, users);
        pack = stock.packageUnit();
    }

    /** Lines whose products, barcodes, locations, stores and container types are all different. */
    private List<Map<String, Object>> lines(int count, long location) throws Exception {
        List<Map<String, Object>> lines = new ArrayList<>();
        for (int index = 0; index < count; index++) {
            JsonNode product = stock.product("purchaseUnitId", id(pack), "parentProductId", id(stock.product()),
                    "defaultContainerTypeId", id(stock.containerType(50)));
            Map<String, Object> line = body("productId", id(product), "productBarcodeId",
                    id(stock.barcode(product, 100)), "amount", 1, "unit", Long.toString(id(pack)), "price", 2,
                    "storeId", id(stock.store()));
            if (location != 0) {
                line.put("locationId", location);
            }
            lines.add(line);
        }
        return lines;
    }

    private long statementsOf(ThrowingCallable request) {
        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.setStatisticsEnabled(true);
        try {
            statistics.clear();
            assertThatCode(request).doesNotThrowAnyException();
            return statistics.getPrepareStatementCount();
        } finally {
            statistics.setStatisticsEnabled(false);
        }
    }

    private long statementsOfPurchase(List<Map<String, Object>> lines, boolean preview) {
        return statementsOf(() -> stock.expect(stock.post(PURCHASES + "?preview=" + preview, body("lines", lines),
                newKey(), stock.user()), 200));
    }

    private void assertNothingPerLine(StatementsFor statements) throws Exception {
        statements.of(1); // the sequences are drawn in blocks: start with some left
        long few = withoutBlocksPerBooking(statements, FEW);
        assertThat(withoutBlocksPerBooking(statements, MANY)).isBetween(few - NEW_BLOCKS, few + NEW_BLOCKS);
    }

    /**
     * Ids come in blocks of 50 (increment of the sequences). A booking takes one id for its transaction and one for its
     * idempotency record whatever its lines, so every 50th booking fetches two more blocks than the others: a cause
     * that has nothing to do with the lines and never hits both of two measurements. A query per line is in both.
     */
    private static long withoutBlocksPerBooking(StatementsFor statements, int lines) throws Exception {
        return Math.min(statements.of(lines), statements.of(lines));
    }

    private interface StatementsFor {

        long of(int lines) throws Exception;
    }

    @Test // Q-NF-1, FM-BK-7
    void purchase_loadsNothingPerLine() throws Exception {
        assertNothingPerLine(count -> statementsOfPurchase(lines(count, 0), false));
        assertThat(statementsOfPurchase(lines(MANY, 0), true)).isEqualTo(statementsOfPurchase(lines(FEW, 0), true));
    }

    @Test // Q-NF-1, D62: whether the proposed units convert is asked once for all lines
    void proposedUnits_areCheckedTogether() throws Exception {
        assertThat(statementsOfPurchase(linesWithoutUnit(MANY), true))
                .isEqualTo(statementsOfPurchase(linesWithoutUnit(FEW), true));
    }

    /** Lines for packages known by their barcodes only, without one. */
    private List<Map<String, Object>> linesWithoutUnit(int count) throws Exception {
        List<Map<String, Object>> lines = lines(count, 0);
        lines.forEach(line -> line.keySet().removeAll(List.of("unit", "productBarcodeId")));
        return lines;
    }

    /** Every line names the unit of its product, a different one each, by its abbreviation. */
    private List<Map<String, Object>> linesWithAbbreviations(int count) throws Exception {
        List<Map<String, Object>> lines = new ArrayList<>();
        for (int index = 0; index < count; index++) {
            JsonNode unit = stock.packageUnit();
            lines.add(body("productId", id(stock.product("stockUnitId", id(unit))), "amount", 1, "unit",
                    unit.get("abbreviation")));
        }
        return lines;
    }

    @Test // Q-NF-1, FM-BK-7, API-C-9
    void unitsByAbbreviation_areReadTogether() throws Exception {
        assertNothingPerLine(count -> statementsOfPurchase(linesWithAbbreviations(count), false));
        assertThat(statementsOfPurchase(linesWithAbbreviations(MANY), true))
                .isEqualTo(statementsOfPurchase(linesWithAbbreviations(FEW), true));
    }

    @Test // Q-NF-1, FM-BK-3
    void reversal_loadsNothingPerLine() throws Exception {
        assertNothingPerLine(count -> {
            long purchase = id(stock.purchaseLines(lines(count, 0)).get("transaction"));
            return statementsOf(() -> stock.expect(stock.reverse(purchase), 200));
        });
    }

    /** The entries of {@link #lines}, to be moved: every other one as a whole, the others in part. */
    private Map<String, Object> transferOf(int count) throws Exception {
        List<Map<String, Object>> moved = new ArrayList<>();
        for (JsonNode entry : stock.purchaseLines(lines(count, 0)).get("entries")) {
            Map<String, Object> line = body("stockEntryId", id(entry), "locationId", id(stock.location()));
            if (moved.size() % 2 == 1) {
                line.putAll(body("amount", 10, "unit", "g"));
            }
            moved.add(line);
        }
        return body("lines", moved);
    }

    private long statementsOfDivision(String path, Map<String, Object> request, boolean preview) {
        return statementsOf(() -> stock.expect(stock.post(path + "?preview=" + preview, request, newKey(),
                stock.user()), 200));
    }

    @Test // Q-NF-1, FM-BK-11
    void transfer_loadsNothingPerLine() throws Exception {
        assertNothingPerLine(count -> statementsOfDivision(DivisionClient.TRANSFERS, transferOf(count), false));
        assertThat(statementsOfDivision(DivisionClient.TRANSFERS, transferOf(MANY), true))
                .isEqualTo(statementsOfDivision(DivisionClient.TRANSFERS, transferOf(FEW), true));
    }

    private Map<String, Object> splitInto(int count) throws Exception {
        JsonNode entry = stock.purchaseLines(lines(1, 0)).at("/entries/0");
        List<Map<String, Object>> parts = new ArrayList<>();
        for (int index = 0; index < count; index++) {
            parts.add(body("amount", 1, "unit", "g", "locationId", id(stock.location()), "container",
                    body("containerTypeId", id(stock.containerType(index)))));
        }
        return body("stockEntryId", id(entry), "parts", parts);
    }

    @Test // Q-NF-1, FM-BK-13
    void split_loadsNothingPerPart() throws Exception {
        assertNothingPerLine(count -> statementsOfDivision(DivisionClient.SPLITS, splitInto(count), false));
        assertThat(statementsOfDivision(DivisionClient.SPLITS, splitInto(MANY), true))
                .isEqualTo(statementsOfDivision(DivisionClient.SPLITS, splitInto(FEW), true));
    }

    @Test // Q-NF-1, FM-U-8: products, second units and conversions of a page are read together
    void list_loadsNothingPerEntry() throws Exception {
        JsonNode location = stock.location();
        for (Map<String, Object> line : lines(MANY + 1, id(location))) {
            stock.purchaseLines(List.of(line));
        }
        String list = ENTRIES + "?locationId=" + id(location) + "&size=";

        assertThat(statementsOfList(list, MANY)).isEqualTo(statementsOfList(list, FEW));
    }

    private long statementsOfList(String list, int size) {
        return statementsOf(() -> {
            JsonNode page = stock.expect(stock.getAs(list + size, stock.user()), 200).get("content");
            assertThat(page).hasSize(size);
            page.forEach(entry -> assertThat(entry.get("stockAmount").has("second")).isTrue());
        });
    }

    /** Corrected and found entries by turns, of different products, barcodes, locations, states and stores. */
    private List<Map<String, Object>> corrections(int count) throws Exception {
        List<Map<String, Object>> lines = new ArrayList<>();
        JsonNode entries = stock.purchaseLines(lines(count, 0)).get("entries");
        for (Map<String, Object> found : lines(count, 0)) {
            JsonNode entry = entries.get(lines.size() / 2);
            lines.add(body("stockEntryId", id(entry), "version", entry.get("version"), "amount", 3, "unit",
                    pack.get("abbreviation"), "dueDate", "2027-01-01"));
            found.put("stateId", id(stock.state()));
            lines.add(found);
        }
        return lines;
    }

    private long statementsOfCorrection(int count, boolean preview) throws Exception {
        long reason = keys.findShipped(ShippedKey.INVENTORY_REASON_FOUND).orElseThrow().id();
        Map<String, Object> correction = body("keyId", reason, "lines", corrections(count));
        return statementsOf(() -> stock.expect(stock.post(CorrectionController.PATH + "?preview=" + preview,
                correction, newKey(), stock.user()), 200));
    }

    @Test // Q-NF-1, FM-BK-16
    void correction_loadsNothingPerLine() throws Exception {
        assertNothingPerLine(count -> statementsOfCorrection(count, false));
        assertThat(statementsOfCorrection(MANY, true)).isEqualTo(statementsOfCorrection(FEW, true));
    }

    @Test // Q-NF-1, FM-BK-18: products, units, states, locations, keys, users and reversals of a page read together
    void journal_loadsNothingPerRow() throws Exception {
        JsonNode location = stock.location();
        for (Map<String, Object> line : lines(MANY + 1, id(location))) {
            StockClient other = new StockClient(mvc, json, units, users);
            JsonNode booked = other.purchaseLines(List.of(line));
            other.expect(other.reverse(id(booked.get("transaction"))), 200);
        }
        String journal = StockClient.TRANSACTIONS + "?locationId=" + id(location) + "&reversed=true&size=";

        assertThat(statementsOfJournal(journal, MANY)).isEqualTo(statementsOfJournal(journal, FEW));
    }

    @Test // Q-NF-1, W21.1: the names of all users are read together
    void journalUsers_loadNothingPerUser() throws Exception {
        long before = statementsOf(() -> stock.expect(stock.getAs(StockClient.TRANSACTIONS + "/users", stock.user()),
                200));
        for (int index = 0; index < 3; index++) {
            StockClient other = new StockClient(mvc, json, units, users);
            other.purchaseLines(lines(1, 0));
        }

        assertThat(statementsOf(() -> stock.expect(stock.getAs(StockClient.TRANSACTIONS + "/users", stock.user()),
                200))).isEqualTo(before);
    }

    private long statementsOfJournal(String journal, int size) {
        return statementsOf(() -> {
            JsonNode page = stock.expect(stock.getAs(journal + size, stock.user()), 200).get("content");
            assertThat(page).hasSize(size);
            page.forEach(row -> assertThat(row.has("userName") && row.has("reversedAt")).isTrue());
        });
    }

    /** Consumes one gram more than all but the last of {@code entriesEach} entries of each product hold. */
    private Map<String, Object> consumptionOf(int count, int entriesEach) throws Exception {
        List<Map<String, Object>> consumed = new ArrayList<>();
        List<Map<String, Object>> bought = new ArrayList<>();
        for (Map<String, Object> line : lines(count, 0)) {
            bought.addAll(Collections.nCopies(entriesEach, line));
            consumed.add(body("productId", line.get("productId"), "productBarcodeId", line.get("productBarcodeId"),
                    "amount", 100 * (entriesEach - 1) + 1, "unit", "g"));
        }
        stock.purchaseLines(bought);
        return body("lines", consumed);
    }

    /** The entries of a purchase: every second one is taken as a whole, the others in part. */
    private Map<String, Object> entriesOf(int count) throws Exception {
        List<Map<String, Object>> taken = new ArrayList<>();
        for (JsonNode entry : stock.purchaseLines(lines(count, 0)).get("entries")) {
            taken.add(taken.size() % 2 == 0 ? body("stockEntryId", id(entry))
                    : body("stockEntryId", id(entry), "amount", 1, "unit", "g"));
        }
        return body("lines", taken);
    }

    private long statementsOfSpoilage(Map<String, Object> request, boolean preview) {
        request.put("keyId", keys.findShipped(ShippedKey.SPOILAGE_REASON_MOULD).orElseThrow().id());
        return statementsOf(() -> stock.expect(stock.post(WithdrawalClient.SPOILAGES + "?preview=" + preview,
                request, newKey(), stock.user()), 200));
    }

    @Test // Q-NF-1, FM-BK-8, FM-BK-9: neither do lines that name their entries
    void withdrawalOfNamedEntries_loadsNothingPerLine() throws Exception {
        assertNothingPerLine(count -> statementsOfConsumption(entriesOf(count), false));
        assertNothingPerLine(count -> statementsOfSpoilage(entriesOf(count), false));
        assertThat(statementsOfConsumption(entriesOf(MANY), true))
                .isEqualTo(statementsOfConsumption(entriesOf(FEW), true));
        assertThat(statementsOfSpoilage(entriesOf(MANY), true)).isEqualTo(statementsOfSpoilage(entriesOf(FEW), true));
    }

    private long statementsOfConsumption(Map<String, Object> request, boolean preview) {
        return statementsOf(() -> stock.expect(stock.post(WithdrawalClient.CONSUMPTIONS + "?preview=" + preview,
                request, newKey(), stock.user()), 200));
    }

    @Test // Q-NF-1, FM-BK-8, FM-S-4: neither per line nor per entry
    void consumption_loadsNothingPerLineOrEntry() throws Exception {
        assertNothingPerLine(count -> statementsOfConsumption(consumptionOf(count, 2), false));
        assertNothingPerLine(entries -> statementsOfConsumption(consumptionOf(2, entries), false));
        long few = statementsOfConsumption(consumptionOf(FEW, 2), true);
        assertThat(statementsOfConsumption(consumptionOf(MANY, 2), true)).isEqualTo(few);
        assertThat(statementsOfConsumption(consumptionOf(FEW, MANY), true)).isEqualTo(few);
    }

    /** Without prices, as somebody who asks for proposals. */
    private List<Map<String, Object>> unpriced(List<Map<String, Object>> lines) {
        lines.forEach(line -> line.remove("price"));
        return lines;
    }

    @Test // Q-NF-1, FM-PR-5: products bought before, each at a store of its own and with a barcode of its own
    void priceProposals_loadNothingPerLine() throws Exception {
        List<Map<String, Object>> few = lines(FEW, 0);
        List<Map<String, Object>> many = lines(MANY, 0);
        stock.purchaseLines(few);
        stock.purchaseLines(many);

        assertThat(statementsOfPurchase(unpriced(many), true)).isEqualTo(statementsOfPurchase(unpriced(few), true));
        assertThat(stock.preview(body("lines", many)).at("/preview/lines"))
                .allSatisfy(line -> assertThat(line.has("priceProposal")).isTrue());
    }

    /** Lines that name different products, units, locations and stores. */
    private List<Map<String, Object>> namedLines(int count) throws Exception {
        List<Map<String, Object>> lines = new ArrayList<>();
        for (int index = 0; index < count; index++) {
            JsonNode unit = stock.packageUnit();
            lines.add(body("productName", stock.product("stockUnitId", id(unit)).get("name"), "amount", 1, "unitName",
                    unit.get("name"), "locationName", stock.location().get("name"), "storeName",
                    stock.store().get("name")));
        }
        return lines;
    }

    @Test // Q-NF-1, API-SCRIPT-2
    void names_areResolvedTogether() throws Exception {
        assertNothingPerLine(count -> statementsOfPurchase(namedLines(count), false));
        assertThat(statementsOfPurchase(namedLines(MANY), true)).isEqualTo(statementsOfPurchase(namedLines(FEW), true));
    }

    /** Products with several priced entries each, one of them used up, all to be counted in kilograms (FM-U-6). */
    private List<JsonNode> restocked(int products, int entriesEach) throws Exception {
        List<JsonNode> restocked = new ArrayList<>();
        for (int index = 0; index < products; index++) {
            JsonNode product = stock.product("purchaseUnitId", id(pack), "minStockAmount", 500, "parentProductId",
                    id(stock.product()));
            for (int entry = 0; entry < entriesEach; entry++) {
                stock.purchase("productId", id(product), "productBarcodeId", id(stock.barcode(product, 100)),
                        "amount", 1, "unit", Long.toString(id(pack)), "price", 2);
            }
            long usedUp = id(stock.entryOf(product, 5, 1));
            stock.expect(stock.post(WithdrawalClient.CONSUMPTIONS, body("lines", List.of(body("stockEntryId",
                    usedUp))), newKey(), stock.user()), 200);
            restocked.add(product);
        }
        return restocked;
    }

    private long statementsOfNewStockUnit(int products, int entriesEach) throws Exception {
        long kilogram = stock.unit(ShippedUnit.KILOGRAM);
        List<Map<String, Object>> changes = restocked(products, entriesEach).stream().map(product -> body("id",
                id(product), "version", product.get("version"), "stockUnitId", kilogram)).toList();
        return statementsOf(() -> stock.patchMaster(StockClient.PRODUCTS, body("products", changes)));
    }

    @Test // Q-NF-1, FM-U-6, FM-P-7: neither per product nor per entry
    void newStockUnit_loadsNothingPerProductOrEntry() throws Exception {
        long few = statementsOfNewStockUnit(FEW, FEW);
        assertThat(statementsOfNewStockUnit(MANY, FEW)).isEqualTo(few);
        assertThat(statementsOfNewStockUnit(FEW, MANY)).isEqualTo(few);
    }

    /** Refused, because the products are kept in packs whose content only their barcodes say. */
    private long statementsOfLostContents(int products) throws Exception {
        List<Map<String, Object>> changes = new ArrayList<>();
        for (int index = 0; index < products; index++) {
            JsonNode product = stock.product("stockUnitId", id(pack));
            stock.purchase("productId", id(product), "productBarcodeId", id(stock.barcode(product, 100 + index)),
                    "amount", 1, "unit", Long.toString(id(pack)), "price", 2);
            changes.add(body("id", id(product), "version", product.get("version"), "purchaseUnitId",
                    stock.unit(ShippedUnit.GRAM)));
        }
        return statementsOf(() -> assertThat(stock.assertProblem(stock.patchJson(StockClient.PRODUCTS,
                body("products", changes), StockClient.MASTER), 422, "PACKAGE_CONTENT_IN_USE").get("errors"))
                .hasSize(products));
    }

    @Test // Q-NF-1, FM-P-4, D68
    void anotherPurchaseUnit_loadsNothingPerProduct() throws Exception {
        assertThat(statementsOfLostContents(MANY)).isEqualTo(statementsOfLostContents(FEW));
    }

    private long statementsOfInitialStock(int lines) throws Exception {
        List<Map<String, Object>> entries = new ArrayList<>();
        for (int index = 0; index < lines; index++) {
            entries.add(body("amount", 1, "unit", "kg", "price", 2, "locationId", id(stock.location()), "storeId",
                    id(stock.store())));
        }
        Map<String, Object> request = body("name", StockClient.unique("Product"), "stockUnitId",
                stock.unit(ShippedUnit.GRAM), "initialStock", entries, "initialStockBooking",
                body("type", "PURCHASE"));
        return statementsOf(() -> stock.expect(stock.post(StockClient.PRODUCTS, request, null,
                stock.userWith(Permission.MASTERDATA_WRITE, Permission.STOCK_BOOK)), 201));
    }

    @Test // Q-NF-1, FM-P-6
    void initialStock_loadsNothingPerLine() throws Exception {
        assertNothingPerLine(this::statementsOfInitialStock);
    }

    private long statementsOfImportedStockUnit(int products, int entriesEach) throws Exception {
        List<String> file = new ArrayList<>(List.of("id,stockUnit"));
        restocked(products, entriesEach).forEach(product -> file.add(id(product) + ",kg"));
        return statementsOf(() -> stock.expect(stock.importProducts(false, file.toArray(String[]::new)), 200));
    }

    @Test // Q-NF-1, FM-U-6, W06.5
    void importedStockUnit_loadsNothingPerProductOrEntry() throws Exception {
        assertThat(statementsOfImportedStockUnit(MANY, FEW)).isEqualTo(statementsOfImportedStockUnit(FEW, MANY));
    }

    /** Entries of one product, each with a place, a store and a container of its own. */
    private Map<String, Object> mergeOf(int count) throws Exception {
        List<Map<String, Object>> bought = new ArrayList<>();
        JsonNode product = stock.product("purchaseUnitId", id(pack));
        for (int index = 0; index < count; index++) {
            bought.add(body("productId", id(product), "amount", 1, "unit", "g", "price", 2, "locationId",
                    id(stock.location()), "storeId", id(stock.store()), "containerTypeId",
                    id(stock.containerType(index)), "productBarcodeId", id(stock.barcode(product, 100))));
        }
        return TransitionClient.merge(stock.purchaseLines(bought).get("entries").valueStream()
                .toArray(JsonNode[]::new));
    }

    @Test // Q-NF-1, FM-BK-14
    void merge_loadsNothingPerEntry() throws Exception {
        assertNothingPerLine(count -> statementsOfDivision(TransitionClient.MERGES, mergeOf(count + 1), false));
        assertThat(statementsOfDivision(TransitionClient.MERGES, mergeOf(MANY), true))
                .isEqualTo(statementsOfDivision(TransitionClient.MERGES, mergeOf(FEW), true));
    }

    /** Every line another product, action, state and place, named or proposed; every second one takes a part. */
    private Map<String, Object> stateChangeOf(int count) throws Exception {
        TransitionClient transitions = new TransitionClient(new DivisionClient(mvc, json, units, users));
        List<Map<String, Object>> changed = new ArrayList<>();
        for (JsonNode entry : stock.purchaseLines(lines(count, 0)).get("entries")) {
            JsonNode transition = transitions.transition(entry.get("product"), "targetLocationId",
                    id(stock.location()));
            changed.add(TransitionClient.line(entry, transition, changed.size() % 2 == 0
                    ? new Object[] {"locationId", id(stock.location())} : new Object[] {"amount", 10, "unit", "g",
                        "resultAmount", body("amount", 9, "unit", "g")}));
        }
        return body("lines", changed);
    }

    @Test // Q-NF-1, FM-BK-15
    void stateChange_loadsNothingPerLine() throws Exception {
        assertNothingPerLine(count -> statementsOfDivision(TransitionClient.STATE_CHANGES, stateChangeOf(count),
                false));
        assertThat(statementsOfDivision(TransitionClient.STATE_CHANGES, stateChangeOf(MANY), true))
                .isEqualTo(statementsOfDivision(TransitionClient.STATE_CHANGES, stateChangeOf(FEW), true));
    }

    @Test // Q-NF-1, FM-BK-3, FM-BK-14: the entries get back stores, places and containers of their own
    void reversalOfAMerge_loadsNothingPerEntry() throws Exception {
        assertNothingPerLine(count -> {
            long merge = id(stock.expect(stock.post(TransitionClient.MERGES, mergeOf(count + 1), newKey(),
                    stock.user()), 200).get("transaction"));
            return statementsOf(() -> stock.expect(stock.reverse(merge), 200));
        });
    }

    /**
     * Q-NF-1, FM-BK-14: a merge empties the store of one entry only, so a store read on its own would be one statement
     * however many entries there are, and no comparison of few with many could show it.
     */
    @Test
    void reversalOfAMerge_readsTheStoresWithTheRows() throws Exception {
        long merge = id(stock.expect(stock.post(TransitionClient.MERGES, mergeOf(FEW), newKey(), stock.user()), 200)
                .get("transaction"));

        statementsOf(() -> stock.expect(stock.reverse(merge), 200));

        assertThat(entityManagerFactory.unwrap(SessionFactory.class).getStatistics()
                .getEntityStatistics(Store.class.getName()).getFetchCount()).isZero();
    }

    /** By turns moved and corrected, both, and changed without a booking; everything named is different. */
    private Map<String, Object> editsOf(int count) throws Exception {
        List<Map<String, Object>> edits = new ArrayList<>();
        for (JsonNode entry : stock.purchaseLines(lines(count, 0)).get("entries")) {
            Map<String, Object> edit = body("stockEntryId", id(entry), "version", entry.get("version"), "note", "n",
                    "containerTypeId", id(stock.containerType(edits.size())), "chillFrom", "2027-01-01");
            if (edits.size() % 2 == 0) {
                edit.put("locationId", id(stock.location()));
            }
            edits.add(edit);
        }
        return body("entries", edits, "correctionKeyId",
                keys.findShipped(ShippedKey.INVENTORY_REASON_COUNT_CORRECTION).orElseThrow().id());
    }

    private long statementsOfEdits(int count, boolean preview) throws Exception {
        Map<String, Object> edits = editsOf(count);
        return statementsOf(() -> stock.expect(stock.patchWithKey(ENTRIES + "?preview=" + preview, edits, newKey(),
                stock.user()), 200));
    }

    @Test // Q-NF-1, W06.6
    void tableOfEntries_loadsNothingPerEntry() throws Exception {
        assertNothingPerLine(count -> statementsOfEdits(count, false));
        assertThat(statementsOfEdits(MANY, true)).isEqualTo(statementsOfEdits(FEW, true));
    }

    private long statementsOfChangedTare(int count) throws Exception {
        JsonNode tin = stock.containerType(100);
        List<Map<String, Object>> lines = lines(count, 0);
        lines.forEach(line -> line.put("containerTypeId", id(tin)));
        stock.purchaseLines(lines);
        Map<String, Object> change = body("name", tin.get("name"), "tareWeight", 200, "active", true, "version", 0,
                "stockEntriesFollow", true);
        return statementsOf(() -> stock.expect(stock.putAs("/api/v1/container-types/" + id(tin), change,
                stock.userWith(Permission.MASTERDATA_WRITE, Permission.STOCK_BOOK)), 200));
    }

    @Test // Q-NF-1, W08.4: entries of different products follow a changed tare in one batch
    void changedTare_loadsNothingPerEntry() throws Exception {
        assertThat(statementsOfChangedTare(MANY)).isEqualTo(statementsOfChangedTare(FEW));
    }
}
