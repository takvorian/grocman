package de.tiktak.grocman.importing.domain;

import de.tiktak.grocman.barcode.domain.LookupFailure;
import de.tiktak.grocman.barcode.domain.WebAnswer;
import de.tiktak.grocman.barcode.domain.WebCall;
import de.tiktak.grocman.barcode.domain.WebFailure;
import de.tiktak.grocman.barcode.domain.WebRequests;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.boot.test.context.TestComponent;
import org.springframework.context.annotation.Primary;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * A Grocy inside the test: the household recorded in {@code importing/grocy}, answered like Grocy does (API key, pages
 * by {@code query[]}, {@code order} and {@code limit}). Nothing leaves the JVM.
 */
@TestComponent
@Primary
public class FakeGrocy implements WebRequests {

    static final String ADDRESS = "http://grocy.example.org/household";
    static final String KEY = "RecordedKey4711abcdefghijklmnopqrstuvwxyz";
    static final String INFO = "/api/system/info";
    static final String CONFIG = "/api/system/config";
    static final String PICTURES = "/api/files/productpictures/";
    /** Of the honey, product 17. */
    static final String RECORDED_PICTURE = "k3vq0honig.png";
    static final String CHANGED = "/api/system/db-changed-time";

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Pattern AFTER = Pattern.compile("id>(\\d+)");
    private static final Map<String, String> TABLES = Map.of("quantity_units", "objects-quantity-units.json",
            "stock", "objects-stock.json", "quantity_unit_conversions",
            "objects-quantity-unit-conversions.json", "locations", "objects-locations.json",
            "shopping_locations", "objects-shopping-locations.json", "product_groups",
            "objects-product-groups.json", "products", "objects-products.json", "stock_log",
            "objects-stock-log.json", "product_barcodes", "objects-product-barcodes.json");

    private final Map<String, ArrayNode> tables = new HashMap<>();
    private final Map<String, WebAnswer> answers = new HashMap<>();
    private final Map<String, LookupFailure> failures = new HashMap<>();
    private final List<WebCall> requests = new CopyOnWriteArrayList<>();
    private volatile String address = ADDRESS;
    private volatile Consumer<String> before = path -> { };

    public FakeGrocy() {
        reset();
    }

    final void reset() {
        address = ADDRESS;
        before = path -> { };
        requests.clear();
        failures.clear();
        answers.clear();
        tables.clear();
        TABLES.forEach((table, file) -> tables.put(table, (ArrayNode) JSON.readTree(recorded(file))));
        answers.put(INFO, answer(200, recorded("system-info.json")));
        answers.put("/api/system/time", answer(200, recorded("system-time.json")));
        answers.put(CONFIG, answer(200, recorded("system-config.json")));
        answers.put(CHANGED, answer(200, recorded("system-db-changed-time.json")));
        hasPicture(RECORDED_PICTURE, recorded("file-product-picture.png"));
    }

    /** From now on it answers at another address only. */
    void movesTo(String newAddress) {
        address = newAddress;
    }

    static byte[] recorded(String file) {
        try (InputStream in = FakeGrocy.class.getResourceAsStream("/importing/grocy/" + file)) {
            return in.readAllBytes();
        } catch (IOException missing) {
            throw new UncheckedIOException(missing);
        }
    }

    private static WebAnswer answer(int status, byte[] body) {
        return new WebAnswer(status, body, null);
    }

    void answers(String path, int status, String body) {
        answers.put(path, answer(status, body.getBytes(StandardCharsets.UTF_8)));
    }

    void answersRecorded(String path, int status, String file) {
        answers.put(path, answer(status, recorded(file)));
    }

    /** A name of which Grocy has no picture is answered as recorded, 404. */
    final void hasPicture(String fileName, byte[] content) {
        answers.put(pictureOf(fileName), answer(200, content));
    }

    /** The path Grocy has the picture at. */
    static String pictureOf(String fileName) {
        return PICTURES + Base64.getEncoder().encodeToString(fileName.getBytes(StandardCharsets.UTF_8));
    }

    void hasVersion(String version) {
        answers(INFO, 200, "{\"grocy_version\":{\"Version\":\"" + version + "\",\"ReleaseDate\":\"2023-01-01\"}}");
    }

    void fails(String path, LookupFailure reason) {
        failures.put(path, reason);
    }

    void answersAgain(String path) {
        failures.remove(path);
    }

    /** Called with the path of every request before it is answered. */
    void beforeAnswer(Consumer<String> action) {
        before = action;
    }

