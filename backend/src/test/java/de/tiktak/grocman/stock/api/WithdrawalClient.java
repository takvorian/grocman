package de.tiktak.grocman.stock.api;

import static de.tiktak.grocman.stock.api.StockClient.body;
import static de.tiktak.grocman.stock.api.StockClient.decimal;
import static de.tiktak.grocman.stock.api.StockClient.id;
import static de.tiktak.grocman.stock.api.StockClient.newKey;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;

/** Consumptions and spoilages for integration tests (FM-BK-8, FM-BK-9). */
public final class WithdrawalClient {

    public static final String CONSUMPTIONS = "/api/v1/stock/consumptions";
    public static final String SPOILAGES = "/api/v1/stock/spoilages";
    public static final String PREVIEW = "?preview=true";

    private final StockClient stock;

    public WithdrawalClient(StockClient stock) {
        this.stock = stock;
    }

    @SafeVarargs
    public static Map<String, Object> request(Map<String, Object>... lines) {
        List<Map<String, Object>> all = new ArrayList<>();
        for (Map<String, Object> line : lines) {
            all.add(line);
        }
        return body("lines", all);
    }

    /** A line that lets the entries be chosen. */
    public static Map<String, Object> of(JsonNode product, Object amount, String unit) {
        return body("productId", id(product), "amount", amount, "unit", unit);
    }

    /** A line that names its entry. */
    public static Map<String, Object> from(long entry, Object amount, String unit) {
        return body("stockEntryId", entry, "amount", amount, "unit", unit);
    }

    public ResultActions send(Map<String, Object> request) throws Exception {
        return stock.post(CONSUMPTIONS, request, newKey(), stock.user());
    }

    @SafeVarargs
    public final JsonNode consume(Map<String, Object>... lines) throws Exception {
        return stock.expect(send(request(lines)), 200);
    }

    @SafeVarargs
    public final JsonNode preview(Map<String, Object>... lines) throws Exception {
        return stock.expect(stock.post(CONSUMPTIONS + PREVIEW, request(lines), null, stock.user()), 200)
                .get("preview");
    }

    /** An entry of the product with other properties than the defaults of a purchase. */
    public long entry(JsonNode product, Object grams, Object... more) throws Exception {
        Map<String, Object> line = of(product, grams, "g");
        line.putAll(body(more));
        return id(stock.purchaseLines(List.of(line)).at("/entries/0"));
    }

    public void assertAmount(long entry, String expected) throws Exception {
        JsonNode read = stock.entry(entry);
        assertThat(decimal(read.at("/stockAmount/amount"))).isEqualByComparingTo(expected);
        assertThat(read.has("closedAt")).isEqualTo(decimal(read.at("/stockAmount/amount")).signum() == 0);
    }

    /** The rows of a booking as {@code entry:amount}. */
    public static List<String> rows(JsonNode answer) {
        List<String> rows = new ArrayList<>();
        answer.at("/transaction/rows").forEach(row -> rows.add(row.get("stockEntryId").asLong() + ":"
                + decimal(row.get("amount")).stripTrailingZeros().toPlainString()));
        return rows;
    }

    /** The errors of a refusal as {@code field:CODE}. */
    public static List<String> errors(JsonNode problem) {
        List<String> errors = new ArrayList<>();
        problem.get("errors").forEach(error -> errors.add(error.get("field").asString() + ":"
                + error.get("code").asString()));
        return errors;
    }
}
