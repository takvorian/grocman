package de.tiktak.grocman.stock.domain;

import static de.tiktak.grocman.stock.api.StockClient.body;
import static de.tiktak.grocman.stock.api.StockClient.decimal;
import static de.tiktak.grocman.stock.api.StockClient.id;
import static de.tiktak.grocman.stock.api.StockClient.newKey;
import static de.tiktak.grocman.stock.domain.OverviewClient.EXPIRING;
import static de.tiktak.grocman.stock.domain.OverviewClient.LEFTOVERS;
import static de.tiktak.grocman.stock.domain.OverviewClient.SUMMARY;
import static de.tiktak.grocman.stock.domain.OverviewClient.ids;
import static de.tiktak.grocman.stock.domain.OverviewClient.statuses;
import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.masterdata.domain.ShippedUnit;
import de.tiktak.grocman.masterdata.domain.UnitService;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.setting.domain.SettingsService;
import de.tiktak.grocman.setting.persistence.SettingRepository;
import de.tiktak.grocman.stock.api.DivisionClient;
import de.tiktak.grocman.stock.api.StockClient;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.MutableClock;
import de.tiktak.grocman.testsupport.MutableClockConfiguration;
import de.tiktak.grocman.testsupport.TestUsers;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.transaction.PlatformTransactionManager;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The status of stock and what is built on it: expiring stock, leftovers, minimum stock, the counters of the start page
 * (FM-S-3, FM-S-6, FM-CH-2, FM-CH-3, FM-P-2, FM-SET, W02.1). It is 10 March for the household, while it is already the
 * 11th in UTC and in the time zone of the test JVM.
 */
@IntegrationTest
@Import(MutableClockConfiguration.class)
class StockStatusIT {

    private static final String SETTINGS = "/api/v1/settings";
    private static final Instant NOW = Instant.parse("2026-03-11T02:00:00Z");
    private static final LocalDate TODAY = LocalDate.of(2026, 3, 10);

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JsonMapper json;

    @Autowired
    private UnitService units;

    @Autowired
    private TestUsers users;

    @Autowired
    private MutableClock clock;

    @Autowired
    private SettingRepository settingRows;

    @Autowired
    private SettingsService settings;

    @Autowired
    private StockStatusService statusService;

    @Autowired
    private StockLedger ledger;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private StockClient stock;
    private OverviewClient client;

    @BeforeEach
    void setUp() throws Exception {
        clock.advance(Duration.between(clock.instant(), NOW));
        set("general.timeZone", "America/New_York");
        stock = new StockClient(mvc, json, units, users);
        client = new OverviewClient(stock);
    }

    @AfterEach
    void resetSettings() {
        settingRows.deleteAll(settingRows.findAll().stream().filter(row -> row.getOwnerId() == 0L).toList());
        settings.loadAtStart();
    }

