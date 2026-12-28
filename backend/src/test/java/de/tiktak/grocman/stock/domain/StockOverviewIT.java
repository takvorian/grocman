package de.tiktak.grocman.stock.domain;

import static de.tiktak.grocman.stock.api.StockClient.decimal;
import static de.tiktak.grocman.stock.api.StockClient.id;
import static de.tiktak.grocman.stock.domain.OverviewClient.counts;
import static de.tiktak.grocman.stock.domain.OverviewClient.entries;
import static de.tiktak.grocman.stock.domain.OverviewClient.products;
import static de.tiktak.grocman.stock.domain.OverviewClient.statuses;
import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.masterdata.domain.UnitService;
import de.tiktak.grocman.stock.api.DivisionClient;
import de.tiktak.grocman.stock.api.StockClient;
import de.tiktak.grocman.stock.api.TransitionClient;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.TestUsers;
import jakarta.persistence.EntityManager;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.transaction.PlatformTransactionManager;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The stock overview: rows, filters, counters, sums and pages (FM-S-5, FM-S-7, FM-ST-5, FM-U-8, W03). */
@IntegrationTest
class StockOverviewIT {

    /** Long past and far ahead, whatever day the test runs on. */
    private static final String PAST = "2020-01-01";
    private static final String FAR = "2090-01-01";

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
    private EntityManager entityManager;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private StockClient stock;
    private OverviewClient client;
    private LedgerActions actions;

    @BeforeEach
    void setUp() throws Exception {
        stock = new StockClient(mvc, json, units, users);
        client = new OverviewClient(stock);
        actions = new LedgerActions(ledger, entityManager, transactionManager);
    }

    private static String plain(JsonNode number) {
        return decimal(number).signum() == 0 ? "0" : decimal(number).stripTrailingZeros().toPlainString();
    }

    // --- rows --------------------------------------------------------------------------------------------------

    @Test // FM-ST-5, W03.2: "13 pieces, 3 of them cooked"
    void row_addsUpAllStatesAndShowsEach() throws Exception {
        JsonNode eggs = client.product();
        JsonNode cooked = stock.state();
        long first = id(client.buy(eggs, 6, "dueDate", FAR));
        long second = id(client.buy(eggs, 7));
        actions.splitOff(second, "3", id(cooked));

        JsonNode row = client.overview("").at("/content/0");

        assertThat(plain(row.at("/stockAmount/amount"))).isEqualTo("13");
        assertThat(plain(row.at("/totalAmount/amount"))).isEqualTo("13");
        assertThat(row.get("amountsByState")).hasSize(2);
        assertThat(row.at("/amountsByState/0").has("state")).isFalse();
        assertThat(plain(row.at("/amountsByState/0/stockAmount/amount"))).isEqualTo("10");
        assertThat(row.at("/amountsByState/1/state/name")).isEqualTo(cooked.get("name"));
        assertThat(row.at("/amountsByState/1/state/color")).isEqualTo(cooked.get("color"));
        assertThat(plain(row.at("/amountsByState/1/stockAmount/amount"))).isEqualTo("3");
        assertThat(row.get("entries")).hasSize(3);
        assertThat(row.at("/entries/1/entry/id").asLong()).as("by due date").isEqualTo(first);
        assertThat(row.at("/entries/2/entry")).as("the entry as GET /stock-entries shows it")
                .isEqualTo(stock.entry(second));
        assertThat(row.at("/product/id").asLong()).isEqualTo(id(eggs));
        assertThat(row.at("/productGroup/id")).isEqualTo(eggs.at("/productGroup/id"));
        assertThat(row.get("active").asBoolean()).isTrue();
        assertThat(row.get("stockTracked").asBoolean()).isTrue();
        assertThat(row.has("minimumStock")).isFalse();
    }

