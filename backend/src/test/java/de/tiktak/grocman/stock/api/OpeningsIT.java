package de.tiktak.grocman.stock.api;

import static de.tiktak.grocman.stock.api.DivisionClient.DAY;
import static de.tiktak.grocman.stock.api.DivisionClient.OPENINGS;
import static de.tiktak.grocman.stock.api.DivisionClient.amount;
import static de.tiktak.grocman.stock.api.DivisionClient.at;
import static de.tiktak.grocman.stock.api.DivisionClient.differences;
import static de.tiktak.grocman.stock.api.StockClient.decimal;
import static de.tiktak.grocman.stock.api.StockClient.id;
import static de.tiktak.grocman.stock.api.StockClient.newKey;
import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.masterdata.domain.UnitService;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.TestUsers;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Openings and their preview (FM-BK-10). */
@IntegrationTest
class OpeningsIT {

    @Autowired
    private MockMvc mvc;
    @Autowired
    private JsonMapper json;
    @Autowired
    private UnitService units;
    @Autowired
    private TestUsers users;

    private DivisionClient client;
    private StockClient stock;

    @BeforeEach
    void setUp() {
        client = new DivisionClient(mvc, json, units, users);
        stock = client.stock();
    }

    /** Opens it, after checking that the preview promises the same and that a reversal undoes it. */
    private JsonNode opened(JsonNode entry, Object... more) throws Exception {
        Map<String, Object> request = at("stockEntryId", id(entry));
        request.putAll(StockClient.body(more));
        Map<String, JsonNode> before = client.content(id(entry));
        JsonNode part = client.previewLine(OPENINGS, request).at("/parts/0");
        assertThat(client.content(id(entry))).isEqualTo(before);
        JsonNode booked = client.book(OPENINGS, request);
        JsonNode after = booked.get("entries").get(booked.get("entries").size() - 1);
        for (String property : List.of("dueDate", "opened", "openedOn", "frozenOn", "location", "stockAmount",
                "chillFrom")) {
            assertThat(part.get(property)).as(property).isEqualTo(after.get(property));
        }
        assertThat(part.get("chillFromOld")).isEqualTo(before.get("chillFrom"));
        assertThat(booked.at("/transaction/type").asString()).isEqualTo("OPEN");
        assertThat(after.get("opened").asBoolean()).isTrue();
        assertThat(after.get("openedOn").asString()).isEqualTo(DAY.toString());
        client.assertReversible(booked, id(entry), before);
        return after;
    }

    private static String dueDate(JsonNode entry) {
        return entry.has("dueDate") ? entry.get("dueDate").asString() : "none";
    }

    @Test // FM-BK-10, FM-BK-3: a part splits, the rest stays closed; without rules only the opening is new
    void part_becomesAnEntryOfItsOwn() throws Exception {
        JsonNode entry = client.entry(stock.product(), "dueDate", "2026-06-01");

        JsonNode part = opened(entry, "amount", 0.2, "unit", "kg");

        assertThat(amount(part)).isEqualTo("200");
        assertThat(id(part)).isNotEqualTo(id(entry));
        assertThat(differences(entry, part)).containsExactly("opened", "openedOn", "stockAmount", "value");
        JsonNode whole = opened(entry);
        assertThat(id(whole)).isEqualTo(id(entry));
        assertThat(differences(entry, whole)).containsExactly("opened", "openedOn");
    }

    @Test // FM-BK-10, D35, Q-NF-5: the earlier of the old date and the day of the booking + days
    void dueDate_isTheEarlierOne() throws Exception {
        JsonNode product = stock.product("dueDaysAfterOpen", 5);

        assertThat(dueDate(opened(client.entry(product, "dueDate", "2026-06-01")))).isEqualTo("2026-03-16");
        assertThat(dueDate(opened(client.entry(product, "dueDate", "2026-03-12")))).isEqualTo("2026-03-12");
        assertThat(dueDate(opened(client.entry(product)))).isEqualTo("2026-03-16");
        assertThat(dueDate(opened(client.entry(stock.product("neverExpires", true))))).isEqualTo("none");
        assertThat(dueDate(opened(client.entry(product), "dueDate", "2026-04-01"))).isEqualTo("2026-04-01");
        assertThat(dueDate(opened(client.entry(product, "dueDate", "2026-06-01"), "useDefaults", false)))
                .isEqualTo("2026-06-01");
    }

