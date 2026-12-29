package de.tiktak.grocman.stock.api;

import static de.tiktak.grocman.stock.api.DivisionClient.DAY;
import static de.tiktak.grocman.stock.api.DivisionClient.amount;
import static de.tiktak.grocman.stock.api.DivisionClient.at;
import static de.tiktak.grocman.stock.api.DivisionClient.differences;
import static de.tiktak.grocman.stock.api.StockClient.body;
import static de.tiktak.grocman.stock.api.StockClient.decimal;
import static de.tiktak.grocman.stock.api.StockClient.id;
import static de.tiktak.grocman.stock.api.StockClient.newKey;
import static de.tiktak.grocman.stock.api.TransitionClient.STATE_CHANGES;
import static de.tiktak.grocman.stock.api.TransitionClient.actionOf;
import static de.tiktak.grocman.stock.api.TransitionClient.line;
import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.common.domain.BookingType;
import de.tiktak.grocman.key.domain.BookingKeyService;
import de.tiktak.grocman.key.domain.BookingTypeService;
import de.tiktak.grocman.key.domain.KeyDraft;
import de.tiktak.grocman.masterdata.domain.UnitService;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.TestUsers;
import java.math.BigDecimal;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Actions that give stock another state, and their preview (FM-BK-15, FM-ST-2 to FM-ST-4). */
@IntegrationTest
class StateChangesIT {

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
    private BookingTypeService bookingTypes;

    private DivisionClient client;
    private StockClient stock;
    private TransitionClient transitions;

    @BeforeEach
    void setUp() {
        client = new DivisionClient(mvc, json, units, users);
        stock = client.stock();
        transitions = new TransitionClient(client);
    }

    private static Map<String, Object> request(List<Map<String, Object>> lines, Object... more) {
        Map<String, Object> request = at("lines", lines);
        request.putAll(body(more));
        return request;
    }

    /**
     * Books one line and returns what came out. The preview has promised the same, and the reversal gives the entry
     * back as it was (FM-BK-3).
     */
    private JsonNode result(JsonNode entry, Map<String, Object> request) throws Exception {
        Map<String, JsonNode> before = client.content(id(entry));
        JsonNode line = client.previewLine(STATE_CHANGES, request);
        JsonNode booked = client.book(STATE_CHANGES, request);
        boolean whole = booked.get("entries").size() == 1;
        JsonNode after = booked.at(whole ? "/entries/0" : "/entries/1");
        for (String property : List.of("stockAmount", "value", "location", "dueDate", "chillFrom", "opened",
                "openedOn", "frozenOn", "containerType", "tareWeight")) {
            assertThat(line.get("result").get(property)).as(property).isEqualTo(after.get(property));
        }
        assertThat(line.get("stateTo")).isEqualTo(after.get("state"));
        assertThat(line.at("/result/newEntry").asBoolean()).isEqualTo(!whole);
        assertThat(line.has("rest")).isEqualTo(!whole);
        if (!whole) {
            assertThat(line.at("/rest/stockAmount")).isEqualTo(booked.at("/entries/0/stockAmount"));
        }
        client.assertReversible(booked, id(entry), before);
        return after;
    }

    private JsonNode result(JsonNode entry, JsonNode transition, Object... line) throws Exception {
        return result(entry, request(List.of(line(entry, transition, line))));
    }

    private static String text(JsonNode entry, String property) {
        return entry.has(property) ? entry.get(property).asString() : "none";
    }

    // --- amount and value -------------------------------------------------------------------------------------------

    @Test // FM-BK-15, FM-ST-2, FM-ST-4, D50, FM-BK-3: the whole amount changes the entry itself; it keeps its value
    void wholeEntry_changesItself() throws Exception {
        JsonNode product = stock.product();
        JsonNode transition = transitions.transition(product, "yieldFactor", 1.5);
        JsonNode entry = client.entry(product, "dueDate", "2026-06-01", "opened", true);

        for (Object[] amount : List.of(new Object[0], new Object[] {"amount", 0.5, "unit", "kg"})) {
            JsonNode cooked = result(entry, transition, amount);

            assertThat(id(cooked)).isEqualTo(id(entry));
            assertThat(amount(cooked)).isEqualTo("750");
            assertThat(cooked.at("/state/id")).isEqualTo(transition.at("/toState/id"));
            assertThat(decimal(cooked.get("value"))).isEqualByComparingTo("1.99");
            assertThat(cooked.get("opened").asBoolean()).isFalse(); // the result is a new thing
            assertThat(differences(entry, cooked)).containsExactly("opened", "openedOn", "pricePerUnit", "state",
                    "stockAmount");
        }
    }

