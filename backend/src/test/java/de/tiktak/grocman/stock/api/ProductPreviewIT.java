package de.tiktak.grocman.stock.api;

import static de.tiktak.grocman.stock.api.StockClient.ENTRIES;
import static de.tiktak.grocman.stock.api.StockClient.MASTER;
import static de.tiktak.grocman.stock.api.StockClient.PRODUCTS;
import static de.tiktak.grocman.stock.api.StockClient.body;
import static de.tiktak.grocman.stock.api.StockClient.decimal;
import static de.tiktak.grocman.stock.api.StockClient.id;
import static de.tiktak.grocman.stock.api.StockClient.unique;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.tiktak.grocman.key.domain.BookingKeyService;
import de.tiktak.grocman.key.domain.ShippedKey;
import de.tiktak.grocman.masterdata.domain.ChillMode;
import de.tiktak.grocman.masterdata.domain.DueType;
import de.tiktak.grocman.masterdata.domain.ProductAmounts;
import de.tiktak.grocman.masterdata.domain.ProductBehaviour;
import de.tiktak.grocman.masterdata.domain.ProductDraft;
import de.tiktak.grocman.masterdata.domain.ProductKind;
import de.tiktak.grocman.masterdata.domain.ProductLinks;
import de.tiktak.grocman.masterdata.domain.ProductService;
import de.tiktak.grocman.masterdata.domain.ShelfLife;
import de.tiktak.grocman.masterdata.domain.ShippedUnit;
import de.tiktak.grocman.masterdata.domain.UnitService;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.TestUsers;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.StreamSupport;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** W05.4, FM-P-6, D74: what the creation of a product with its initial stock would do, asked for beforehand. */
@IntegrationTest
class ProductPreviewIT {

    private static final String PREVIEW = PRODUCTS + "/preview";
    private static final int FEW = 1;
    private static final int MANY = 6;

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
    private EntityManager entityManager;
    @Autowired
    private PlatformTransactionManager transactions;
    @Autowired
    private ProductService products;

    private StockClient stock;
    private RequestPostProcessor user;
    private long location;
    private long gram;
    private Map<String, Object> request;

    @BeforeEach
    void setUp() throws Exception {
        stock = new StockClient(mvc, json, units, users);
        user = stock.userWith(Permission.MASTERDATA_READ, Permission.MASTERDATA_WRITE, Permission.STOCK_BOOK);
        location = id(stock.location());
        gram = stock.unit(ShippedUnit.GRAM);
        request = body("name", unique("Product"), "stockUnitId", gram, "defaultLocationId", location);
    }

    private ResultActions send(String path) throws Exception {
        return stock.post(path, request, null, user);
    }

    private JsonNode preview() throws Exception {
        return stock.expect(send(PREVIEW), 200);
    }

    private JsonNode create() throws Exception {
        return stock.expect(send(PRODUCTS), 201);
    }

    private void lines(Object... lines) {
        request.put("initialStock", List.of(lines));
    }

    /** Both refuse the request with the same errors. */
    private void assertRefusedAlike(String... violations) throws Exception {
        stock.assertViolations(send(PREVIEW), violations);
        stock.assertViolations(send(PRODUCTS), violations);
    }

    private static void assertNumber(JsonNode number, String expected) {
        assertThat(decimal(number)).isEqualByComparingTo(expected);
    }

    private static List<String> abbreviations(JsonNode units) {
        List<String> found = new ArrayList<>();
        units.forEach(unit -> found.add(unit.get("abbreviation").asString()));
        return found;
    }