    @Test // FM-S-5, W03.2: the same entries one by one, each with its product
    void notGrouped_showsOneEntryPerRow() throws Exception {
        JsonNode one = client.product("name", StockClient.unique("A"));
        JsonNode other = client.product("name", StockClient.unique("B"));
        long late = id(client.buy(one, 5, "dueDate", FAR));
        long early = id(client.buy(one, 6, "dueDate", PAST));
        long third = id(client.buy(other, 7));

        JsonNode overview = client.overview("grouped=false");

        assertThat(entries(overview)).containsExactly(early, late, third);
        assertThat(products(overview)).containsExactly(id(one), id(one), id(other));
        assertThat(overview.get("totalElements").asLong()).isEqualTo(3);
        assertThat(overview.at("/totals/products").asLong()).isEqualTo(2);
        assertThat(overview.at("/totals/entries").asLong()).isEqualTo(3);
        assertThat(plain(overview.at("/content/0/stockAmount/amount"))).isEqualTo("6");
        assertThat(plain(overview.at("/content/0/totalAmount/amount"))).isEqualTo("11");
        assertThat(statuses(overview.at("/content/0"))).containsExactly("EXPIRED");
        assertThat(statuses(overview.at("/content/1"))).isEmpty();
        assertThat(client.overview("grouped=true").get("totalElements").asLong()).isEqualTo(2);
    }

    @Test // FM-U-8, FM-U-3: packages of one barcode stay packages when they are added up; without a conversion, nothing
    void secondAmount_isShownWhereItConverts() throws Exception {
        JsonNode pack = stock.packageUnit();
        JsonNode packed = client.product("name", StockClient.unique("A"), "purchaseUnitId", id(pack));
        JsonNode barcode = stock.barcode(packed, 500);
        client.buy(packed, 500, "productBarcodeId", id(barcode));
        client.buy(packed, 250, "productBarcodeId", id(barcode));
        client.buy(client.product("name", StockClient.unique("B"), "purchaseUnitId", id(pack)), 500);

        JsonNode overview = client.overview("");

        JsonNode row = overview.at("/content/0");
        assertThat(plain(row.at("/stockAmount/second/amount"))).isEqualTo("1.5");
        assertThat(row.at("/stockAmount/second/unit/id").asLong()).isEqualTo(id(pack));
        assertThat(plain(row.at("/amountsByState/0/stockAmount/second/amount"))).isEqualTo("1.5");
        assertThat(plain(row.at("/totalAmount/second/amount"))).isEqualTo("1.5");
        assertThat(overview.at("/content/1/stockAmount").has("second")).isFalse();
    }

    @Test // FM-ST-3, W03.4: actions maintained for the product and the present state of the entry, active ones only
    void stateActions_areThoseOfTheEntry() throws Exception {
        JsonNode product = client.product();
        JsonNode cooked = stock.state();
        long fresh = id(client.buy(product, 10));
        actions.splitOff(fresh, "4", id(cooked));
        JsonNode cook = action("Cook", "COOK", true);
        JsonNode freeze = action("Freeze", "FREEZE", true);
        transition(product, cook, null, cooked);
        transition(product, freeze, cooked, stock.state());
        JsonNode retired = action("Bake", "BAKE", true);
        transition(product, retired, null, cooked);
        stock.putMaster("/api/v1/actions/" + id(retired), StockClient.body("version", retired.get("version"), "name",
                retired.get("name"), "icon", "BAKE", "active", false));

        JsonNode entries = client.overview("sort=dueDate").at("/content/0/entries");

        assertThat(entries.get(0).at("/entry/state/id").asLong()).isEqualTo(id(cooked));
        assertThat(entries.get(0).get("stateActions")).hasSize(1);
        assertThat(entries.get(0).at("/stateActions/0/id").asLong()).isEqualTo(id(freeze));
        assertThat(entries.get(1).get("stateActions")).hasSize(1);
        assertThat(entries.get(1).at("/stateActions/0/name")).isEqualTo(cook.get("name"));
        assertThat(entries.get(1).at("/stateActions/0/icon").asString()).isEqualTo("COOK");
        JsonNode other = client.product();
        client.buy(other, 1);
        assertThat(client.row(other).at("/entries/0/stateActions")).isEmpty();
    }