    @Test // FM-BK-15, FM-ST-4, FM-BK-1: a part becomes an entry of its own; each row has the amount of its side
    void part_becomesAnEntryInTheNewState() throws Exception {
        JsonNode product = stock.product();
        JsonNode transition = transitions.transition(product, "yieldFactor", 2.5);
        JsonNode entry = client.entry(product, "dueDate", "2026-06-01");

        JsonNode cooked = result(entry, transition, "amount", 0.2, "unit", "kg");
        assertThat(amount(cooked)).isEqualTo("500");
        assertThat(decimal(cooked.get("value"))).isEqualByComparingTo("0.796"); // 200/500 of 1.99
        assertThat(differences(entry, cooked)).containsExactly("pricePerUnit", "state", "value");

        JsonNode booked = client.book(STATE_CHANGES, request(List.of(line(entry, transition, "amount", 0.2, "unit",
                "kg", "resultAmount", body("amount", 0.45, "unit", "kg")))));
        assertThat(booked.at("/transaction/type").asString()).isEqualTo("STATE_CHANGE");
        assertThat(amount(booked.at("/entries/0"))).isEqualTo("300");
        JsonNode raw = booked.at("/transaction/rows/0");
        JsonNode made = booked.at("/transaction/rows/1");
        assertThat(decimal(raw.get("amount"))).isEqualByComparingTo("-200");
        assertThat(decimal(raw.get("enteredAmount"))).isEqualByComparingTo("0.2");
        assertThat(raw.has("stateTo")).isFalse();
        assertThat(made.get("entryCreated").asBoolean()).isTrue();
        assertThat(decimal(made.get("amount"))).isEqualByComparingTo("450");
        assertThat(decimal(made.get("enteredAmount"))).isEqualByComparingTo("0.45");
        assertThat(made.at("/stateTo/id")).isEqualTo(transition.at("/toState/id"));
        assertThat(made.has("stateFrom")).isFalse();
    }

    @Test // FM-BK-15, FM-ST-4, FM-BK-18, FM-BK-3: the value stays, so the rows add up to 0, whole or in part
    void rowValues_ofAStateChangeAndItsReversal_addUpToNothing() throws Exception {
        JsonNode product = stock.product();
        JsonNode transition = transitions.transition(product, "yieldFactor", 1.5);
        JsonNode entry = client.entry(product); // 500 g for 1.99
        for (Object[] amount : List.of(new Object[0], new Object[] {"amount", 200, "unit", "g"})) {
            JsonNode change = client.book(STATE_CHANGES, request(List.of(line(entry, transition, amount))))
                    .get("transaction");
            JsonNode reversal = stock.expect(stock.reverse(id(change)), 200).get("transaction");

            assertThat(decimal(change.at("/rows/0/value"))).isEqualByComparingTo(amount.length == 0 ? "0" : "-0.796");
            assertThat(DivisionClient.valueOfRows(change)).isZero();
            assertThat(DivisionClient.valueOfRows(reversal)).isZero();
        }
    }

    @Test // FM-ST-4, FM-BK-1: the one row of a whole entry keeps what went in as entered, not what came out
    void resultOfAWholeEntry_isTheNewAmountAndNotTheEnteredOne() throws Exception {
        JsonNode product = stock.product();
        JsonNode transition = transitions.transition(product);
        Map<String, Object> result = body("amount", 0.45, "unit", "kg");

        JsonNode rows = client.book(STATE_CHANGES, request(List.of(
                line(client.entry(product), transition, "resultAmount", result),
                line(client.entry(product), transition, "amount", 0.5, "unit", "kg", "resultAmount", result))))
                .at("/transaction/rows");

        assertThat(rows).hasSize(2).allSatisfy(row -> {
            assertThat(decimal(row.get("amountNew"))).isEqualByComparingTo("450");
            assertThat(decimal(row.get("amount"))).isEqualByComparingTo("-50");
        });
        assertThat(rows.at("/0").has("enteredAmount")).isFalse(); // everything there was
        assertThat(decimal(rows.at("/1/enteredAmount"))).isEqualByComparingTo("0.5");
    }

