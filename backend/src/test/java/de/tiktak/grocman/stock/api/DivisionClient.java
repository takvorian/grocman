package de.tiktak.grocman.stock.api;

import static de.tiktak.grocman.stock.api.StockClient.body;
import static de.tiktak.grocman.stock.api.StockClient.decimal;
import static de.tiktak.grocman.stock.api.StockClient.id;
import static de.tiktak.grocman.stock.api.StockClient.newKey;
import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.masterdata.domain.UnitService;
import de.tiktak.grocman.testsupport.TestUsers;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Calls of openings, transfers and splits, and the entries they start from, for integration tests. */
public final class DivisionClient {

    public static final String TRANSFERS = "/api/v1/stock/transfers";
    public static final String OPENINGS = "/api/v1/stock/openings";
    public static final String SPLITS = "/api/v1/stock/splits";
    private static final String LOCATIONS = "/api/v1/locations";

    /** The day of the bookings: already 11 March in Berlin (Q-NF-5). */
    public static final Instant BOOKED_AT = Instant.parse("2026-03-10T23:30:00Z");
    public static final LocalDate DAY = LocalDate.of(2026, 3, 11);

    private final StockClient stock;

    public DivisionClient(MockMvc mvc, JsonMapper json, UnitService units, TestUsers users) {
        stock = new StockClient(mvc, json, units, users);
    }

    public StockClient stock() {
        return stock;
    }

    /** A request with the time {@link #BOOKED_AT}. */
    public static Map<String, Object> at(Object... namesAndValues) {
        Map<String, Object> request = body(namesAndValues);
        request.put("occurredAt", BOOKED_AT.toString());
        return request;
    }

    public static Map<String, Object> transfer(Object... line) {
        return at("lines", List.of(body(line)));
    }

    public ResultActions send(String path, Map<String, Object> request) throws Exception {
        return stock.post(path, request, newKey(), stock.user());
    }

    public JsonNode book(String path, Map<String, Object> request) throws Exception {
        return stock.expect(send(path, request), 200);
    }

    public ResultActions sendPreview(String path, Map<String, Object> request) throws Exception {
        return stock.post(path + "?preview=true", request, null, stock.user());
    }

    /**
     * Books what must be refused; the preview refuses the same, with the same status, code and fields (API-STOCK). The
     * amounts that are missing are the same, too (FM-BK-8). Not for a purchase or found stock without a unit: where the
     * purchase unit does not convert, the preview shows the stock unit (D62), so a test asks for both answers itself.
     */
    public ResultActions refused(String path, Map<String, Object> request) throws Exception {
        ResultActions booking = send(path, request);
        int status = booking.andReturn().getResponse().getStatus();
        assertThat(status).as("refused").isGreaterThanOrEqualTo(400);
        JsonNode problem = stock.expect(booking, status);
        JsonNode preview = stock.expect(sendPreview(path, request), status);
        assertThat(preview.get("code")).isEqualTo(problem.get("code"));
        assertThat(preview.get("detail")).isEqualTo(problem.get("detail"));
        assertThat(errors(preview)).as("errors of the preview").containsExactlyInAnyOrderElementsOf(errors(problem));
        assertThat(preview.get("shortages")).as("shortages of the preview").isEqualTo(problem.get("shortages"));
        return booking;
    }

    /** Their order is that of the checks and, for the annotations of a request, none at all. */
    private static List<JsonNode> errors(JsonNode problem) {
        return problem.has("errors") ? List.copyOf(problem.get("errors").values()) : List.of();
    }

    /** What becomes of the first entry of the request. */
    public JsonNode previewLine(String path, Map<String, Object> request) throws Exception {
        JsonNode answer = stock.expect(sendPreview(path, request), 200);
        assertThat(answer.has("transaction")).isFalse();
        assertThat(answer.get("entries")).isEmpty();
        return answer.at("/preview/lines/0");
    }

    public JsonNode location(String type) throws Exception {
        return stock.createMaster(LOCATIONS, "name", StockClient.unique("Location"), "type", type, "active", true);
    }

    public void deactivateLocation(JsonNode location) throws Exception {
        stock.putMaster(LOCATIONS + "/" + id(location), body("version", location.get("version"), "name",
                location.get("name"), "type", location.get("type"), "active", false));
    }

    /** The id of a unit that is no longer used, as a request names it. */
    public String inactiveUnit() throws Exception {
        JsonNode unit = stock.packageUnit();
        stock.putMaster("/api/v1/units/" + id(unit), body("version", unit.get("version"), "name", unit.get("name"),
                "namePlural", unit.get("namePlural"), "abbreviation", unit.get("abbreviation"), "kind",
                unit.get("kind"), "decimals", unit.get("decimals"), "active", false));
        return unit.get("id").asString();
    }

    /** An entry of 500 g with a value in every field that a part inherits. */
    public JsonNode entry(JsonNode product, Object... more) throws Exception {
        Map<String, Object> line = body("productId", id(product), "amount", 500, "unit", "g", "price", 1.99,
                "purchasedOn", "2026-01-15", "storeId", id(stock.store()), "containerTypeId",
                id(stock.containerType(80)), "note", "as bought");
        line.putAll(body(more));
        return stock.purchaseLines(List.of(line)).at("/entries/0");
    }

    public static String amount(JsonNode entry) {
        return decimal(entry.at("/stockAmount/amount")).stripTrailingZeros().toPlainString();
    }

    /** Everything the API shows of an entry but its version, which counts every change. */
    public Map<String, JsonNode> content(long entryId) throws Exception {
        Map<String, JsonNode> content = new TreeMap<>();
        stock.entry(entryId).properties().forEach(property -> content.put(property.getKey(), property.getValue()));
        content.remove("version");
        return content;
    }

    /** FM-BK-3: reversed, the entry is as it was and what was split off is closed. */
    public void assertReversible(JsonNode booked, long entryId, Map<String, JsonNode> before) throws Exception {
        stock.expect(stock.reverse(id(booked.get("transaction"))), 200);
        assertThat(content(entryId)).isEqualTo(before);
        for (JsonNode row : booked.at("/transaction/rows")) {
            if (row.get("entryCreated").asBoolean()) {
                JsonNode created = stock.entry(row.get("stockEntryId").asLong());
                assertThat(amount(created)).isEqualTo("0");
                assertThat(created.has("closedAt")).isTrue();
            }
        }
    }

    /** What the rows of a transaction together added to the value of the stock. */
    public static BigDecimal valueOfRows(JsonNode transaction) {
        return transaction.get("rows").valueStream().map(row -> StockClient.decimal(row.get("value")))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /** What differs between two entries, besides number, version and time. */
    public static List<String> differences(JsonNode one, JsonNode other) {
        Map<String, JsonNode> left = new TreeMap<>();
        Map<String, JsonNode> right = new TreeMap<>();
        one.properties().forEach(property -> left.put(property.getKey(), property.getValue()));
        other.properties().forEach(property -> right.put(property.getKey(), property.getValue()));
        TreeMap<String, JsonNode> names = new TreeMap<>(left);
        names.putAll(right);
        return names.keySet().stream().filter(name -> !List.of("id", "version", "createdAt").contains(name))
                .filter(name -> left.get(name) == null || !left.get(name).equals(right.get(name))).toList();
    }
}