    @Test // FM-ST-3, D61: an action that leads to an inactive state would be refused, so it is not offered
    void stateActions_leaveOutInactiveTargets() throws Exception {
        TransitionClient transitions = new TransitionClient(new DivisionClient(mvc, json, units, users));
        JsonNode product = client.product();
        JsonNode retired = stock.state();
        JsonNode freeze = action("Freeze", "FREEZE", true);
        JsonNode cook = action("Cook", "COOK", true);
        transition(product, freeze, null, retired);
        transition(product, cook, null, stock.state());
        long entry = id(client.buy(product, 1));
        assertThat(client.row(product).at("/entries/0/stateActions")).hasSize(2);

        transitions.deactivateState(retired);

        assertThat(client.row(product).at("/entries/0/stateActions")).singleElement()
                .satisfies(action -> assertThat(id(action)).isEqualTo(id(cook)));
        stock.assertViolations(stock.post(TransitionClient.STATE_CHANGES, StockClient.body("lines", List.of(
                StockClient.body("stockEntryId", entry, "actionId", id(freeze), "amount", 1, "unit", "g"))),
                StockClient.newKey(), stock.user()), "lines[0].actionId:TARGET_STATE_INACTIVE");
    }

    private JsonNode action(String name, String icon, boolean active) throws Exception {
        return stock.createMaster("/api/v1/actions", "name", StockClient.unique(name), "icon", icon, "active", active);
    }

    private void transition(JsonNode product, JsonNode action, JsonNode from, JsonNode to) throws Exception {
        Map<String, Object> request = StockClient.body("productId", id(product), "actionId", id(action), "toStateId",
                id(to), "dueMode", "KEEP");
        if (from != null) {
            request.put("fromStateId", id(from));
        }
        stock.expect(stock.post("/api/v1/product-transitions", request, null, StockClient.MASTER), 201);
    }

    // --- filters -----------------------------------------------------------------------------------------------

    @Test // FM-S-5, W03.1: every filter alone and together; an entry filter keeps only the entries it matches
    void filters_chooseProductsAndEntries() throws Exception {
        JsonNode cellar = client.location("NORMAL");
        JsonNode fridge = client.location("COOLING");
        JsonNode store = stock.store();
        JsonNode state = stock.state();
        JsonNode product = client.product();
        JsonNode other = client.product();
        long inCellar = id(client.buy(product, 5, "locationId", id(cellar), "storeId", id(store)));
        long inFridge = id(client.buy(product, 7, "locationId", id(fridge)));
        long ofOther = id(client.buy(other, 9, "locationId", id(fridge), "storeId", id(store)));
        actions.splitOff(ofOther, "2", id(state));

        assertThat(entries(client.overview("locationId=" + id(cellar)))).containsExactly(inCellar);
        assertThat(entries(client.overview("locationType=COOLING"))).hasSize(3).contains(inFridge, ofOther);
        assertThat(entries(client.overview("locationType=FREEZER"))).isEmpty();
        assertThat(entries(client.overview("storeId=" + id(store)))).hasSize(3).contains(inCellar, ofOther);
        assertThat(entries(client.overview("storeId=" + id(store) + "&locationType=COOLING&stateId=" + id(state))))
                .hasSize(1).doesNotContain(ofOther);
        assertThat(entries(client.overview("stateId=" + id(state) + "&locationId=" + id(cellar)))).isEmpty();

        JsonNode filtered = client.overview("locationId=" + id(cellar));
        assertThat(plain(filtered.at("/content/0/stockAmount/amount"))).isEqualTo("5");
        assertThat(plain(filtered.at("/content/0/totalAmount/amount"))).as("whatever the filter").isEqualTo("12");
        assertThat(filtered.at("/totals/entries").asLong()).isEqualTo(1);
    }