    @Test // FM-ST-4, FM-BK-1: each created row keeps the result in the unit of its own line
    void resultsInDifferentUnits_keepTheUnitOfTheirLine() throws Exception {
        JsonNode product = stock.product();
        JsonNode transition = transitions.transition(product);

        JsonNode rows = client.book(STATE_CHANGES, request(List.of(
                line(client.entry(product), transition, "amount", 100, "unit", "g", "resultAmount",
                        body("amount", 90, "unit", "g")),
                line(client.entry(product), transition, "amount", 200, "unit", "g", "resultAmount",
                        body("amount", 0.18, "unit", "kg"))))).at("/transaction/rows");

        assertThat(rows.valueStream().filter(row -> row.get("entryCreated").asBoolean())
                .map(row -> decimal(row.get("amountNew")).stripTrailingZeros().toPlainString() + " = "
                        + decimal(row.get("enteredAmount")).stripTrailingZeros().toPlainString() + " "
                        + row.at("/enteredUnit/abbreviation").asString()))
                .containsExactly("90 = 90 g", "180 = 0.18 kg");
    }

    @Test // FM-ST-4: what the user weighed counts, in any unit that converts; the value stays that of what went in
    void resultAmount_canBeGiven() throws Exception {
        JsonNode product = stock.product();
        JsonNode transition = transitions.transition(product, "yieldFactor", 2);
        JsonNode entry = client.entry(product);

        JsonNode part = result(entry, transition, "amount", 100, "unit", "g", "resultAmount", body("amount", 0.07,
                "unit", "kg"));
        assertThat(amount(part)).isEqualTo("70");
        assertThat(decimal(part.get("value"))).isEqualByComparingTo("0.398");
        JsonNode whole = result(entry, transition, "resultAmount", body("amount", 333, "unit", "g"));
        assertThat(amount(whole)).isEqualTo("333");
        assertThat(decimal(whole.get("value"))).isEqualByComparingTo("1.99");

        stock.assertViolations(client.refused(STATE_CHANGES, request(List.of(
                line(entry, transition, "resultAmount", body("amount", 1, "unit", "no such unit"), "unit",
                        "no such unit")))), "lines[0].amount:REQUIRED", "lines[0].unit:UNIT_UNKNOWN",
                "lines[0].resultAmount.unit:UNIT_UNKNOWN");
        stock.assertViolations(client.refused(STATE_CHANGES, request(List.of(
                line(entry, transition, "resultAmount", body("amount", 1, "unit", "ml"))))),
                "lines[0].resultAmount.unit:CONVERSION_NOT_FOUND");
        stock.assertViolations(client.refused(STATE_CHANGES, request(List.of(
                line(entry, transition, "resultAmount", body("amount", 0))))),
                "lines[0].resultAmount.amount:POSITIVE", "lines[0].resultAmount.unit:NOT_NULL");
    }

    @Test // FM-ST-4, FM-S-2: a factor can leave nothing, or more than can be stored; the user then says how much it is
    void resultOutOfRange_isRefusedAtItsField() throws Exception {
        JsonNode product = stock.product();
        JsonNode tiny = transitions.transition(product, "yieldFactor", 0.0004);
        JsonNode huge = transitions.transition(product, "yieldFactor", 1_000_000);
        JsonNode entry = client.entry(product, "price", 99_999_999);
        JsonNode other = client.entry(product, "amount", 1_000_000);

        stock.assertViolations(client.refused(STATE_CHANGES, request(List.of(
                line(entry, tiny, "amount", 0.1, "unit", "g"), line(other, huge)))),
                "lines[0].resultAmount:RESULT_AMOUNT_OUT_OF_RANGE", "lines[1].resultAmount:RESULT_AMOUNT_OUT_OF_RANGE");
        assertThat(amount(result(entry, tiny, "amount", 0.125, "unit", "g"))).isEqualTo("0.0001"); // half up
        assertThat(amount(result(entry, tiny, "amount", 0.1, "unit", "g", "resultAmount",
                body("amount", 0.1, "unit", "g")))).isEqualTo("0.1");
    }