    ObjectNode row(String table, long id) {
        for (JsonNode row : tables.get(table)) {
            if (row.path("id").asLong() == id) {
                return (ObjectNode) row;
            }
        }
        throw new IllegalArgumentException(table + " " + id);
    }

    void remove(String table, long id) {
        ObjectNode row = row(table, id);
        ArrayNode rows = tables.get(table);
        for (int index = 0; index < rows.size(); index++) {
            if (rows.get(index) == row) {
                rows.remove(index);
                return;
            }
        }
    }

    void clear(String table) {
        tables.get(table).removeAll();
    }

    /** Leaves only the conversions that count for every product. */
    void clearProductConversions() {
        ArrayNode rows = tables.get("quantity_unit_conversions");
        for (int index = rows.size() - 1; index >= 0; index--) {
            if (rows.get(index).path("product_id").isNumber()) {
                rows.remove(index);
            }
        }
    }

    /** From now on every number of every table there is by then is sent as a text, those of the rows included. */
    void sendsNumbersAsText() {
        tables.values().forEach(rows -> rows.forEach(row -> List.copyOf(row.properties()).stream()
                .filter(property -> property.getValue().isNumber())
                .forEach(property -> ((ObjectNode) row).put(property.getKey(), property.getValue().asString()))));
    }

    /**
     * A product like the first recorded one, but one of which nothing is said except its unit.
     *
     * @param unit its stock, purchase and consume unit and the one of its prices
     */
    ObjectNode product(long id, String name, long unit) {
        ObjectNode row = (ObjectNode) JSON.readTree(recorded("objects-products.json")).get(0);
        row.put("id", id).put("name", name).put("min_stock_amount", 0).put("treat_opened_as_out_of_stock", 0)
                .put("move_on_open", 0).put("default_best_before_days", 0)
                .put("default_best_before_days_after_open", 0);
        List.of("product_group_id", "location_id", "shopping_location_id", "default_consume_location_id", "calories")
                .forEach(row::putNull);
        List.of("qu_id_stock", "qu_id_purchase", "qu_id_consume", "qu_id_price")
                .forEach(unitOf -> row.put(unitOf, unit));
        tables.get("products").add(row);
        return row;
    }

    /** @param properties a JSON object without its {@code id} */
    void add(String table, long id, String properties) {
        ObjectNode row = (ObjectNode) JSON.readTree(properties);
        row.put("id", id);
        tables.get(table).add(row);
    }

    List<WebCall> requests() {
        return List.copyOf(requests);
    }

    @Override
    public WebAnswer get(WebCall request) throws WebFailure {
        requests.add(request);
        if (!request.address().toString().startsWith(address + "/")) {
            throw new WebFailure(LookupFailure.UNREACHABLE);
        }
        String path = request.address().getPath().substring(URI.create(address).getPath().length());
        before.accept(path);
        if (failures.containsKey(path)) {
            throw new WebFailure(failures.get(path));
        }
        if (!KEY.equals(request.headers().get("GROCY-API-KEY"))) {
            return answer(401, recorded("error-wrong-key.txt"));
        }
        if (answers.containsKey(path)) {
            return answers.get(path);
        }
        if (path.startsWith(PICTURES)) {
            return answer(404, recorded("error-unknown-picture.json"));
        }
        String table = path.replace("/api/objects/", "");
        return tables.containsKey(table) ? page(table, request)
                : answer(400, recorded("error-unknown-entity.json"));
    }

    private WebAnswer page(String table, WebCall request) {
        Map<String, String> query = new LinkedHashMap<>();
        for (String part : request.address().getRawQuery().split("&")) {
            String[] pair = URLDecoder.decode(part, StandardCharsets.UTF_8).split("=", 2);
            query.put(pair[0], pair[1]);
        }
        if (!"id:asc".equals(query.get("order"))) {
            throw new IllegalStateException("Grocy promises no order without the parameter");
        }
        Matcher after = AFTER.matcher(query.get("query[]"));
        if (!after.matches()) {
            throw new IllegalStateException("Unexpected filter " + query);
        }
        List<JsonNode> rows = new ArrayList<>();
        tables.get(table).forEach(rows::add);
        ArrayNode page = JSON.createArrayNode();
        rows.stream().filter(row -> row.path("id").asLong() > Long.parseLong(after.group(1)))
                .sorted((a, b) -> Long.compare(a.path("id").asLong(), b.path("id").asLong()))
                .limit(Long.parseLong(query.get("limit"))).forEach(page::add);
        byte[] body = JSON.writeValueAsBytes(page);
        return answer(200, body);
    }
}