    @Test // FM-S-5, W03.1: a dialog opened from a notification asks for one product or for one entry
    void oneProductOrOneEntry_isAFilter() throws Exception {
        JsonNode product = client.product();
        long first = id(client.buy(product, 5, "dueDate", PAST));
        long second = id(client.buy(product, 7, "dueDate", FAR));
        JsonNode other = client.product();
        client.buy(other, 9);

        JsonNode ofProduct = client.overview("productId=" + id(product));
        assertThat(products(ofProduct)).containsExactly(id(product));
        assertThat(entries(ofProduct)).containsExactly(first, second);
        JsonNode one = client.overview("stockEntryId=" + second);
        assertThat(entries(one)).containsExactly(second);
        assertThat(plain(one.at("/content/0/stockAmount/amount"))).isEqualTo("7");
        assertThat(plain(one.at("/content/0/totalAmount/amount"))).as("whatever the filter").isEqualTo("12");
        assertThat(one.at("/totals/entries").asLong()).isEqualTo(1);
        assertThat(counts(one)).as("the first entry has expired, not this one").isEmpty();
        assertThat(entries(client.overview("stockEntryId=" + second + "&productId=" + id(other)))).isEmpty();
        assertThat(entries(client.overview("stockEntryId=" + second + "&grouped=false"))).containsExactly(second);

        JsonNode nothingLeft = client.product();
        assertThat(products(client.overview("productId=" + id(nothingLeft)))).isEmpty();
        assertThat(products(client.overview("status=OUT_OF_STOCK&productId=" + id(nothingLeft))))
                .containsExactly(id(nothingLeft));
        actions.consume(second, "7");
        assertThat(entries(client.overview("stockEntryId=" + second))).as("used up").isEmpty();
    }

    @Test // FM-ST-6, FM-S-5, W03.1: without a state, in one of several states, or both; the counters follow
    void states_areAFilterWithAndWithoutState() throws Exception {
        JsonNode product = client.product();
        JsonNode cooked = stock.state();
        JsonNode frozen = stock.state();
        long fresh = id(client.buy(product, 10, "opened", true));
        actions.splitOff(fresh, "2", id(cooked));
        actions.splitOff(fresh, "3", id(frozen));
        client.product();

        assertThat(amounts("withoutState=true")).containsExactly("5");
        assertThat(amounts("stateId=" + id(cooked))).containsExactly("2");
        assertThat(amounts("stateId=" + id(cooked) + "&stateId=" + id(frozen))).containsExactlyInAnyOrder("2", "3");
        assertThat(amounts("withoutState=true&stateId=" + id(frozen))).containsExactlyInAnyOrder("5", "3");
        assertThat(amounts("withoutState=false")).hasSize(3);
        assertThat(amounts("withoutState=false&stateId=" + id(cooked))).containsExactly("2");
        assertThat(counts(client.overview("withoutState=true"))).as("no product without stock")
                .isEqualTo(Map.of("OPENED", 1L));
        assertThat(client.overview("withoutState=true&status=OUT_OF_STOCK").get("content")).isEmpty();
    }

    private List<String> amounts(String parameters) throws Exception {
        return client.overview(parameters + "&grouped=false").get("content").valueStream()
                .map(row -> plain(row.at("/stockAmount/amount"))).toList();
    }

    @Test // W03.3, FM-CK-9: the product and its entries say whether it is a dish
    void rows_nameTheKindOfTheProduct() throws Exception {
        JsonNode dish = client.product("kind", "DISH");
        JsonNode food = client.product();
        client.buy(dish, 1);
        client.buy(food, 1);

        assertThat(client.row(dish).get("kind").asString()).isEqualTo("DISH");
        assertThat(client.row(dish).at("/entries/0/kind").asString()).isEqualTo("DISH");
        assertThat(client.row(food).get("kind").asString()).isEqualTo("FOOD");
    }

    @Test // FM-S-5: the name in part, ignoring case and accents and taken literally; the barcode as a whole
    void search_findsNamesAndBarcodes() throws Exception {
        String mark = StockClient.unique("m").substring(2);
        JsonNode creme = client.product("name", "Crème 100% " + mark);
        JsonNode plain = client.product("name", "Milk 100 " + mark);
        client.buy(creme, 1);
        client.buy(plain, 1);
        JsonNode barcode = stock.barcode(plain, 100);
        String code = barcode.get("barcode").asString();

        assertThat(search("CREME")).containsExactly(id(creme));
        assertThat(search("100%")).as("no wildcard").containsExactly(id(creme));
        assertThat(search(mark)).containsExactly(id(creme), id(plain));
        assertThat(search(code.toLowerCase(Locale.ROOT))).containsExactly(id(plain));
        assertThat(search(code.substring(0, 10))).isEmpty();
        assertThat(search("grocman:p:1/;\u0000")).isEmpty();
    }

    private List<Long> search(String text) throws Exception {
        return products(stock.expect(mvc.perform(MockMvcRequestBuilders
                .get(OverviewClient.OVERVIEW).param("q", text).param("productGroupId", groupId()).with(stock.user())),
                200));
    }

