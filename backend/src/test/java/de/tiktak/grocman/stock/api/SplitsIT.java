package de.tiktak.grocman.stock.api;

import static de.tiktak.grocman.stock.api.DivisionClient.DAY;
import static de.tiktak.grocman.stock.api.DivisionClient.SPLITS;
import static de.tiktak.grocman.stock.api.DivisionClient.amount;
import static de.tiktak.grocman.stock.api.DivisionClient.at;
import static de.tiktak.grocman.stock.api.DivisionClient.differences;
import static de.tiktak.grocman.stock.api.StockClient.body;
import static de.tiktak.grocman.stock.api.StockClient.decimal;
import static de.tiktak.grocman.stock.api.StockClient.id;
import static de.tiktak.grocman.stock.api.StockClient.newKey;
import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.masterdata.domain.UnitService;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.TestUsers;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Splits and their preview (FM-BK-13, FM-CT-4). */
@IntegrationTest
class SplitsIT {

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

    private static Map<String, Object> split(JsonNode entry, Map<String, Object> rest,
            List<Map<String, Object>> parts) {
        Map<String, Object> request = at("stockEntryId", id(entry), "parts", parts);
        if (rest != null) {
            request.put("rest", rest);
        }
        return request;
    }

    /** The entries after the split, the rest first; the preview promises the same and a reversal undoes it. */
    private List<JsonNode> after(JsonNode entry, Map<String, Object> request) throws Exception {
        Map<String, JsonNode> before = client.content(id(entry));
        JsonNode line = client.previewLine(SPLITS, request);
        JsonNode booked = client.book(SPLITS, request);
        List<JsonNode> shown = new ArrayList<>(List.of(line.get("rest")));
        line.get("parts").forEach(shown::add);
        List<JsonNode> entries = new ArrayList<>();
        booked.get("entries").forEach(entries::add);
        assertThat(entries).hasSameSizeAs(shown);
        for (int index = 0; index < shown.size(); index++) {
            for (String property : List.of("dueDate", "opened", "openedOn", "frozenOn", "location", "stockAmount",
                    "containerType", "tareWeight", "value", "chillFrom")) {
                assertThat(shown.get(index).get(property)).as(property).isEqualTo(entries.get(index).get(property));
            }
        }
        assertThat(booked.at("/transaction/type").asString()).isEqualTo("SPLIT");
        client.assertReversible(booked, id(entry), before);
        return entries;
    }

    @Test // FM-BK-13, FM-BK-3: several parts in units of their own; the rest is what they leave, to the last digit
    void parts_inheritEverythingAndTheRestStays() throws Exception {
        JsonNode entry = client.entry(stock.product(), "dueDate", "2026-06-01", "chillFrom", "2026-05-01");

        List<JsonNode> entries = after(entry, split(entry, null, List.of(
                body("amount", 0.1, "unit", "kg"), body("amount", 33.3333, "unit", "g"),
                body("amount", 33.3333, "unit", "g"))));

        assertThat(entries).extracting(DivisionClient::amount).containsExactly("333.3334", "100", "33.3333",
                "33.3333");
        assertThat(id(entries.getFirst())).isEqualTo(id(entry));
        assertThat(entries).allSatisfy(part -> assertThat(differences(entry, part)).containsExactly("stockAmount",
                "value"));
    }