    @Test // D50: a price per stock unit has 14 digits before the point; many entries can cost more
    void priceOutOfRange_isRefusedAtTheResult() throws Exception {
        JsonNode product = stock.product();
        JsonNode transition = transitions.transition(product);
        JsonNode bought = stock.purchaseLines(Collections.nCopies(101, body("productId",
                id(product), "amount", 1, "unit", "g", "price", 99_999_999.9999))).get("entries");
        JsonNode[] first = bought.valueStream().limit(100).toArray(JsonNode[]::new);
        JsonNode most = client.book(TransitionClient.MERGES, TransitionClient.merge(first)).at("/entries/0");
        Map<String, Object> tiny = body("amount", new BigDecimal("0.0001"), "unit", "g");
        assertThat(amount(result(most, transition, "resultAmount", tiny))).isEqualTo("0.0001");

        JsonNode all = client.book(TransitionClient.MERGES, TransitionClient.merge(stock.entry(id(most)),
                bought.get(100))).at("/entries/0");
        stock.assertViolations(client.refused(STATE_CHANGES, request(List.of(
                line(all, transition, "resultAmount", tiny)))),
                "lines[0].resultAmount:PRICE_OUT_OF_RANGE");
    }

    // --- due date ---------------------------------------------------------------------------------------------------

    @Test // FM-ST-1, FM-ST-4, Q-NF-5, FM-CH-1: kept, replaced or the earlier; the days count from the booking
    void dueDate_followsTheMode() throws Exception {
        JsonNode product = stock.product("chillMode", "DAYS_BEFORE_DUE", "chillDays", 2);
        JsonNode keep = transitions.transition(product);
        JsonNode replace = transitions.transition(product, "dueMode", "REPLACE", "dueDays", 14);
        JsonNode earliest = transitions.transition(product, "dueMode", "EARLIEST", "dueDays", 14);
        JsonNode early = client.entry(product, "dueDate", "2026-03-15", "chillFrom", "2026-01-01");
        JsonNode late = client.entry(product, "dueDate", "2026-06-01");
        JsonNode without = client.entry(product);
        String limit = DAY.plusDays(14).toString();

        assertThat(text(result(early, keep), "dueDate")).isEqualTo("2026-03-15");
        assertThat(text(result(early, keep), "chillFrom")).isEqualTo("2026-01-01");
        assertThat(text(result(without, keep), "dueDate")).isEqualTo("none");
        assertThat(text(result(early, replace), "dueDate")).isEqualTo(limit);
        assertThat(text(result(early, replace), "chillFrom")).isEqualTo(DAY.plusDays(12).toString());
        assertThat(text(result(early, earliest), "dueDate")).isEqualTo("2026-03-15");
        assertThat(text(result(late, earliest), "dueDate")).isEqualTo(limit);
        assertThat(text(result(without, earliest), "dueDate")).isEqualTo(limit);

        assertThat(text(result(late, replace, "dueDate", "2026-04-04"), "dueDate")).isEqualTo("2026-04-04");
        assertThat(text(result(late, request(List.of(line(late, replace)), "useDefaults", false)), "dueDate"))
                .isEqualTo("2026-06-01");
    }

    @Test // FM-BK-15, FM-ST-4, FM-CH-1, D61: the day of the user's own, or none, whatever the due date does to it
    void chillFrom_canBeGivenOrLeftEmpty() throws Exception {
        JsonNode product = stock.product("chillMode", "DAYS_BEFORE_DUE", "chillDays", 2);
        JsonNode transition = transitions.transition(product, "dueMode", "REPLACE", "dueDays", 5);

        assertThat(text(result(client.entry(product), transition), "chillFrom"))
                .isEqualTo(DAY.plusDays(3).toString());
        assertThat(text(result(client.entry(product), transition, "chillFrom", "2026-03-30"), "chillFrom"))
                .isEqualTo("2026-03-30");
        assertThat(text(result(client.entry(product), transition, "amount", 100, "unit", "g", "leaveEmpty",
                List.of("CHILL_FROM")), "chillFrom")).isEqualTo("none");
        stock.assertViolations(client.refused(STATE_CHANGES, request(List.of(line(client.entry(product), transition,
                "leaveEmpty", List.of("DUE_DATE"))))), "lines[0].leaveEmpty[0]:NOT_APPLICABLE");
    }