    private String groupId() throws Exception {
        return client.product().at("/productGroup/id").asString();
    }

    @Test // FM-K-4, W03.1: products with at least one of the tags, which every row shows
    void tags_areAFilterAndAreShown() throws Exception {
        long type = id(stock.createMaster("/api/v1/key-types", "name", StockClient.unique("Tags"), "usage", "PRODUCT",
                "required", false, "bookingTypes", List.of()));
        String keys = "/api/v1/key-types/" + type + "/keys";
        JsonNode organic = stock.createMaster(keys, "name", "Organic", "color", "#00AA00", "active", true, "isDefault",
                false);
        JsonNode reserve = stock.createMaster(keys, "name", "Reserve", "color", "#AA0000", "active", true,
                "isDefault", false);
        JsonNode both = client.product("name", StockClient.unique("A"), "keyIds", List.of(id(organic), id(reserve)));
        JsonNode one = client.product("name", StockClient.unique("B"), "keyIds", List.of(id(reserve)));
        client.buy(both, 1);
        client.buy(one, 1);
        client.buy(client.product(), 1);

        JsonNode tagged = client.overview("keyId=" + id(organic) + "&keyId=" + id(reserve));
        assertThat(products(tagged)).containsExactly(id(both), id(one));
        assertThat(tagged.at("/content/0/tags")).hasSize(2);
        assertThat(tagged.at("/content/1/tags/0/name").asString()).isEqualTo("Reserve");
        assertThat(tagged.at("/content/1/tags/0/color").asString()).isEqualTo("#AA0000");
        assertThat(products(client.overview("keyId=" + id(organic)))).containsExactly(id(both));
    }

    @ParameterizedTest // FM-S-5: an unknown id matches nothing, not even products without stock
    @ValueSource(strings = {"productId", "stockEntryId", "locationId", "stateId", "storeId", "keyId"})
    void unknownId_matchesNothing(String parameter) throws Exception {
        client.buy(client.product(), 1);
        client.product();

        JsonNode overview = client.overview(parameter + "=" + Long.MAX_VALUE + "&status=OUT_OF_STOCK&status=OPENED");

        assertThat(overview.get("content")).isEmpty();
        assertThat(overview.at("/totals/products").asLong()).isZero();
        assertThat(plain(overview.at("/totals/value"))).isEqualTo("0");
        assertThat(counts(overview)).isEmpty();
    }

    @ParameterizedTest // API-C-5: never a 500, and the parameter is named
    @CsvSource({"'status=EXPIRED,,OPENED', status", "'status=,', status", "status=expired, status",
        "status=&status=EXPIRED, status", "'keyId=1,,2', keyId", "keyId=x, keyId", "locationType=COLD, locationType",
        "locationId=x, locationId", "grouped=maybe, grouped", "size=501, size",
        "'stateId=1,,2', stateId", "withoutState=maybe, withoutState", "sort=note, sort"})
    void oddValues_areRefusedAtTheirParameter(String parameters, String field) throws Exception {
        JsonNode problem = stock.assertProblem(client.send(parameters), 400, "VALIDATION_FAILED");

        assertThat(problem.get("errors")).isNotEmpty().allSatisfy(error -> {
            assertThat(error.get("field").asString()).startsWith(field);
            assertThat(error.get("message").asString()).isNotBlank();
        });
    }

    @ParameterizedTest // API-C-5: an empty parameter is refused here as everywhere; "any" is the absent one
    @ValueSource(strings = {"q", "status", "keyId", "productId", "stockEntryId", "locationId", "locationType",
        "grouped", "size", "sort"})
    void emptyValues_areRefused(String parameter) throws Exception {
        for (String empty : List.of("=", "= ")) {
            stock.assertViolations(client.send(parameter + empty), parameter + ":INVALID");
        }
    }

    // --- status ------------------------------------------------------------------------------------------------