    @Test // FM-BK-13, FM-CT-4: location, opened and container per part and for the rest
    void eachPart_hasItsOwnLocationAndContainer() throws Exception {
        JsonNode entry = client.entry(stock.product("dueDaysAfterOpen", 3), "dueDate", "2026-06-01");
        long shelf = id(stock.location());
        JsonNode jar = stock.containerType(410);

        List<JsonNode> entries = after(entry, split(entry, body("container", body()), List.of(
                body("amount", 100, "unit", "g", "locationId", shelf, "opened", true, "container",
                        body("containerTypeId", id(jar))),
                body("amount", 50, "unit", "g", "opened", false, "container", body("containerTypeId", id(jar),
                        "tareWeight", 399.5)),
                body("amount", 50, "unit", "g", "container", body("tareWeight", 12)),
                body("amount", 50, "unit", "g", "dueDate", "2026-05-05"))));

        JsonNode rest = entries.getFirst();
        assertThat(rest.has("containerType") || rest.has("tareWeight")).isFalse();
        JsonNode first = entries.get(1);
        assertThat(first.at("/location/id").asLong()).isEqualTo(shelf);
        assertThat(first.get("openedOn").asString()).isEqualTo(DAY.toString());
        assertThat(first.get("dueDate").asString()).isEqualTo("2026-03-14"); // FM-BK-10
        assertThat(first.at("/containerType/id").asLong()).isEqualTo(id(jar));
        assertThat(decimal(first.get("tareWeight"))).isEqualByComparingTo("410");
        assertThat(entries.get(2).get("opened").asBoolean()).isFalse();
        assertThat(decimal(entries.get(2).get("tareWeight"))).isEqualByComparingTo("399.5");
        assertThat(entries.get(3).has("containerType")).isFalse();
        assertThat(decimal(entries.get(3).get("tareWeight"))).isEqualByComparingTo("12");
        assertThat(entries.get(4).get("containerType")).isEqualTo(entry.get("containerType"));
        assertThat(entries.get(4).get("dueDate").asString()).isEqualTo("2026-05-05");
    }

    @Test // FM-BK-13, FM-BK-10: opened by a split or by an opening, it is the same afterwards
    void openedPart_isWhatAnOpeningMakesOfIt() throws Exception {
        JsonNode product = stock.product("dueDaysAfterOpen", 3, "chillMode", "DAYS_BEFORE_DUE", "chillDays", 2);
        JsonNode entry = client.entry(product, "dueDate", "2026-06-01");
        Map<String, Object> part = body("amount", 100, "unit", "g", "opened", true);

        List<JsonNode> entries = after(entry, split(entry, null, List.of(part)));
        JsonNode opened = client.book(DivisionClient.OPENINGS, at("stockEntryId", id(entry), "amount", 100, "unit",
                "g")).at("/entries/1");

        assertThat(differences(entries.get(1), opened)).isEmpty();
        assertThat(opened.get("dueDate").asString()).isEqualTo("2026-03-14");
        assertThat(opened.get("chillFrom").asString()).isEqualTo("2026-03-12");
        assertThat(entries.getFirst().get("dueDate").asString()).isEqualTo("2026-06-01");
    }

    private static String text(JsonNode entry, String property) {
        return entry.has(property) ? entry.get(property).asString() : "none";
    }

    @Test // FM-BK-13, FM-CH-1, D57, D66: dates of its own for each part and the rest, or none on purpose
    void dates_canBeGivenOrLeftEmpty() throws Exception {
        JsonNode product = stock.product("dueDaysAfterOpen", 3, "chillMode", "DAYS_BEFORE_DUE", "chillDays", 2);
        JsonNode entry = client.entry(product, "dueDate", "2026-06-01", "chillFrom", "2026-05-01");
        List<String> dueDate = List.of("DUE_DATE");
        List<String> chillFrom = List.of("CHILL_FROM");

        List<JsonNode> entries = after(entry, split(entry, body("leaveEmpty", chillFrom), List.of(
                body("amount", 1, "unit", "g", "opened", true, "leaveEmpty", dueDate),
                body("amount", 1, "unit", "g", "leaveEmpty", dueDate, "chillFrom", "2026-04-01"),
                body("amount", 1, "unit", "g", "dueDate", "2026-07-01", "leaveEmpty", chillFrom),
                body("amount", 1, "unit", "g", "opened", true, "chillFrom", "2026-03-20"))));

        assertThat(entries).extracting(after -> text(after, "dueDate")).containsExactly("2026-06-01", "none", "none",
                "2026-07-01", "2026-03-14");
        assertThat(entries).extracting(after -> text(after, "chillFrom")).containsExactly("none", "none",
                "2026-04-01", "none", "2026-03-20"); // it does not come back from a date that is not there

        stock.assertViolations(client.refused(SPLITS, split(entry, body("leaveEmpty", dueDate, "dueDate",
                "2026-07-01"), List.of(body("amount", 1, "unit", "g", "leaveEmpty", List.of("CONTAINER_TYPE"))))),
                "rest.leaveEmpty[0]:NOT_APPLICABLE", "parts[0].leaveEmpty[0]:NOT_APPLICABLE");
    }