    @Test // FM-CH-1, FM-BK-10, FM-BK-3: with the date that opening shortens, not with one that stays
    void chillFrom_followsTheShortenedDueDate() throws Exception {
        JsonNode product = stock.product("dueDaysAfterOpen", 5, "chillMode", "DAYS_BEFORE_DUE", "chillDays", 2);

        assertThat(opened(client.entry(product, "dueDate", "2026-06-01")).get("chillFrom").asString())
                .isEqualTo("2026-03-14");
        assertThat(opened(client.entry(product, "dueDate", "2026-03-12", "chillFrom", "2026-02-02"))
                .get("chillFrom").asString()).isEqualTo("2026-02-02");
        assertThat(opened(client.entry(product, "dueDate", "2026-06-01", "chillFrom", "2026-02-02"), "useDefaults",
                false).get("chillFrom").asString()).isEqualTo("2026-02-02");
    }

    @Test // FM-BK-10: to the consume location in the same transaction, unless the request says otherwise
    void moveOnOpen_movesToTheConsumeLocation() throws Exception {
        JsonNode fridge = client.location("COOLING");
        JsonNode product = stock.product("moveOnOpen", true, "consumeLocationId", id(fridge));
        JsonNode entry = client.entry(product);
        long home = entry.at("/location/id").asLong();
        long elsewhere = id(stock.location());

        assertThat(locationOf(opened(entry, "amount", 100, "unit", "g"))).isEqualTo(id(fridge));
        assertThat(locationOf(opened(entry, "move", false))).isEqualTo(home);
        assertThat(locationOf(opened(entry, "useDefaults", false))).isEqualTo(home);
        assertThat(locationOf(opened(entry, "useDefaults", false, "move", true))).isEqualTo(id(fridge));
        assertThat(locationOf(opened(entry, "locationId", elsewhere))).isEqualTo(elsewhere);
        stock.assertViolations(client.refused(OPENINGS, at("stockEntryId", id(entry), "move", false, "locationId",
                elsewhere)), "locationId:INVALID");

        client.deactivateLocation(fridge);
        assertThat(locationOf(opened(entry))).isEqualTo(home); // no longer proposed
        stock.assertViolations(client.refused(OPENINGS, at("stockEntryId", id(entry), "move", true)),
                "locationId:REQUIRED");
        stock.assertViolations(client.refused(OPENINGS, at("stockEntryId", id(entry), "locationId", id(fridge))),
                "locationId:REFERENCE_INACTIVE");
    }

    private static long locationOf(JsonNode entry) {
        return entry.at("/location/id").asLong();
    }

    @Test // FM-BK-10: the product is asked to move but has no consume location; the present one may be inactive
    void withoutConsumeLocation_itStays() throws Exception {
        JsonNode entry = client.entry(stock.product("moveOnOpen", true));
        JsonNode home = stock.master("/api/v1/locations/" + locationOf(entry));

        assertThat(locationOf(opened(entry))).isEqualTo(id(home));
        client.deactivateLocation(home);
        assertThat(locationOf(opened(entry, "locationId", id(home)))).isEqualTo(id(home));
    }

    @Test // FM-BK-10, FM-BK-12: thawed and opened, the earlier limit counts; frozen, the freezer decides
    void moveThroughTheFreezerDoor_appliesTheFreezerRules() throws Exception {
        JsonNode freezer = client.location("FREEZER");
        JsonNode fridge = client.location("COOLING");
        JsonNode thawing = stock.product("moveOnOpen", true, "consumeLocationId", id(fridge), "dueDaysAfterOpen", 3,
                "dueDaysAfterThawing", 5);
        JsonNode thawed = opened(client.entry(thawing, "locationId", id(freezer), "dueDate", "2026-12-01"));
        assertThat(dueDate(thawed)).isEqualTo("2026-03-14");
        assertThat(thawed.has("frozenOn")).isFalse();

        JsonNode freezing = stock.product("moveOnOpen", true, "consumeLocationId", id(freezer), "dueDaysAfterOpen",
                3, "dueDaysAfterFreezing", 60, "freezable", false);
        JsonNode entry = client.entry(freezing);
        stock.assertViolations(client.send(OPENINGS, at("stockEntryId", id(entry))),
                "confirmNotFreezable:NOT_FREEZABLE");
        JsonNode frozen = opened(entry, "confirmNotFreezable", true);
        assertThat(dueDate(frozen)).isEqualTo(DAY.plusDays(60).toString());
        assertThat(frozen.get("frozenOn").asString()).isEqualTo(DAY.toString());

        JsonNode withoutDays = stock.product("moveOnOpen", true, "consumeLocationId", id(freezer),
                "dueDaysAfterOpen", 3);
        assertThat(dueDate(opened(client.entry(withoutDays, "dueDate", "2026-06-01")))).isEqualTo("2026-06-01");
    }