    @Test // W05.4, FM-P-6, D66: due date, "chill from", place, container, tare and price are those the booking gets
    void preview_showsWhatTheCreationBooks() throws Exception {
        long freezer = id(stock.createMaster("/api/v1/locations", "name", unique("Freezer"), "type", "FREEZER",
                "active", true));
        long tin = id(stock.createMaster("/api/v1/container-types", "name", unique("Tin"), "tareWeight", 55,
                "active", true));
        request.putAll(body("defaultDueDays", 10, "dueDaysAfterFreezing", 90, "chillMode", "DAYS_BEFORE_DUE",
                "chillDays", 2, "tareWeight", 80, "defaultContainerTypeId", tin));
        lines(body("amount", 500, "price", 2, "opened", true, "note", "left over"),
                body("amount", 1, "unit", "kg", "locationId", freezer), body("amount", 3, "dueDate", "2030-05-01"));

        JsonNode shown = preview().get("initialStock");
        JsonNode created = create();

        assertThat(shown.at("/key/id").asLong())
                .isEqualTo(keys.findShipped(ShippedKey.INVENTORY_REASON_INITIAL_STOCK).orElseThrow().id());
        assertThat(shown.get("keyRequired").asBoolean()).isTrue();
        JsonNode entries = stock.expect(stock.getAs(ENTRIES + "?sort=id&productId=" + id(created), stock.user()), 200)
                .get("content");
        assertThat(shown.get("lines")).hasSize(3).hasSameSizeAs(entries);
        for (int index = 0; index < entries.size(); index++) {
            JsonNode line = shown.get("lines").get(index);
            JsonNode entry = entries.get(index);
            for (String same : List.of("stockAmount", "dueDate", "chillFrom", "purchasedOn", "location",
                    "containerType", "tareWeight", "opened", "openedOn", "frozenOn", "note", "pricePerUnit")) {
                assertThat(line.get(same)).as(same + " of line " + index).isEqualTo(entry.get(same));
            }
            assertThat(line.get("notFreezable").asBoolean()).isFalse();
        }
        assertNumber(shown.at("/lines/0/price"), "2");
        assertNumber(shown.at("/lines/1/amount"), "1");
        assertThat(shown.at("/lines/1/unit/abbreviation").asString()).isEqualTo("kg");
        assertNumber(shown.at("/lines/1/stockAmount/amount"), "1000");
        assertThat(shown.at("/lines/2/unit/abbreviation").asString()).as("proposed").isEqualTo("g");
    }

    @Test // W05.4, FM-U-4, FM-U-5: the units of the page come from here, with the package of each new barcode
    void units_areThoseOfTheProductOnceCreated() throws Exception {
        JsonNode pack = stock.packageUnit();
        String code = "S-" + UUID.randomUUID();
        request.putAll(body("purchaseUnitId", id(pack), "barcodes", List.of(
                body("barcode", code, "amount", 400, "unitId", gram), body("barcode", "S-" + UUID.randomUUID()))));
        lines(body("barcode", code, "amount", 2));

        JsonNode shown = preview();

        String abbreviation = pack.get("abbreviation").asString();
        assertThat(abbreviations(shown.get("units"))).contains("g", "kg").doesNotContain(abbreviation);
        assertThat(shown.get("barcodes")).hasSize(2);
        assertThat(shown.at("/barcodes/0/barcode").asString()).isEqualTo(code);
        assertThat(abbreviations(shown.at("/barcodes/0/units"))).contains("g", "kg", abbreviation);
        assertThat(abbreviations(shown.at("/barcodes/1/units"))).doesNotContain(abbreviation);
        assertThat(shown.at("/initialStock/lines/0/unit/abbreviation").asString()).isEqualTo(abbreviation);
        assertNumber(shown.at("/initialStock/lines/0/stockAmount/amount"), "800");
        assertNumber(shown.at("/initialStock/lines/0/stockAmount/second/amount"), "2");

        String path = PRODUCTS + "/" + id(create());
        assertThat(shown.get("units")).isEqualTo(stock.master(path + "/units"));
        long barcodeId = StreamSupport.stream(stock.master(path + "/barcodes").get("content").spliterator(), false)
                .filter(barcode -> barcode.get("barcode").asString().equals(code)).findFirst().map(StockClient::id)
                .orElseThrow();
        assertThat(shown.at("/barcodes/0/units"))
                .isEqualTo(stock.master(path + "/units?productBarcodeId=" + barcodeId));
    }

    @Test // W05.4: a page asks before anything of the stock is entered, too
    void withoutStock_onlyTheUnitsAreShown() throws Exception {
        JsonNode shown = preview();

        assertThat(shown.has("initialStock")).isFalse();
        assertThat(shown.get("barcodes")).isEmpty();
        assertThat(abbreviations(shown.get("units"))).contains("g", "kg");
    }