    @Test // FM-BK-13, FM-CT-2, FM-CT-4: also the rest gets the tare of the container type it is poured into
    void rest_getsTheTareOfItsContainerType() throws Exception {
        JsonNode entry = client.entry(stock.product());
        JsonNode jar = stock.containerType(410);

        List<JsonNode> entries = after(entry, split(entry, body("container", body("containerTypeId", id(jar))),
                List.of(body("amount", 1, "unit", "g", "container", body("containerTypeId", id(jar))))));

        assertThat(entries).allSatisfy(after -> assertThat(decimal(after.get("tareWeight")))
                .isEqualByComparingTo("410"));
    }

    @Test // FM-BK-13, FM-BK-10, FM-BK-12: a date given wins, useDefaults=false keeps it, and so does a freezer
    void openedPart_canKeepItsDueDate() throws Exception {
        JsonNode product = stock.product("dueDaysAfterOpen", 3);
        JsonNode entry = client.entry(product, "dueDate", "2026-06-01");
        Map<String, Object> part = body("amount", 100, "unit", "g", "opened", true);

        Map<String, Object> kept = split(entry, body("opened", true, "dueDate", "2026-05-05"), List.of(part));
        kept.put("useDefaults", false);
        assertThat(after(entry, kept)).extracting(after -> after.get("dueDate").asString())
                .containsExactly("2026-05-05", "2026-06-01");
        assertThat(after(entry, split(entry, body("opened", true), List.of(part))))
                .extracting(after -> after.get("dueDate").asString()).containsExactly("2026-03-14", "2026-03-14");

        JsonNode frozen = client.entry(product, "dueDate", "2026-06-01", "locationId", id(client.location("FREEZER")));
        JsonNode openedPart = after(frozen, split(frozen, null, List.of(part))).get(1);
        assertThat(openedPart.get("dueDate").asString()).isEqualTo("2026-06-01");
        assertThat(openedPart.get("openedOn").asString()).isEqualTo(DAY.toString());
    }

    @Test // FM-BK-13: of an opened entry some packages may be unopened; the others keep their day and their date
    void openedEntry_canHaveUnopenedParts() throws Exception {
        JsonNode entry = client.entry(stock.product("dueDaysAfterOpen", 3), "dueDate", "2026-06-01", "opened",
                true);

        List<JsonNode> entries = after(entry, split(entry, body("opened", true), List.of(
                body("amount", 100, "unit", "g", "opened", false))));

        assertThat(entries.getFirst().get("openedOn").asString()).isEqualTo("2026-01-15");
        assertThat(entries.get(1).get("opened").asBoolean()).isFalse();
        assertThat(entries.get(1).has("openedOn")).isFalse();
        assertThat(entries).extracting(after -> after.get("dueDate").asString()).containsOnly("2026-06-01");
    }

    @Test // FM-BK-12, FM-BK-13: for a part and for the rest
    void freezer_changesOnlyWhatGetsIntoIt() throws Exception {
        JsonNode product = stock.product("dueDaysAfterFreezing", 90, "freezable", false);
        JsonNode entry = client.entry(product, "dueDate", "2026-06-01");
        long freezer = id(client.location("FREEZER"));
        Map<String, Object> part = body("amount", 100, "unit", "g", "locationId", freezer);

        stock.assertViolations(client.send(SPLITS, split(entry, body("locationId", freezer), List.of(part))),
                "parts[0].confirmNotFreezable:NOT_FREEZABLE", "rest.confirmNotFreezable:NOT_FREEZABLE");
        part.put("confirmNotFreezable", true);
        List<JsonNode> entries = after(entry, split(entry, null, List.of(part)));

        assertThat(entries.getFirst().get("dueDate").asString()).isEqualTo("2026-06-01");
        assertThat(entries.getFirst().has("frozenOn")).isFalse();
        assertThat(entries.get(1).get("dueDate").asString()).isEqualTo(DAY.plusDays(90).toString());
        assertThat(entries.get(1).get("frozenOn").asString()).isEqualTo(DAY.toString());
    }