    private int set(String key, Object value) throws Exception {
        return mvc.perform(MockMvcRequestBuilders.put(SETTINGS).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(body("settings", List.of(body("key", key, "value", value)))))
                        .with(TestUsers.withPermissions(Permission.SETTINGS_ADMIN)))
                .andReturn().getResponse().getStatus();
    }

    private JsonNode due(JsonNode product, int daysAhead, Object... more) throws Exception {
        List<Object> line = new ArrayList<>(List.of("dueDate", TODAY.plusDays(daysAhead).toString()));
        line.addAll(List.of(more));
        return client.buy(product, 10, line.toArray());
    }

    private List<String> statusesOf(JsonNode product) throws Exception {
        return statuses(client.row(product));
    }

    // --- dates -------------------------------------------------------------------------------------------------

    @ParameterizedTest // FM-S-3, Q-NF-5: by the day of the household and the default lead times, 5 and 2 days
    @CsvSource({"BEST_BEFORE, -1, EXPIRED", "BEST_BEFORE, 0, EXPIRING", "BEST_BEFORE, 5, EXPIRING",
        "BEST_BEFORE, 6, ''", "USE_BY, -1, EXPIRED", "USE_BY, 0, EXPIRING", "USE_BY, 2, EXPIRING", "USE_BY, 3, ''"})
    void dueDate_isComparedWithTheDayOfTheInstallation(String dueType, int daysAhead, String expected)
            throws Exception {
        JsonNode product = client.product("dueType", dueType);
        due(product, daysAhead);

        assertThat(String.join(",", statusesOf(product))).isEqualTo(expected);
        assertThat(client.row(product).at("/entries/0/dueType").asString()).isEqualTo(dueType);
    }

    @Test // FM-SET, FM-S-3, FM-CH-2: the lead times are settings, each for itself, from 0 to 365 days
    void leadTimes_areSettings() throws Exception {
        JsonNode bestBefore = client.product();
        JsonNode useBy = client.product("dueType", "USE_BY");
        JsonNode chilled = client.product();
        due(bestBefore, 10);
        due(useBy, 10);
        client.buy(chilled, 1, "chillFrom", TODAY.plusDays(10).toString());
        assertThat(statusesOf(bestBefore)).isEmpty();

        assertThat(set("stock.bestBeforeLeadDays", 10)).isEqualTo(200);
        assertThat(statusesOf(bestBefore)).containsExactly("EXPIRING");
        assertThat(statusesOf(useBy)).isEmpty();
        assertThat(set("stock.useByLeadDays", 10)).isEqualTo(200);
        assertThat(statusesOf(useBy)).containsExactly("EXPIRING");
        assertThat(statusesOf(chilled)).isEmpty();
        assertThat(set("stock.chillLeadDays", 10)).isEqualTo(200);
        assertThat(statusesOf(chilled)).containsExactly("TO_CHILL");

        assertThat(set("stock.chillLeadDays", -1)).isEqualTo(400);
        assertThat(set("stock.useByLeadDays", 366)).isEqualTo(400);
    }

    @Test // D35: stock without a due date never expires, however far one looks ahead
    void stockWithoutDueDate_neverExpires() throws Exception {
        JsonNode product = client.product("neverExpires", true, "dueType", "USE_BY");
        client.buy(product, 1);

        assertThat(statusesOf(product)).isEmpty();
        assertThat(client.listed(EXPIRING, "days=36500", product)).isEmpty();
    }

    @Test // D35, FM-S-6: a due date already there still counts, and what it means is what the product says now
    void entryWithDueDate_expiresAlthoughTheProductNeverDoes() throws Exception {
        JsonNode product = client.product();
        due(product, -1);
        patch(product, Map.of("neverExpires", true));
        assertThat(statusesOf(product)).containsExactly("EXPIRED");
        assertThat(client.row(product).at("/entries/0/discard").asBoolean()).isFalse();

        patch(stock.master(StockClient.PRODUCTS + "/" + id(product)), Map.of("dueType", "USE_BY"));

        assertThat(statusesOf(product)).containsExactly("EXPIRED");
        assertThat(client.row(product).at("/entries/0/discard").asBoolean()).isTrue();
    }

    @Test // FM-CH-2, FM-CH-3: cooled or frozen the status goes, back in a normal location it returns
    void toChill_followsTheLocation() throws Exception {
        JsonNode product = client.product();
        JsonNode entry = client.buy(product, 1, "chillFrom", TODAY.plusDays(2).toString());
        assertThat(statusesOf(product)).containsExactly("TO_CHILL");

        for (String type : List.of("COOLING", "NORMAL", "FREEZER")) {
            JsonNode location = client.location(type);
            stock.expect(stock.post(DivisionClient.TRANSFERS, body("lines", List.of(body("stockEntryId", id(entry),
                    "locationId", id(location)))), newKey(), stock.user()), 200);
            JsonNode row = client.row(product);
            assertThat(row.at("/entries/0/locationType").asString()).isEqualTo(type);
            assertThat(statuses(row)).as(type).isEqualTo("NORMAL".equals(type) ? List.of("TO_CHILL") : List.of());
            assertThat(row.has("chillFrom")).as("nothing to do once cooled").isEqualTo("NORMAL".equals(type));
        }
    }

    // --- minimum stock -------------------------------------------------------------------------------------------

    @ParameterizedTest // FM-S-3: less than the minimum, in all states; opened stock counts unless the product says no
    @CsvSource({"false, 30, false", "false, 31, true", "true, 20, false", "true, 21, true"})
    void minimum_countsAllStatesAndPerhapsOpenedStock(boolean openedIsMissing, int minimum, boolean below)
            throws Exception {
        JsonNode product = client.product("minStockAmount", minimum, "openedCountsAsMissing", openedIsMissing);
        long fresh = id(client.buy(product, 20));
        new LedgerActions(ledger, entityManager, transactionManager).splitOff(fresh, "5", id(stock.state()));
        client.buy(product, 10, "opened", true);

        JsonNode row = client.row(product);

        assertThat(statuses(row).contains("BELOW_MIN")).isEqualTo(below);
        assertThat(decimal(row.at("/minimumStock/amount"))).isEqualByComparingTo(Integer.toString(minimum));
        assertThat(decimal(row.at("/minimumStock/available"))).isEqualByComparingTo(openedIsMissing ? "20" : "30");
        assertThat(decimal(row.at("/minimumStock/missing"))).isEqualByComparingTo(below ? "1" : "0");
        assertThat(row.at("/minimumStock/incomplete").asBoolean()).isFalse();
        assertThat(statusService.belowMinimum().stream().map(low -> low.product().id()).toList().contains(id(product)))
                .isEqualTo(below);
    }

    @Test // FM-P-2, FM-U-4: stock of child products counts in the unit of the parent; what does not convert is said
    void minimum_countsChildProducts() throws Exception {
        JsonNode parent = client.product("minStockAmount", 1000);
        JsonNode inGrams = client.product("parentProductId", id(parent));
        JsonNode inKilograms = client.product("parentProductId", id(parent), "stockUnitId",
                stock.unit(ShippedUnit.KILOGRAM));
        JsonNode inPieces = client.product("parentProductId", id(parent), "stockUnitId",
                stock.unit(ShippedUnit.PIECE));
        assertThat(statusesOf(parent)).containsExactly("BELOW_MIN", "OUT_OF_STOCK");

        client.buy(inGrams, 499);
        assertThat(statusesOf(parent)).as("there is some of a child").containsExactly("BELOW_MIN");
        stock.purchase("productId", id(inKilograms), "amount", 0.5, "unit", "kg");
        assertThat(decimal(client.row(parent).at("/minimumStock/available"))).isEqualByComparingTo("999");
        client.buy(inGrams, 1);
        assertThat(client.overview("status=BELOW_MIN").get("content")).isEmpty();

        stock.purchase("productId", id(inPieces), "amount", 3, "unit",
                Long.toString(stock.unit(ShippedUnit.PIECE)));
        client.buy(parent, 1);
        JsonNode minimum = client.row(parent).get("minimumStock");
        assertThat(decimal(minimum.get("available"))).isEqualByComparingTo("1001");
        assertThat(minimum.get("incomplete").asBoolean()).isTrue();
    }

    @Test // FM-U-3, FM-P-2: packages of a barcode are converted together, so that three thirds are one
    void minimum_convertsPackagesTogether() throws Exception {
        long packs = id(stock.packageUnit());
        JsonNode parent = client.product("stockUnitId", packs, "minStockAmount", 1);
        JsonNode child = client.product("parentProductId", id(parent), "purchaseUnitId", packs);
        JsonNode barcode = stock.barcode(child, 300);
        for (int index = 0; index < 3; index++) {
            client.buy(child, 100, "productBarcodeId", id(barcode));
        }

        JsonNode minimum = client.overview("status=OPENED").at("/statusCounts/4");

        assertThat(minimum.get("status").asString()).isEqualTo("BELOW_MIN");
        assertThat(minimum.get("count").asLong()).isZero();
    }

    @Test // FM-S-3, FM-P-2, FM-SH-8: stock of several child products is added up exactly and rounded once
    void minimum_addsUpChildrenExactly() throws Exception {
        long packs = id(stock.packageUnit());
        JsonNode parent = client.product("stockUnitId", packs, "minStockAmount", 1);
        for (int index = 0; index < 3; index++) {
            JsonNode child = client.product("parentProductId", id(parent), "purchaseUnitId", packs);
            client.buy(child, 100, "productBarcodeId", id(stock.barcode(child, 300)));
        }

        assertEnough(parent);
    }

    @Test // FM-S-3, FM-P-2, FM-U-3: and so is stock of one child product bought under several barcodes
    void minimum_addsUpBarcodesExactly() throws Exception {
        long packs = id(stock.packageUnit());
        JsonNode parent = client.product("stockUnitId", packs, "minStockAmount", 1);
        JsonNode child = client.product("parentProductId", id(parent), "purchaseUnitId", packs);
        for (int index = 0; index < 3; index++) {
            client.buy(child, 100, "productBarcodeId", id(stock.barcode(child, 300)));
        }

        assertEnough(parent);
    }

    private void assertEnough(JsonNode parent) throws Exception {
        assertThat(client.overview("status=BELOW_MIN").get("content")).isEmpty();
        assertThat(statusService.belowMinimum()).noneMatch(low -> low.product().id() == id(parent));
        client.buyPackages(parent, 1);
        JsonNode minimum = client.row(parent).get("minimumStock");
        assertThat(decimal(minimum.get("available"))).isEqualByComparingTo("2");
        assertThat(decimal(minimum.get("missing"))).isEqualByComparingTo("0");
    }

    @Test // FM-P-2, FM-U-4: an amount that alone would round to nothing converts and counts
    void minimum_countsTinyAmounts() throws Exception {
        long packs = id(stock.packageUnit());
        JsonNode parent = client.product("stockUnitId", packs, "minStockAmount", 2);
        for (int index = 0; index < 5; index++) {
            JsonNode child = client.product("parentProductId", id(parent), "purchaseUnitId", packs);
            client.buy(child, 0.01, "productBarcodeId", id(stock.barcode(child, 1000)));
        }

        JsonNode minimum = client.row(parent).get("minimumStock");

        assertThat(decimal(minimum.get("available"))).as("5 x 0.00001").isEqualByComparingTo("0.0001");
        assertThat(minimum.get("incomplete").asBoolean()).isFalse();
    }

    @ParameterizedTest // FM-S-3, FM-P-2: the product with the minimum decides about opened stock, not its child
    @CsvSource({"true, false, 0", "false, true, 10"})
    void openedStockOfChildren_countsAsTheParentSays(boolean parentIgnoresOpened, boolean childIgnoresOpened,
            String available) throws Exception {
        JsonNode parent = client.product("minStockAmount", 100, "openedCountsAsMissing", parentIgnoresOpened);
        JsonNode child = client.product("parentProductId", id(parent), "openedCountsAsMissing", childIgnoresOpened);
        client.buy(child, 10, "opened", true);

        assertThat(decimal(client.row(parent).at("/minimumStock/available"))).isEqualByComparingTo(available);
    }

    @Test // FM-P-3, FM-P-8: neither below minimum nor out of stock, but what is left of them is shown
    void productsNobodyRestocks_haveNoStatusOfTheirOwn() throws Exception {
        JsonNode inactive = client.product("minStockAmount", 100);
        JsonNode untracked = client.product();
        for (JsonNode product : List.of(inactive, untracked)) {
            due(product, -1);
        }
        patch(inactive, Map.of("active", false));
        patch(untracked, Map.of("stockTracked", false));

        for (JsonNode product : List.of(inactive, untracked)) {
            assertThat(statusesOf(product)).containsExactly("EXPIRED");
            assertThat(client.row(product).has("minimumStock")).isFalse();
        }
        assertThat(client.row(inactive).get("active").asBoolean()).isFalse();
        assertThat(client.row(untracked).get("stockTracked").asBoolean()).isFalse();
        patch(client.product("minStockAmount", 1), Map.of("active", false));
        client.product("stockTracked", false);
        assertThat(OverviewClient.products(client.overview("status=OUT_OF_STOCK&status=BELOW_MIN")))
                .isEmpty();
    }

    @Test // FM-CK-9, FM-S-3, D60: a dish has no minimum stock, whatever number is stored, with and without stock
    void dish_hasNoMinimumStock() throws Exception {
        long before = summary().get("belowMinimum").asLong();
        JsonNode unused = client.product("kind", "DISH", "minStockAmount", 3);
        JsonNode stocked = client.product("kind", "DISH", "minStockAmount", 3);
        client.buy(stocked, 1);

        assertThat(client.overview("status=BELOW_MIN").get("content")).isEmpty();
        assertThat(OverviewClient.counts(client.overview(""))).isEmpty();
        assertThat(statusesOf(stocked)).isEmpty();
        assertThat(client.row(stocked).has("minimumStock")).isFalse();
        assertThat(summary().get("belowMinimum").asLong()).isEqualTo(before);
        assertThat(statusService.belowMinimum()).extracting(low -> low.product().id())
                .doesNotContain(id(unused), id(stocked));
    }

    @Test // FM-P-2, FM-CK-9: a dish that is a child product counts towards the minimum stock of its parent
    void dishAsChild_countsForItsParent() throws Exception {
        JsonNode parent = client.product("minStockAmount", 10);
        client.buy(parent, 1);
        client.buy(client.product("kind", "DISH", "parentProductId", id(parent)), 4);

        assertThat(decimal(client.row(parent).at("/minimumStock/available"))).isEqualByComparingTo("5");
    }

    @Test // FM-CK-9, FM-S-3: only food is out of stock; a dish without stock is shown and counted nowhere (W03.5)
    void dishesWithoutStock_areNotOutOfStock() throws Exception {
        client.product("kind", "DISH");
        JsonNode stocked = client.product("kind", "DISH");
        client.buy(stocked, 1);
        assertThat(OverviewClient.counts(client.overview(""))).isEmpty();
        assertThat(client.overview("status=OUT_OF_STOCK").get("content")).isEmpty();

        JsonNode food = client.product();

        JsonNode outOfStock = client.overview("status=OUT_OF_STOCK");
        assertThat(OverviewClient.products(outOfStock)).containsExactly(id(food));
        assertThat(OverviewClient.counts(outOfStock)).isEqualTo(Map.of("OUT_OF_STOCK", 1L));
        assertThat(OverviewClient.products(client.overview(""))).as("without a status filter only what is in stock")
                .containsExactly(id(stocked));
        assertThat(statusesOf(stocked)).isEmpty();
    }

    @ParameterizedTest // FM-S-3, FM-SH-8, FM-S-6: past its use-by date stock does not count, past best-before it does
    @CsvSource({"USE_BY, -1, 5", "USE_BY, 0, 15", "BEST_BEFORE, -1, 15"})
    void minimum_doesNotCountWhatIsToBeDiscarded(String dueType, int daysAhead, String available) throws Exception {
        long belowBefore = summary().get("belowMinimum").asLong();
        JsonNode product = client.product("minStockAmount", 15, "dueType", dueType);
        due(product, daysAhead);
        client.buy(product, 5);
        boolean below = "5".equals(available);

        JsonNode row = client.row(product);

        assertThat(decimal(row.at("/minimumStock/available"))).isEqualByComparingTo(available);
        assertThat(decimal(row.at("/minimumStock/missing"))).isEqualByComparingTo(below ? "10" : "0");
        assertThat(statuses(row).contains("BELOW_MIN")).isEqualTo(below);
        assertThat(summary().get("belowMinimum").asLong() - belowBefore).isEqualTo(below ? 1 : 0);
        assertThat(statusService.belowMinimum().stream().filter(low -> low.product().id() == id(product))
                .map(low -> low.minimum().missing().intValueExact())).isEqualTo(below ? List.of(10) : List.of());
    }

    @ParameterizedTest // FM-S-3, FM-P-2: for stock of a child product its own due type decides, not that of the parent
    @CsvSource({"USE_BY, BEST_BEFORE, 0", "BEST_BEFORE, USE_BY, 10"})
    void minimum_judgesStockOfChildrenByTheirDueType(String ofChild, String ofParent, String available)
            throws Exception {
        JsonNode parent = client.product("minStockAmount", 10, "dueType", ofParent);
        JsonNode child = client.product("parentProductId", id(parent), "dueType", ofChild);
        due(child, -1);

        JsonNode low = client.overview("status=BELOW_MIN");

        assertThat(OverviewClient.products(low)).isEqualTo("0".equals(available) ? List.of(id(parent)) : List.of());
        client.buy(parent, 1);
        assertThat(decimal(client.row(parent).at("/minimumStock/available")).subtract(BigDecimal.ONE))
                .isEqualByComparingTo(available);
    }

    private void patch(JsonNode product, Map<String, Object> changes) throws Exception {
        Map<String, Object> request = body("id", id(product), "version", product.get("version"));
        request.putAll(changes);
        stock.patchMaster(StockClient.PRODUCTS, body("products", List.of(request)));
    }

    // --- lists and counters --------------------------------------------------------------------------------------

    @Test // FM-S-3, API-STOCK: expired and expiring entries by due date; days replaces both lead times
    void expiring_listsEntriesByDueDate() throws Exception {
        JsonNode bestBefore = client.product("name", StockClient.unique("B"));
        JsonNode useBy = client.product("name", StockClient.unique("A"), "dueType", "USE_BY");
        JsonNode near = due(bestBefore, 4);
        JsonNode sameDayFirstByName = due(useBy, 4);
        JsonNode past = due(bestBefore, -30);
        due(bestBefore, 6);
        JsonNode[] products = {bestBefore, useBy};

        List<JsonNode> bySettings = client.listed(EXPIRING, "", products);
        assertThat(ids(bySettings)).containsExactly(id(past), id(near));
        assertThat(statuses(bySettings.get(0))).containsExactly("EXPIRED");

        List<JsonNode> four = client.listed(EXPIRING, "days=4", products);
        assertThat(ids(four)).containsExactly(id(past), id(sameDayFirstByName), id(near));
        assertThat(statuses(four.get(1))).as("expiring for this answer").containsExactly("EXPIRING");
        assertThat(ids(client.listed(EXPIRING, "days=0", products))).containsExactly(id(past));
        assertThat(ids(client.listed(EXPIRING, "sort=dueDate,desc", products))).containsExactly(id(near), id(past));
        assertThat(statusService.entriesWith(StockStatus.EXPIRED)).extracting(entry -> entry.entry().id())
                .contains(id(past)).doesNotContain(id(near));
    }

    @ParameterizedTest // API-C-5
    @ValueSource(strings = {"-1", "36501", "x"})
    void expiring_refusesOddDays(String days) throws Exception {
        assertThat(stock.assertProblem(stock.getAs(EXPIRING + "?days=" + days, stock.user()), 400,
                "VALIDATION_FAILED").at("/errors/0/field").asString()).isEqualTo("days");
    }

    @Test // FM-S-6: everything in cooled locations; past its use-by date it is to be discarded, never usable
    void leftovers_areTheEntriesInCooledLocations() throws Exception {
        long fridge = id(client.location("COOLING"));
        JsonNode bestBefore = client.product();
        JsonNode useBy = client.product("dueType", "USE_BY");
        JsonNode[] products = {bestBefore, useBy};
        JsonNode never = client.buy(bestBefore, 1, "locationId", fridge, "opened", true);
        JsonNode overdue = due(bestBefore, -2, "locationId", fridge);
        JsonNode spoiled = due(useBy, -1, "locationId", fridge);
        JsonNode lastDay = due(useBy, 0, "locationId", fridge);
        due(useBy, 0);
        due(useBy, 0, "locationId", id(client.location("FREEZER")));

        List<JsonNode> leftovers = client.listed(LEFTOVERS, "", products);

        assertThat(ids(leftovers)).containsExactly(id(overdue), id(spoiled), id(lastDay), id(never));
        assertThat(leftovers).extracting(entry -> entry.get("discard").asBoolean())
                .containsExactly(false, true, false, false);
        assertThat(statuses(leftovers.get(1))).containsExactly("EXPIRED");
        assertThat(statuses(leftovers.get(3))).containsExactly("OPENED");
        assertThat(statusService.leftovers()).filteredOn(entry -> !entry.discard())
                .extracting(entry -> entry.entry().id()).contains(id(overdue), id(lastDay), id(never))
                .doesNotContain(id(spoiled));
    }

    @Test // W02.1: entries, and products below their minimum; the same numbers as the counters of the overview
    void summary_countsWhatTheOverviewCounts() throws Exception {
        JsonNode before = summary();
        for (int index = 0; index < 4; index++) {
            JsonNode product = client.product("minStockAmount", 1000);
            due(product, -1);
            due(product, 1);
        }
        JsonNode product = client.product("minStockAmount", 1000);
        due(product, 1, "chillFrom", TODAY.toString());
        client.buy(product, 1, "chillFrom", TODAY.toString());
        client.buy(product, 1, "chillFrom", TODAY.toString());
        due(product, 1);
        due(product, 1);

        JsonNode after = summary();

        assertThat(List.of("expired", "expiring", "toChill", "belowMinimum")).extracting(name ->
                after.get(name).asLong() - before.get(name).asLong()).containsExactly(4L, 7L, 3L, 5L);
        JsonNode all = stock.expect(stock.getAs(OverviewClient.OVERVIEW + "?size=1", stock.user()), 200);
        assertThat(OverviewClient.counts(all)).containsEntry("EXPIRED", after.get("expired").asLong())
                .containsEntry("EXPIRING", after.get("expiring").asLong())
                .containsEntry("TO_CHILL", after.get("toChill").asLong())
                .containsEntry("BELOW_MIN", after.get("belowMinimum").asLong());
    }

    private JsonNode summary() throws Exception {
        return stock.expect(stock.getAs(SUMMARY, stock.user()), 200);
    }
}