    @Test // W05.4, FM-BK-7, D66: what can still be entered is shown as missing; the creation refuses it
    void missingInput_isShownAsMissing() throws Exception {
        long freezer = id(stock.createMaster("/api/v1/locations", "name", unique("Freezer"), "type", "FREEZER",
                "active", true));
        request.remove("defaultLocationId");
        request.put("freezable", false);
        lines(body("unit", "g"), body("amount", 5, "unit", "g", "locationId", freezer));

        JsonNode shown = preview().get("initialStock");

        JsonNode first = shown.at("/lines/0");
        assertThat(first.has("amount") || first.has("stockAmount") || first.has("location")).isFalse();
        assertThat(shown.at("/lines/1/notFreezable").asBoolean()).isTrue();
        stock.assertViolations(send(PRODUCTS), "initialStock[0].amount:NOT_NULL");
        lines(body("amount", 1, "unit", "g"), body("amount", 5, "unit", "g", "locationId", freezer));
        stock.assertViolations(send(PRODUCTS), "initialStock[0].locationId:REQUIRED",
                "initialStock[1].confirmNotFreezable:NOT_FREEZABLE");
    }

    @Test // W05.4, D62: as for a purchase, a unit is proposed that converts, but never booked without being named
    void purchaseUnitThatDoesNotConvert_theStockUnitIsProposed() throws Exception {
        request.put("purchaseUnitId", id(stock.packageUnit()));
        lines(body("amount", 1));

        JsonNode shown = preview().at("/initialStock/lines/0");

        assertThat(shown.at("/unit/abbreviation").asString()).isEqualTo("g");
        assertNumber(shown.at("/stockAmount/amount"), "1");
        stock.assertViolations(send(PRODUCTS), "initialStock[0].unit:CONVERSION_NOT_FOUND");
        lines(body("amount", 1, "unit", Long.toString(id(shown.get("unit")))));
        assertThat(preview().at("/initialStock/lines/0")).isEqualTo(shown);
        JsonNode entry = stock.expect(stock.getAs(ENTRIES + "?productId=" + id(create()), stock.user()), 200)
                .at("/content/0");
        assertThat(entry.get("stockAmount")).isEqualTo(shown.get("stockAmount"));
    }

    @Test // W05.4, FM-BK-4: a key asked for is shown
    void chosenKey_isShown() throws Exception {
        long found = keys.findShipped(ShippedKey.INVENTORY_REASON_FOUND).orElseThrow().id();
        lines(body("amount", 1));
        request.put("initialStockBooking", body("keyId", found));

        assertThat(preview().at("/initialStock/key/id").asLong()).isEqualTo(found);
    }

    @Test // W05.4, FM-P-6: whatever else the creation refuses, the preview refuses with the same errors
    void refusals_areThoseOfTheCreation() throws Exception {
        request.putAll(body("labelText", "two\nlines", "chillMode", "DAYS_BEFORE_DUE"));
        lines(body("amount", 1, "unit", "nonsense"), body("amount", 1, "purchasedOn", "2999-01-01"));
        request.put("initialStockBooking", body("keyId", Long.MAX_VALUE));
        assertRefusedAlike("labelText:TEXT_NOT_SINGLE_LINE", "chillDays:NOT_NULL", "initialStock[0].unit:UNIT_UNKNOWN",
                "initialStock[1].purchasedOn:DATE_IN_FUTURE", "initialStockBooking.keyId:UNKNOWN_ID");

        request.keySet().removeAll(List.of("labelText", "chillMode", "initialStock"));
        assertRefusedAlike("initialStockBooking:NOT_APPLICABLE");
        request.remove("initialStockBooking");

        String pack = stock.packageUnit().get("abbreviation").asString();
        lines(body("amount", 1, "unit", pack));
        assertRefusedAlike("initialStock[0].unit:CONVERSION_NOT_FOUND");
        lines(body("amount", 0, "unit", "g"));
        assertRefusedAlike("initialStock[0].amount:POSITIVE");
        lines(body("amount", 1));
        request.put("stockTracked", false);
        assertRefusedAlike("initialStock:PRODUCT_NOT_STOCK_TRACKED");
        request.remove("stockTracked");

        create();
        stock.assertProblem(send(PREVIEW), 409, "NAME_NOT_UNIQUE");
    }