    @Test // FM-S-3, FM-S-5, W03.1: any of several statuses; counters for the other filters, whatever status is chosen
    void statusFilter_andItsCounters() throws Exception {
        JsonNode cellar = stock.location();
        JsonNode both = client.product("name", StockClient.unique("A"));
        JsonNode low = client.product("name", StockClient.unique("B"), "minStockAmount", 100);
        JsonNode plain = client.product("name", StockClient.unique("C"));
        long expired = id(client.buy(both, 1, "dueDate", PAST, "opened", true, "locationId", id(cellar)));
        long good = id(client.buy(both, 1, "dueDate", FAR));
        long ofLow = id(client.buy(low, 1, "dueDate", FAR));
        long opened = id(client.buy(plain, 1, "opened", true));
        client.buy(plain, 1);
        client.product(); // out of stock
        Map<String, Long> all = Map.of("EXPIRED", 1L, "OPENED", 2L, "BELOW_MIN", 1L, "OUT_OF_STOCK", 1L);

        JsonNode unfiltered = client.overview("");
        assertThat(entries(unfiltered)).hasSize(5).contains(good);
        assertThat(counts(unfiltered)).isEqualTo(all);
        assertThat(unfiltered.get("statusCounts")).as("every status, also with 0").hasSize(6);

        JsonNode several = client.overview("status=EXPIRED&status=BELOW_MIN");
        assertThat(entries(several)).containsExactly(expired, ofLow);
        assertThat(counts(several)).isEqualTo(all);
        assertThat(several.at("/totals/products").asLong()).isEqualTo(2);
        assertThat(statuses(several.at("/content/0"))).containsExactly("EXPIRED", "OPENED");
        assertThat(statuses(several.at("/content/1"))).containsExactly("BELOW_MIN");
        assertThat(entries(client.overview("status=EXPIRED,OPENED&grouped=false"))).containsExactly(expired, opened);

        assertThat(counts(client.overview("status=BELOW_MIN&locationId=" + id(cellar))))
                .isEqualTo(Map.of("EXPIRED", 1L, "OPENED", 1L));
    }

    @Test // W03.5: products without stock only with "out of stock" or "below minimum", grouped or not
    void productsWithoutStock_areShownOnlyOnRequest() throws Exception {
        JsonNode none = client.product("name", StockClient.unique("A"));
        JsonNode missing = client.product("name", StockClient.unique("B"), "minStockAmount", 100);
        JsonNode inStock = client.product("name", StockClient.unique("C"));
        client.buy(inStock, 1);

        assertThat(products(client.overview(""))).containsExactly(id(inStock));
        assertThat(products(client.overview("status=OPENED&status=EXPIRED"))).isEmpty();
        assertThat(products(client.overview("status=OUT_OF_STOCK"))).containsExactly(id(none), id(missing));
        assertThat(products(client.overview("status=OUT_OF_STOCK&locationType=NORMAL"))).isEmpty();
        JsonNode below = client.overview("status=BELOW_MIN&grouped=false");
        assertThat(products(below)).containsExactly(id(missing));
        assertThat(below.at("/totals/products").asLong()).isEqualTo(1);
        assertThat(below.at("/totals/entries").asLong()).isZero();
        JsonNode row = below.at("/content/0");
        assertThat(row.get("entries")).isEmpty();
        assertThat(row.get("amountsByState")).isEmpty();
        assertThat(plain(row.at("/stockAmount/amount"))).isEqualTo("0");
        assertThat(plain(row.get("value"))).isEqualTo("0");
        assertThat(statuses(row)).containsExactly("BELOW_MIN", "OUT_OF_STOCK");
        assertThat(plain(row.at("/minimumStock/missing"))).isEqualTo("100");
    }

    // --- value -------------------------------------------------------------------------------------------------