    @Test // FM-ST-1, D35: what never expires may well expire in another state, but not by an action that keeps the date
    void productThatNeverExpires_expiresByItsTransition() throws Exception {
        JsonNode product = stock.product("neverExpires", true);
        JsonNode soak = transitions.transition(product, "dueMode", "REPLACE", "dueDays", 2);
        JsonNode grind = transitions.transition(product);
        JsonNode entry = client.entry(product);

        assertThat(text(result(entry, soak), "dueDate")).isEqualTo(DAY.plusDays(2).toString());
        assertThat(text(result(entry, soak, "dueDate", "2026-03-20"), "dueDate")).isEqualTo("2026-03-20");
        stock.assertViolations(client.refused(STATE_CHANGES, request(List.of(
                line(entry, grind, "dueDate", "2026-03-20")))), "lines[0].dueDate:NEVER_EXPIRES");
        JsonNode soaked = transitions.changed(entry, soak);
        JsonNode grindSoaked = transitions.transition(product, "fromStateId", soak.at("/toState/id"));
        assertThat(text(result(soaked, grindSoaked, "dueDate", soaked.get("dueDate")), "dueDate"))
                .isEqualTo(text(soaked, "dueDate"));
    }

    // --- location ---------------------------------------------------------------------------------------------------

    @Test // FM-ST-1, FM-BK-15: the target of the transition is a proposal; an inactive one is none
    void location_isThatOfTheTransitionUnlessGiven() throws Exception {
        JsonNode product = stock.product();
        JsonNode fridge = client.location("COOLING");
        JsonNode transition = transitions.transition(product, "targetLocationId", id(fridge));
        JsonNode entry = client.entry(product);
        long elsewhere = id(stock.location());

        assertThat(result(entry, transition).at("/location/id").asLong()).isEqualTo(id(fridge));
        assertThat(result(entry, transition, "locationId", elsewhere).at("/location/id").asLong())
                .isEqualTo(elsewhere);
        assertThat(result(entry, transition, "locationId", entry.at("/location/id")).get("location"))
                .isEqualTo(entry.get("location"));
        assertThat(result(entry, request(List.of(line(entry, transition)), "useDefaults", false)).get("location"))
                .isEqualTo(entry.get("location"));

        client.deactivateLocation(fridge);
        assertThat(result(entry, transition).get("location")).isEqualTo(entry.get("location"));
        stock.assertViolations(client.refused(STATE_CHANGES, request(List.of(
                line(entry, transition, "locationId", id(fridge))))), "lines[0].locationId:REFERENCE_INACTIVE");
    }

    @Test // FM-BK-12, FM-ST-4: the days of the transition win; those of the product count where it says nothing
    void freezer_followsTheTransitionThenTheProduct() throws Exception {
        JsonNode product = stock.product("dueDaysAfterFreezing", 90, "dueDaysAfterThawing", 5);
        JsonNode freezer = client.location("FREEZER");
        long shelf = id(stock.location());
        JsonNode entry = client.entry(product, "dueDate", "2026-06-01");
        JsonNode freeze = transitions.transition(product, "dueMode", "REPLACE", "dueDays", 30, "targetLocationId",
                id(freezer));
        JsonNode freezeAndKeep = transitions.transition(product, "targetLocationId", id(freezer));
        JsonNode cook = transitions.transition(product, "dueMode", "REPLACE", "dueDays", 3);

        JsonNode frozen = result(entry, freeze);
        assertThat(text(frozen, "dueDate")).isEqualTo(DAY.plusDays(30).toString());
        assertThat(text(frozen, "frozenOn")).isEqualTo(DAY.toString());
        assertThat(text(result(entry, freezeAndKeep), "dueDate")).isEqualTo(DAY.plusDays(90).toString());
        assertThat(text(result(entry, cook, "locationId", id(freezer)), "dueDate"))
                .isEqualTo(DAY.plusDays(90).toString()); // cooked for three days, then frozen by the user

        JsonNode stored = client.entry(product, "locationId", id(freezer), "dueDate", "2026-06-01");
        JsonNode thawed = result(stored, cook, "locationId", shelf);
        assertThat(text(thawed, "dueDate")).isEqualTo(DAY.plusDays(3).toString());
        assertThat(text(thawed, "frozenOn")).isEqualTo("none");
        assertThat(text(result(stored, transitions.transition(product), "locationId", shelf), "dueDate"))
                .isEqualTo(DAY.plusDays(5).toString());
        assertThat(result(stored, cook).get("frozenOn")).isEqualTo(stored.get("frozenOn"));
    }