    @Test // W05.4, Q-SEC-5: it takes the permissions of the creation
    void permissions_areThoseOfTheCreation() throws Exception {
        stock.expect(stock.post(PREVIEW, request, null, MASTER), 200);
        lines(body("amount", 1));
        stock.assertProblem(stock.post(PREVIEW, request, null, MASTER), 403, "FORBIDDEN");
        stock.assertProblem(stock.post(PREVIEW, request, null, stock.user()), 403, "FORBIDDEN");
    }

    private Map<String, Long> rows() {
        Map<String, Long> rows = new TreeMap<>();
        entityManager.getMetamodel().getEntities().forEach(entity -> rows.put(entity.getName(), entityManager
                .createQuery("select count(e) from " + entity.getName() + " e", Long.class).getSingleResult()));
        return rows;
    }

    @Test // W05.4, D74: nothing is written, whether the preview is accepted or refused, and it stands in nobody's way
    void preview_writesNothing() throws Exception {
        String code = "S-" + UUID.randomUUID();
        request.putAll(body("purchaseUnitId", id(stock.packageUnit()), "barcodes", List.of(body("barcode", code,
                "amount", 400, "unitId", gram))));
        lines(body("barcode", code, "amount", 2, "price", 3));
        request.put("initialStockBooking", body("type", "PURCHASE"));
        Map<String, Long> before = rows();
        assertThat(before).containsKeys("Product", "ProductBarcode", "UnitConversion", "StockEntry",
                "StockTransaction", "ProductPrice").hasSizeGreaterThan(20);

        preview();
        assertThat(rows()).isEqualTo(before);
        Map<String, Object> accepted = new HashMap<>(request);
        lines(body("barcode", code, "amount", new BigDecimal("99999999999")));
        stock.assertViolations(send(PREVIEW), "initialStock[0].amount:CONVERSION_OUT_OF_RANGE");
        assertThat(rows()).isEqualTo(before);

        request = accepted;
        create();
        assertThat(rows().get("StockEntry")).isEqualTo(before.get("StockEntry") + 1);
    }

    @Test // D74: it ends by taking everything back, so it never joins the transaction of another action
    void insideAnotherTransaction_isRefused() {
        TransactionTemplate outer = new TransactionTemplate(transactions);
        outer.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);

        ProductDraft draft = new ProductDraft(unique("Product"), null, ProductKind.FOOD, null, true,
                new ProductLinks(null, null, gram, null, null, null, location, null, null), ProductBehaviour.DEFAULT,
                new ProductAmounts(null, null, null), new ShelfLife(DueType.BEST_BEFORE, false,
                null, null, null, null, ChillMode.NONE, null), null, List.of());

        assertThatThrownBy(() -> outer.execute(_ -> products.preview(draft, List.of(), null, true)))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("takes its transaction back");
        assertThat(products.preview(draft, List.of(), null, true).units()).as("alone").isNotEmpty();
    }

    /** Lines that all take packages of the one new barcode. */
    private long statementsOfPreview(int count) throws Exception {
        String code = "S-" + UUID.randomUUID();
        request.putAll(body("name", unique("Product"), "barcodes", List.of(body("barcode", code, "amount", 100,
                "unitId", gram)), "initialStock", Collections.nCopies(count, body("barcode", code, "amount", 2))));
        Statistics statistics = entityManager.getEntityManagerFactory().unwrap(SessionFactory.class).getStatistics();
        statistics.setStatisticsEnabled(true);
        try {
            statistics.clear();
            preview();
            return statistics.getPrepareStatementCount();
        } finally {
            statistics.setStatisticsEnabled(false);
        }
    }

    @Test // W05.4, Q-NF-1: it is asked at every input, so nothing is loaded per line
    void moreLines_takeNoMoreStatements() throws Exception {
        request.put("purchaseUnitId", id(stock.packageUnit()));
        statementsOfPreview(FEW); // the sequences are drawn in blocks: start with some left
        long few = Math.min(statementsOfPreview(FEW), statementsOfPreview(FEW));

        assertThat(Math.min(statementsOfPreview(MANY), statementsOfPreview(MANY))).isEqualTo(few);
    }
}