    @Test // FM-S-7, FM-PR-5: the price of the entry, else the last price of the product, else 0; rounded once
    void value_takesTheLastPriceWhereTheEntryHasNone() throws Exception {
        JsonNode priced = client.product("name", StockClient.unique("A"));
        JsonNode seen = client.product("name", StockClient.unique("B"));
        JsonNode unknown = client.product("name", StockClient.unique("C"));
        client.buy(priced, 3, "price", 1.99);
        client.buy(priced, 2, "price", 0);
        price(seen, "2026-01-01", 9, 1);
        price(seen, "2026-02-01", 1, 3);
        client.buy(seen, 1);
        client.buy(seen, 1);
        client.buy(seen, 1);
        client.buy(unknown, 50);

        JsonNode overview = client.overview("");

        assertThat(plain(overview.at("/content/0/value"))).isEqualTo("1.99");
        assertThat(plain(overview.at("/content/1/value"))).as("three thirds, not 3 x 0.3333").isEqualTo("1");
        assertThat(plain(overview.at("/content/1/entries/0/stockValue"))).isEqualTo("0.3333");
        assertThat(overview.at("/content/1/entries/0/entry").has("value")).as("no price of its own").isFalse();
        assertThat(plain(overview.at("/content/2/value"))).isEqualTo("0");
        assertThat(plain(overview.at("/content/2/entries/0/stockValue"))).isEqualTo("0");
        assertThat(plain(overview.at("/totals/value"))).isEqualTo("2.99");
        assertThat(overview.at("/totals/entries").asInt()).isEqualTo(6);
        assertThat(overview.at("/totals/entriesAtLastPrice").asInt()).as("a price of 0 is a price").isEqualTo(3);
        assertThat(overview.at("/totals/entriesWithoutPrice").asInt()).isEqualTo(1);
        JsonNode one = client.overview("grouped=false&size=1&q=" + unknown.get("name").asString()).get("totals");
        assertThat(one.get("entriesAtLastPrice").asInt()).as("only what the filter leaves").isZero();
        assertThat(one.get("entriesWithoutPrice").asInt()).isEqualTo(1);
    }

    @Test // FM-S-7: a last known price of 0 is known; only a product without any price counts as without one
    void lastPriceOfZero_isAPrice() throws Exception {
        JsonNode free = client.product("name", StockClient.unique("Free"));
        price(free, "2026-01-01", 0, 1);
        client.buy(free, 1);
        client.buy(free, 1);

        JsonNode totals = client.overview("q=" + free.get("name").asString()).get("totals");

        assertThat(plain(totals.get("value"))).isEqualTo("0");
        assertThat(totals.get("entriesAtLastPrice").asInt()).isEqualTo(2);
        assertThat(totals.get("entriesWithoutPrice").asInt()).isZero();
    }

    private void price(JsonNode product, String date, Object packPrice, Object packAmount) throws Exception {
        stock.createMaster(StockClient.PRODUCTS + "/" + id(product) + "/prices", "date", date, "packPrice", packPrice,
                "packAmount", packAmount, "packUnitId", product.at("/stockUnit/id").asLong());
    }

    // --- order and pages -----------------------------------------------------------------------------------------

    @Test // API-C-4, W03.2: by the earliest date, the first location, the sums; without a value last, both ways
    void sorting_comparesTheRows() throws Exception {
        JsonNode fridge = client.location("COOLING");
        JsonNode late = client.product("name", StockClient.unique("A"));
        JsonNode never = client.product("name", StockClient.unique("B"));
        JsonNode early = client.product("name", StockClient.unique("C"));
        client.buy(late, 1, "dueDate", "2091-01-01", "chillFrom", "2080-01-01", "price", 9);
        client.buy(never, 30, "chillFrom", "2070-01-01", "locationId", id(fridge), "price", 1);
        client.buy(early, 1, "dueDate", "2095-01-01", "price", 1);
        client.buy(early, 1, "dueDate", FAR, "chillFrom", "2081-01-01", "price", 1);

        assertThat(sorted("dueDate")).containsExactly(id(early), id(late), id(never));
        assertThat(sorted("dueDate,desc")).containsExactly(id(late), id(early), id(never));
        assertThat(sorted("chillFrom")).as("cooled already: nothing to do").containsExactly(id(late), id(early),
                id(never));
        assertThat(sorted("amount,desc")).containsExactly(id(never), id(early), id(late));
        assertThat(sorted("value")).containsExactly(id(never), id(early), id(late));
        assertThat(sorted("product,desc")).containsExactly(id(early), id(never), id(late));
        assertThat(sorted("id,desc")).containsExactly(id(early), id(never), id(late));
        assertThat(sorted("productGroup")).containsExactly(id(late), id(never), id(early));
        JsonNode row = client.overview("sort=dueDate").at("/content/0");
        assertThat(row.get("dueDate").asString()).isEqualTo(FAR);
        assertThat(row.get("chillFrom").asString()).isEqualTo("2081-01-01");
    }

