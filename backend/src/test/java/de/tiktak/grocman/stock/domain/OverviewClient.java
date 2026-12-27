package de.tiktak.grocman.stock.domain;

import static de.tiktak.grocman.stock.api.StockClient.id;

import de.tiktak.grocman.stock.api.StockClient;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;

/**
 * Calls of the stock overview for integration tests. The database is shared, so every client has a product group of its
 * own and asks only for that.
 */
final class OverviewClient {

    static final String OVERVIEW = "/api/v1/stock";
    static final String EXPIRING = OVERVIEW + "/expiring";
    static final String LEFTOVERS = OVERVIEW + "/leftovers";
    static final String SUMMARY = OVERVIEW + "/summary";
    private static final int PAGE_SIZE = 500;

    private final StockClient stock;
    private final long groupId;

    OverviewClient(StockClient stock) throws Exception {
        this.stock = stock;
        groupId = id(stock.createMaster("/api/v1/product-groups", "name", StockClient.unique("Group"), "active",
                true));
    }

    /** A product of the group, in grams. */
    JsonNode product(Object... namesAndValues) throws Exception {
        Map<String, Object> product = StockClient.body(namesAndValues);
        if (!product.containsKey("productGroupId")) {
            product.put("productGroupId", groupId);
        }
        return stock.product(product.entrySet().stream()
                .flatMap(entry -> Stream.of(entry.getKey(), entry.getValue())).toArray());
    }

    JsonNode location(String type) throws Exception {
        return stock.createMaster("/api/v1/locations", "name", StockClient.unique("Location"), "type", type,
                "active", true);
    }

    /** The entry a purchase of {@code amount} g creates. */
    JsonNode buy(JsonNode product, Object amount, Object... more) throws Exception {
        Map<String, Object> line = StockClient.body("productId", id(product), "amount", amount, "unit", "g");
        line.putAll(StockClient.body(more));
        return stock.purchaseLines(List.of(line)).at("/entries/0");
    }

    /** Some of a product that is kept in packages. */
    JsonNode buyPackages(JsonNode product, Object amount) throws Exception {
        return stock.purchaseLines(List.of(StockClient.body("productId", id(product), "amount", amount, "unit",
                product.at("/stockUnit/id").asString()))).at("/entries/0");
    }

    ResultActions send(String parameters) throws Exception {
        return stock.getAs(OVERVIEW + "?productGroupId=" + groupId + "&" + parameters, stock.user());
    }

    /** The overview of the group. */
    JsonNode overview(String parameters) throws Exception {
        return stock.expect(send(parameters), 200);
    }

    /** The row of the overview of a product, in stock or not. */
    JsonNode row(JsonNode product) throws Exception {
        String search = "q=" + product.get("name").asString();
        JsonNode inStock = overview(search).get("content");
        return (inStock.isEmpty() ? overview(search + "&status=BELOW_MIN&status=OUT_OF_STOCK").get("content")
                : inStock).get(0);
    }

    /** The ids of the products of the rows, in their order. */
    static List<Long> products(JsonNode overview) {
        return overview.get("content").valueStream().map(row -> row.at("/product/id").asLong()).toList();
    }

    /** The ids of the entries of all rows, in their order. */
    static List<Long> entries(JsonNode overview) {
        return overview.get("content").valueStream().flatMap(row -> row.get("entries").valueStream())
                .map(entry -> entry.at("/entry/id").asLong()).toList();
    }

    static List<String> statuses(JsonNode rowOrEntry) {
        return rowOrEntry.get("statuses").valueStream().map(JsonNode::asString).toList();
    }

    /** The counters that are not 0. */
    static Map<String, Long> counts(JsonNode overview) {
        Map<String, Long> counts = new TreeMap<>();
        overview.get("statusCounts").forEach(count -> {
            if (count.get("count").asLong() != 0) {
                counts.put(count.get("status").asString(), count.get("count").asLong());
            }
        });
        return counts;
    }

    /** Every page of one of the lists. */
    List<JsonNode> list(String path, String parameters) throws Exception {
        List<JsonNode> all = new ArrayList<>();
        JsonNode page;
        do {
            page = stock.expect(stock.getAs(path + "?size=" + PAGE_SIZE + "&page=" + all.size() / PAGE_SIZE + "&"
                    + parameters, stock.user()), 200);
            page.get("content").forEach(all::add);
        } while (all.size() < page.get("totalElements").asLong());
        return all;
    }

    /** The entries of {@code products} in one of the lists, in its order. */
    List<JsonNode> listed(String path, String parameters, JsonNode... products) throws Exception {
        List<Long> ids = Arrays.stream(products).map(StockClient::id).toList();
        return list(path, parameters).stream().filter(entry -> ids.contains(entry.at("/entry/product/id").asLong()))
                .toList();
    }

    static List<Long> ids(List<JsonNode> entries) {
        return entries.stream().map(entry -> entry.at("/entry/id").asLong()).toList();
    }
}