    @Test // FM-BK-13, FM-S-2: together less than there is, and something stays
    void partsThatTakeEverythingOrMore_areRefused() throws Exception {
        JsonNode entry = client.entry(stock.product());
        Map<String, Object> half = body("amount", 250, "unit", "g");

        stock.assertProblem(client.refused(SPLITS, split(entry, null, List.of(half, half))), 422, "SPLIT_NOTHING_LEFT");
        JsonNode problem = stock.assertProblem(client.refused(SPLITS, split(entry, null, List.of(half, half,
                body("amount", new BigDecimal("0.0001"), "unit", "g")))), 422, "STOCK_AMOUNT_EXCEEDED");
        assertThat(problem.at("/errors/0/field").asString()).isEqualTo("parts[2].amount");
        assertThat(problem.get("shortages")).hasSize(1);
        assertThat(problem.at("/shortages/0/field").asString()).isEqualTo("parts[2].amount");
        assertThat(decimal(problem.at("/shortages/0/available/amount"))).isZero(); // the other parts have it all
        assertThat(amount(stock.entry(id(entry)))).isEqualTo("500");
    }

    @Test // FM-BK-13, D72, API-C-6: the version seen, before every other rule; without one the entry as it is
    void changedEntry_isNamedByItsVersion() throws Exception {
        JsonNode entry = client.entry(stock.product());
        Map<String, Object> request = split(entry, null, List.of(body("amount", 100, "unit", "g")));
        request.put("version", entry.get("version"));
        client.book(SPLITS, request);

        request.put("parts", List.of(body("amount", 600, "unit", "g", "locationId", Long.MAX_VALUE)));
        JsonNode problem = stock.assertProblem(client.refused(SPLITS, request), 409, "CONCURRENT_MODIFICATION");
        assertThat(problem.get("errors")).hasSize(1);
        assertThat(problem.at("/errors/0/field").asString()).isEqualTo("version");

        request.put("parts", List.of(body("amount", 100, "unit", "g")));
        request.remove("version");
        client.book(SPLITS, request);
        assertThat(amount(stock.entry(id(entry)))).isEqualTo("300");
    }

    @Test // FM-BK-13: every violated rule at its part
    void violations_areNamedPerPart() throws Exception {
        JsonNode entry = client.entry(stock.product("neverExpires", true));
        long unknown = Long.MAX_VALUE;

        stock.assertViolations(client.refused(SPLITS, split(entry, body("locationId", unknown, "container",
                body("containerTypeId", unknown)), List.of(body("amount", 1, "unit", "ml", "dueDate", "2026-06-01"),
                body("amount", 1, "unit", "g", "locationId", unknown)))), "parts[0].unit:CONVERSION_NOT_FOUND",
                "parts[0].dueDate:NEVER_EXPIRES", "parts[1].locationId:UNKNOWN_ID", "rest.locationId:UNKNOWN_ID",
                "rest.container.containerTypeId:UNKNOWN_ID");
        stock.assertViolations(client.refused(SPLITS, split(entry, null, List.of(body("amount", 1.00001, "container",
                body("tareWeight", -1))))), "parts[0].amount:AMOUNT", "parts[0].unit:NOT_NULL",
                "parts[0].container.tareWeight:POSITIVE_OR_ZERO");
        stock.assertViolations(client.refused(SPLITS, at("stockEntryId", unknown, "parts",
                List.of(body("amount", 1, "unit", "g")))), "stockEntryId:UNKNOWN_ID");
        stock.assertViolations(client.refused(SPLITS, split(entry, null, List.of())), "parts:NOT_EMPTY");
    }

    @Test // FM-BK-6, FM-BK-3: once, and blocked by a later booking of a part
    void repetition_booksOnce() throws Exception {
        JsonNode entry = client.entry(stock.product());
        Map<String, Object> request = split(entry, null, List.of(body("amount", 200, "unit", "g")));
        String key = newKey();

        JsonNode first = stock.expect(stock.post(SPLITS, request, key, stock.user()), 200);
        assertThat(stock.expect(stock.post(SPLITS, request, key, stock.user()), 200)).isEqualTo(first);

        assertThat(amount(stock.entry(id(entry)))).isEqualTo("300");
        client.book(SPLITS, split(first.at("/entries/1"), null, List.of(body("amount", 1, "unit", "g"))));
        stock.assertProblem(stock.reverse(id(first.get("transaction"))), 422, "REVERSAL_BLOCKED");
    }
}