    @Test // FM-BK-12: the preview warns, the booking wants the confirmation
    void notFreezable_needsAConfirmation() throws Exception {
        JsonNode product = stock.product("freezable", false);
        JsonNode transition = transitions.transition(product, "targetLocationId", id(client.location("FREEZER")));
        JsonNode entry = client.entry(product);
        Map<String, Object> request = request(List.of(line(entry, transition)));

        JsonNode shown = client.previewLine(STATE_CHANGES, request).get("result");
        assertThat(shown.get("notFreezable").asBoolean()).isTrue();
        assertThat(shown.get("freezing").asBoolean()).isTrue();
        stock.assertViolations(client.send(STATE_CHANGES, request), "lines[0].confirmNotFreezable:NOT_FREEZABLE");
        result(entry, transition, "confirmNotFreezable", true);
    }

    // --- refusals ---------------------------------------------------------------------------------------------------

    @Test // FM-ST-3: only what the product has for the state the entry is in now; the next step starts there
    void onlyTransitionsFromThePresentState_arePossible() throws Exception {
        JsonNode product = stock.product();
        JsonNode cook = transitions.transition(product);
        JsonNode ofAnother = transitions.transition(stock.product());
        JsonNode fry = transitions.transition(product, "fromStateId", cook.at("/toState/id"));
        JsonNode entry = client.entry(product);
        JsonNode other = client.entry(product);

        JsonNode problem = stock.assertProblem(client.refused(STATE_CHANGES, request(List.of(
                line(entry, fry, "locationId", Long.MAX_VALUE), line(other, ofAnother),
                body("stockEntryId", id(client.entry(product)), "actionId", Long.MAX_VALUE)))), 422,
                "STATE_CHANGE_NOT_POSSIBLE");
        assertThat(problem.get("errors")).hasSize(3);
        for (int index = 0; index < 3; index++) {
            assertThat(problem.get("errors").get(index).get("field").asString()).isEqualTo("lines[" + index
                    + "].actionId");
        }
        assertThat(problem.at("/errors/0/message").asString()).contains(product.get("name").asString());

        JsonNode cooked = transitions.changed(entry, cook);
        assertThat(result(cooked, fry).at("/state/id")).isEqualTo(fry.at("/toState/id"));
        stock.assertProblem(client.refused(STATE_CHANGES, request(List.of(line(cooked, cook)))), 422,
                "STATE_CHANGE_NOT_POSSIBLE");
    }

    @Test // FM-BK-15, D61, D72, API-C-6: an outdated version comes before a transition that does not exist
    void changedEntry_isNamedByItsVersion() throws Exception {
        JsonNode product = stock.product();
        JsonNode transition = transitions.transition(product);
        JsonNode entry = client.entry(product);
        Map<String, Object> seen = line(entry, transition, "version", entry.get("version"), "amount", 100, "unit",
                "g");
        client.book(STATE_CHANGES, request(List.of(seen)));

        seen.put("actionId", Long.MAX_VALUE);
        JsonNode problem = stock.assertProblem(client.refused(STATE_CHANGES, request(List.of(
                line(client.entry(product), transition, "locationId", Long.MAX_VALUE), seen), "keyId",
                Long.MAX_VALUE)), 409, "CONCURRENT_MODIFICATION");
        assertThat(problem.get("errors")).hasSize(1);
        assertThat(problem.at("/errors/0/field").asString()).isEqualTo("lines[1].version");

        client.book(STATE_CHANGES, request(List.of(line(entry, transition, "amount", 100, "unit", "g"))));
        assertThat(amount(stock.entry(id(entry)))).isEqualTo("300");
    }

    @Test // FM-ST-3: one action does something else to each product
    void sameActionOnTwoProducts_followsTheTransitionOfEach() throws Exception {
        long action = id(transitions.action());
        JsonNode eggs = stock.product();
        JsonNode rice = stock.product();
        JsonNode ofEggs = transitions.transition(eggs, "actionId", action, "yieldFactor", 2);
        JsonNode ofRice = transitions.transition(rice, "actionId", action, "yieldFactor", 3);

        JsonNode entries = client.book(STATE_CHANGES, request(List.of(line(client.entry(eggs), ofEggs),
                line(client.entry(rice), ofRice)))).get("entries");

        assertThat(amount(entries.get(0))).isEqualTo("1000");
        assertThat(entries.at("/0/state/id")).isEqualTo(ofEggs.at("/toState/id"));
        assertThat(amount(entries.get(1))).isEqualTo("1500");
        assertThat(entries.at("/1/state/id")).isEqualTo(ofRice.at("/toState/id"));
    }