    @Test // FM-BK-10, FM-BK-12: what stays frozen keeps its date, until it is thawed
    void openedInTheFreezer_keepsItsDueDate() throws Exception {
        JsonNode product = stock.product("dueDaysAfterOpen", 3, "dueDaysAfterThawing", 5, "chillMode",
                "DAYS_BEFORE_DUE", "chillDays", 2);
        JsonNode entry = client.entry(product, "locationId", id(client.location("FREEZER")), "dueDate",
                "2026-12-01");

        JsonNode frozen = opened(entry);
        assertThat(dueDate(frozen)).isEqualTo("2026-12-01");
        assertThat(frozen.get("chillFrom").asString()).isEqualTo("2026-11-29");
        assertThat(frozen.get("frozenOn")).isEqualTo(entry.get("frozenOn"));
        assertThat(dueDate(opened(client.entry(product, "locationId", locationOf(entry))))).isEqualTo("none");

        client.book(OPENINGS, at("stockEntryId", id(entry)));
        JsonNode thawed = client.book(DivisionClient.TRANSFERS, DivisionClient.transfer("stockEntryId", id(entry),
                "locationId", id(stock.location()))).at("/entries/0");
        assertThat(dueDate(thawed)).isEqualTo("2026-03-14");
        assertThat(thawed.get("chillFrom").asString()).isEqualTo("2026-03-12");
    }

    @Test // FM-BK-10, FM-S-2: refused, with a code of its own for what is open already
    void openedClosedUnknownAndExceeded_areRefused() throws Exception {
        JsonNode entry = client.entry(stock.product(), "opened", true);
        JsonNode problem = stock.assertProblem(client.refused(OPENINGS, at("stockEntryId", id(entry))), 422,
                "STOCK_ENTRY_OPENED");
        assertThat(problem.get("errors")).hasSize(1);
        assertThat(problem.at("/errors/0/field").asString()).isEqualTo("stockEntryId");
        assertThat(problem.at("/errors/0/code").asString()).isEqualTo("STOCK_ENTRY_OPENED");
        assertThat(problem.at("/errors/0/message").asString()).startsWith("This stock entry has already");
        stock.assertViolations(client.refused(OPENINGS, at("stockEntryId", Long.MAX_VALUE)), "stockEntryId:UNKNOWN_ID");

        JsonNode bought = stock.purchase("productId", id(stock.product()), "amount", 1, "unit", "g");
        long unopened = id(bought.at("/entries/0"));
        JsonNode exceeded = stock.assertProblem(client.refused(OPENINGS, at("stockEntryId", unopened, "amount", 1.0001,
                "unit", "g")), 422, "STOCK_AMOUNT_EXCEEDED");
        assertThat(exceeded.at("/shortages/0/field").asString()).isEqualTo("amount");
        assertThat(decimal(exceeded.at("/shortages/0/available/amount"))).isEqualByComparingTo("1");
        stock.expect(stock.reverse(id(bought.get("transaction"))), 200);
        stock.assertProblem(client.refused(OPENINGS, at("stockEntryId", unopened)), 422, "STOCK_ENTRY_CLOSED");
    }

    @Test // FM-BK-10, API-C-9: a unit that is wrong and an amount that is missing are both named
    void unitWithoutAmount_isNamedTogetherWithWhatIsWrongAboutIt() throws Exception {
        long entry = id(client.entry(stock.product()));

        stock.assertViolations(client.refused(OPENINGS, at("stockEntryId", entry, "unit", "no such unit")),
                "amount:REQUIRED", "unit:UNIT_UNKNOWN");
        stock.assertViolations(client.refused(OPENINGS, at("stockEntryId", entry, "unit", client.inactiveUnit())),
                "amount:REQUIRED", "unit:REFERENCE_INACTIVE");
    }

    @Test // FM-BK-6, FM-BK-3: once, and blocked by what came later
    void repetition_booksOnce() throws Exception {
        JsonNode entry = client.entry(stock.product());
        Map<String, Object> request = at("stockEntryId", id(entry), "amount", 200, "unit", "g");
        String key = newKey();

        JsonNode first = stock.expect(stock.post(OPENINGS, request, key, stock.user()), 200);
        assertThat(stock.expect(stock.post(OPENINGS, request, key, stock.user()), 200)).isEqualTo(first);

        assertThat(amount(stock.entry(id(entry)))).isEqualTo("300");
        client.book(OPENINGS, request);
        stock.assertProblem(stock.reverse(id(first.get("transaction"))), 422, "REVERSAL_BLOCKED");
    }
}