    @Test // API-C-4: names by comparison key, a product by the first of its locations, products without a group last
    void sorting_byNamesOfLocationsAndGroups() throws Exception {
        String mark = StockClient.unique("x");
        long attic = id(stock.createMaster("/api/v1/locations", "name", "Ärmel " + mark, "type", "NORMAL", "active",
                true));
        long cellar = id(stock.createMaster("/api/v1/locations", "name", "Bunker " + mark, "type", "NORMAL",
                "active", true));
        long shed = id(stock.createMaster("/api/v1/locations", "name", "Carport " + mark, "type", "NORMAL", "active",
                true));
        long bakery = id(stock.createMaster("/api/v1/product-groups", "name", "Backwaren " + mark, "active", true));
        long eggs = id(stock.createMaster("/api/v1/product-groups", "name", "Äpfel " + mark, "active", true));
        JsonNode one = client.product("name", "1 " + mark, "productGroupId", bakery);
        JsonNode two = client.product("name", "2 " + mark, "productGroupId", null);
        JsonNode three = client.product("name", "3 " + mark, "productGroupId", eggs);
        client.buy(one, 1, "locationId", cellar);
        client.buy(two, 1, "locationId", shed);
        client.buy(three, 1, "locationId", shed);
        client.buy(three, 1, "locationId", attic);

        assertThat(searched(mark, "location")).containsExactly(id(three), id(one), id(two));
        assertThat(searched(mark, "location,desc")).containsExactly(id(two), id(one), id(three));
        assertThat(searched(mark, "productGroup")).containsExactly(id(three), id(one), id(two));
        assertThat(searched(mark, "productGroup,desc")).containsExactly(id(one), id(three), id(two));
    }

    private List<Long> searched(String mark, String sort) throws Exception {
        return products(stock.expect(stock.getAs(OverviewClient.OVERVIEW + "?q=" + mark + "&sort=" + sort,
                stock.user()), 200));
    }

    @Test // W03.2, API-C-4: the entries of a product by due date in either form, those that never expire last
    void entriesOfAProduct_areOrderedByDueDate() throws Exception {
        JsonNode product = client.product();
        long never = id(client.buy(product, 1));
        long late = id(client.buy(product, 1, "dueDate", "2091-01-01"));
        long early = id(client.buy(product, 1, "dueDate", FAR));
        long alsoEarly = id(client.buy(product, 1, "dueDate", FAR));

        assertThat(entries(client.overview("grouped=false"))).containsExactly(early, alsoEarly, late, never);
        assertThat(entries(client.overview("grouped=true"))).containsExactly(early, alsoEarly, late, never);
        assertThat(entries(client.overview("grouped=false&sort=product,desc")))
                .containsExactly(early, alsoEarly, late, never);
    }

    private List<Long> sorted(String sort) throws Exception {
        return products(client.overview("sort=" + sort));
    }

    @ParameterizedTest // API-C-4: rows with equal values appear on exactly one page
    @CsvSource({"grouped=true&sort=dueDate, 7", "grouped=false&sort=dueDate, 14",
        "grouped=false&sort=product;desc, 14"})
    void pages_haveNoGapsAndNoDuplicates(String parameters, int total) throws Exception {
        for (int index = 0; index < 7; index++) {
            JsonNode product = client.product();
            client.buy(product, 1, "dueDate", FAR, "price", 1);
            client.buy(product, 1, "dueDate", FAR, "price", 2);
        }
        List<Long> seen = new ArrayList<>();
        int page = 0;
        JsonNode overview;
        do {
            overview = client.overview(parameters.replace(';', ',') + "&size=3&page=" + page++);
            seen.addAll(entries(overview));
            assertThat(overview.get("totalElements").asInt()).isEqualTo(total);
            assertThat(overview.at("/totals/entries").asInt()).as("over all pages").isEqualTo(14);
            assertThat(plain(overview.at("/totals/value"))).as("W03.6: over all pages").isEqualTo("21");
        } while (!overview.get("content").isEmpty());

        assertThat(seen).hasSize(14);
        assertThat(new HashSet<>(seen)).hasSize(14);
    }
}