    @Test // FM-ST-1, FM-ST-3: an action or a state that is no longer used gets no new stock
    void inactiveActionOrState_isRefused() throws Exception {
        JsonNode product = stock.product();
        JsonNode action = transitions.action();
        JsonNode state = stock.state();
        JsonNode byAction = transitions.transition(product, "actionId", id(action));
        JsonNode toState = transitions.transition(product, "toStateId", id(state));
        transitions.deactivateAction(action);
        transitions.deactivateState(state);

        stock.assertViolations(client.refused(STATE_CHANGES, request(List.of(line(client.entry(product), byAction),
                line(client.entry(product), toState)))), "lines[0].actionId:REFERENCE_INACTIVE",
                "lines[1].actionId:TARGET_STATE_INACTIVE");
    }

    @Test // FM-BK-15, FM-BK-1: all lines or none, every violated rule at its line
    void violations_areNamedPerLine() throws Exception {
        JsonNode product = stock.product();
        JsonNode transition = transitions.transition(product);
        JsonNode good = client.entry(product);
        JsonNode other = client.entry(product);

        stock.assertViolations(client.refused(STATE_CHANGES, request(List.of(
                line(good, transition), line(good, transition),
                body("stockEntryId", Long.MAX_VALUE, "actionId", actionOf(transition)),
                line(other, transition, "amount", 1, "unit", "ml", "locationId", Long.MAX_VALUE)), "keyId",
                Long.MAX_VALUE)), "keyId:UNKNOWN_ID", "lines[1].stockEntryId:DUPLICATE",
                "lines[2].stockEntryId:UNKNOWN_ID", "lines[3].unit:CONVERSION_NOT_FOUND",
                "lines[3].locationId:UNKNOWN_ID");
        stock.assertViolations(client.refused(STATE_CHANGES, request(List.of())), "lines:NOT_EMPTY");
        stock.assertViolations(client.refused(STATE_CHANGES, request(List.of(body()))),
                "lines[0].stockEntryId:NOT_NULL", "lines[0].actionId:NOT_NULL");
        assertThat(stock.entry(id(good))).isEqualTo(good);
    }

    @Test // FM-S-2, FM-BK-8: not more than there is; a used-up entry is named before anything else
    void amountAboveTheEntryAndClosedEntries_areRefused() throws Exception {
        JsonNode product = stock.product();
        JsonNode transition = transitions.transition(product);
        JsonNode entry = client.entry(product);

        JsonNode exceeded = stock.assertProblem(client.refused(STATE_CHANGES, request(List.of(
                line(entry, transition, "amount", 500.0001, "unit", "g")))), 422, "STOCK_AMOUNT_EXCEEDED");
        assertThat(exceeded.at("/shortages/0/field").asString()).isEqualTo("lines[0].amount");

        JsonNode bought = stock.purchase("productId", id(product), "amount", 1, "unit", "g");
        stock.expect(stock.reverse(id(bought.get("transaction"))), 200);
        JsonNode closed = stock.assertProblem(client.refused(STATE_CHANGES, request(List.of(
                body("stockEntryId", id(entry), "actionId", Long.MAX_VALUE),
                line(bought.at("/entries/0"), transition)))), 422, "STOCK_ENTRY_CLOSED");
        assertThat(closed.get("errors")).hasSize(1);
        assertThat(closed.at("/errors/0/field").asString()).isEqualTo("lines[1].stockEntryId");
    }

    // --- what every booking has in common ---------------------------------------------------------------------------

    @Test // W20.4, D50, D61, FM-ST-4: what one unit costs before and after; no price is said, not hidden
    void preview_showsPriceAndValueOfResultAndRest() throws Exception {
        JsonNode product = stock.product();
        JsonNode transition = transitions.transition(product, "yieldFactor", 2);
        JsonNode bought = stock.entryOf(product, 500, 5);
        JsonNode unpriced = stock.entryOf(product, 500, null);

        JsonNode lines = stock.expect(client.sendPreview(STATE_CHANGES, request(List.of(
                line(bought, transition, "amount", 100, "unit", "g"),
                line(unpriced, transition, "amount", 100, "unit", "g")))), 200).at("/preview/lines");

        JsonNode priced = lines.get(0);
        assertThat(priced.get("priceMissing").asBoolean()).isFalse();
        assertThat(decimal(priced.at("/result/pricePerUnit"))).isEqualByComparingTo("0.005");
        assertThat(decimal(priced.at("/result/value"))).isEqualByComparingTo("1");
        assertThat(decimal(priced.at("/rest/pricePerUnit"))).isEqualByComparingTo("0.01");
        assertThat(decimal(priced.at("/rest/value"))).isEqualByComparingTo("4");
        assertThat(lines.get(1).get("priceMissing").asBoolean()).isTrue();
        for (String part : List.of("result", "rest")) {
            assertThat(lines.get(1).get(part).has("pricePerUnit")).isFalse();
            assertThat(lines.get(1).get(part).has("value")).isFalse();
        }
    }

    @Test // API-STOCK, W20.4: action, factor, rule and both sides of every line; nothing is booked
    void preview_showsTheProposalsPerLine() throws Exception {
        JsonNode product = stock.product();
        JsonNode transition = transitions.transition(product, "yieldFactor", 1.2, "dueMode", "REPLACE", "dueDays", 4);
        JsonNode plain = transitions.transition(product);
        JsonNode entry = client.entry(product, "dueDate", "2026-06-01");
        JsonNode other = client.entry(product);
        long reason = keys.create(bookingTypes.setup(BookingType.STATE_CHANGE).keyType().id(),
                new KeyDraft(StockClient.unique("Reason"), "#123456", false, true)).id();

        JsonNode preview = stock.expect(client.sendPreview(STATE_CHANGES, request(List.of(
                line(entry, transition, "amount", 100, "unit", "g"), line(other, plain)), "keyId", reason)), 200)
                .get("preview");

        assertThat(preview.at("/key/id").asLong()).isEqualTo(reason);
        assertThat(preview.get("keyRequired").asBoolean()).isFalse();
        assertThat(preview.get("occurredAt").asString()).isEqualTo(DivisionClient.BOOKED_AT.toString());
        JsonNode line = preview.at("/lines/0");
        assertThat(line.get("stockEntryId").asLong()).isEqualTo(id(entry));
        assertThat(line.get("product")).isEqualTo(entry.get("product"));
        assertThat(line.at("/action/id").asLong()).isEqualTo(actionOf(transition));
        assertThat(decimal(line.get("yieldFactor"))).isEqualByComparingTo("1.2");
        assertThat(line.get("dueMode").asString()).isEqualTo("REPLACE");
        assertThat(line.get("dueDays").asInt()).isEqualTo(4);
        assertThat(line.has("stateFrom")).isFalse();
        assertThat(line.at("/stateTo/id")).isEqualTo(transition.at("/toState/id"));
        assertThat(decimal(line.at("/takenAmount/amount"))).isEqualByComparingTo("100");
        assertThat(amount(line.get("result"))).isEqualTo("120");
        assertThat(line.at("/result/dueDateOld").asString()).isEqualTo("2026-06-01");
        assertThat(amount(line.get("rest"))).isEqualTo("400");
        assertThat(preview.at("/lines/1").has("rest")).isFalse();
        assertThat(preview.at("/lines/1").has("dueDays")).isFalse();
        assertThat(stock.entry(id(entry))).isEqualTo(entry);
    }

    @Test // FM-BK-6, FM-BK-3: once; a later booking of the result blocks the reversal
    void repetition_booksOnce() throws Exception {
        JsonNode product = stock.product();
        JsonNode transition = transitions.transition(product);
        JsonNode entry = client.entry(product);
        Map<String, Object> request = request(List.of(line(entry, transition, "amount", 200, "unit", "g")));
        String key = newKey();

        JsonNode first = stock.expect(stock.post(STATE_CHANGES, request, key, stock.user()), 200);
        assertThat(stock.expect(stock.post(STATE_CHANGES, request, key, stock.user()), 200)).isEqualTo(first);
        stock.assertViolations(stock.post(STATE_CHANGES, request, null, stock.user()), "Idempotency-Key:REQUIRED");

        assertThat(amount(stock.entry(id(entry)))).isEqualTo("300");
        client.book(DivisionClient.OPENINGS, at("stockEntryId", id(first.at("/entries/1"))));
        stock.assertProblem(stock.reverse(id(first.get("transaction"))), 422, "REVERSAL_BLOCKED");
    }
}
