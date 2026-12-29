package de.tiktak.grocman.stock.api;

import static de.tiktak.grocman.stock.api.StockClient.id;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

import de.tiktak.grocman.masterdata.domain.ShippedUnit;
import de.tiktak.grocman.masterdata.domain.UnitService;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.TestUsers;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Q-SEC-5, D63: what the stock page and the booking dialogs offer to choose from can be read with {@code STOCK_READ}
 * as well as with {@code MASTERDATA_READ}; every other master data stays closed to a stock reader. The committed
 * contract names both sides, so an endpoint that is opened or closed without this list fails here.
 */
@IntegrationTest
class ReferenceListAccessIT {

    private static final Path CONTRACT = Path.of("openapi", "openapi.json");
    private static final List<String> EITHER = List.of("MASTERDATA_READ", "STOCK_READ");
    private static final String API = "/api/v1";
    private static final String GET = "get";
    private static final List<List<String>> CLOSED = List.of(List.of("MASTERDATA_READ"), List.of("MASTERDATA_WRITE"));
    /** The body is read before the permission is checked: these need a valid one of their own. */
    private static final List<String> WITH_BODY = List.of("post", "put", "patch");

    @Autowired
    private MockMvc mvc;
    @Autowired
    private JsonMapper json;
    @Autowired
    private UnitService units;
    @Autowired
    private TestUsers users;

    private StockClient stock;
    private JsonNode paths;

    @BeforeEach
    void setUp() throws Exception {
        stock = new StockClient(mvc, json, units, users);
        paths = json.readTree(Files.readString(CONTRACT, StandardCharsets.UTF_8)).get("paths");
    }

    /** Every endpoint of D63 (path of the contract) with a request that finds something. */
    private Map<String, String> opened() throws Exception {
        TransitionClient transitions = new TransitionClient(new DivisionClient(mvc, json, units, users));
        JsonNode product = stock.product();
        String ofProduct = "/products/" + id(product);
        JsonNode barcode = stock.barcode(product, 100);
        String code = barcode.get("barcode").asString();
        JsonNode transition = transitions.transition(product);
        String gram = product.at("/stockUnit/id").asString();
        long pack = id(stock.packageUnit());
        long conversion = id(stock.createMaster(API + "/unit-conversions", "productId", id(product),
                "fromUnitId", pack, "toUnitId", product.at("/stockUnit/id").asLong(), "factor", 5));
        long group = id(stock.createMaster(API + "/product-groups", "name", StockClient.unique("Group"), "active",
                true));

        Map<String, String> opened = new LinkedHashMap<>();
        opened.put("/locations", "/locations");
        opened.put("/locations/{id}", "/locations/" + id(stock.location()));
        opened.put("/product-groups", "/product-groups");
        opened.put("/product-groups/{id}", "/product-groups/" + group);
        opened.put("/stores", "/stores");
        opened.put("/stores/{id}", "/stores/" + id(stock.store()));
        opened.put("/states", "/states");
        opened.put("/states/{id}", "/states/" + id(stock.state()));
        opened.put("/actions", "/actions");
        opened.put("/actions/{id}", "/actions/" + TransitionClient.actionOf(transition));
        opened.put("/product-transitions", "/product-transitions?productId=" + id(product));
        opened.put("/product-transitions/{id}", "/product-transitions/" + id(transition));
        opened.put("/container-types", "/container-types");
        opened.put("/container-types/{id}", "/container-types/" + id(stock.containerType(100)));
        opened.put("/units", "/units");
        opened.put("/units/{id}", "/units/" + gram);
        opened.put("/unit-conversions", "/unit-conversions?productId=" + id(product));
        opened.put("/unit-conversions/{id}", "/unit-conversions/" + conversion);
        opened.put("/unit-conversions/resolve", "/unit-conversions/resolve?amount=2&from=" + pack + "&to=" + gram
                + "&productId=" + id(product));
        opened.put("/products", "/products?q=" + product.get("name").asString());
        opened.put("/products/{id}", ofProduct);
        opened.put("/products/{productId}/units", ofProduct + "/units");
        opened.put("/products/{productId}/barcodes", ofProduct + "/barcodes");
        opened.put("/products/{productId}/barcodes/{id}", ofProduct + "/barcodes/" + id(barcode));
        opened.put("/barcodes/{code}", "/barcodes/" + code);
        opened.put("/scan", "/scan?code=" + code);
        return opened;
    }

    @Test // D63: with one of the two permissions, in a web session and with a token; with every other one 403
    void referenceLists_areReadableWithEitherPermission() throws Exception {
        EnumSet<Permission> others = EnumSet.allOf(Permission.class);
        others.removeAll(List.of(Permission.STOCK_READ, Permission.MASTERDATA_READ));
        Permission[] neither = others.toArray(Permission[]::new);
        List<RequestPostProcessor> readers = List.of(users.loginWithPermissions(Permission.STOCK_READ),
                users.tokenWithPermissions(Permission.STOCK_READ),
                users.loginWithPermissions(Permission.MASTERDATA_READ),
                users.tokenWithPermissions(Permission.MASTERDATA_READ));
        List<RequestPostProcessor> outsiders = List.of(users.loginWithPermissions(neither),
                users.tokenWithPermissions(neither));

        for (String path : opened().values()) {
            for (RequestPostProcessor reader : readers) {
                stock.expect(stock.getAs(API + path, reader), 200);
            }
            for (RequestPostProcessor outsider : outsiders) {
                stock.assertProblem(stock.getAs(API + path, outsider), 403, "FORBIDDEN");
            }
        }
    }

    @Test // D63, API-C-11: the contract names both permissions at exactly these endpoints
    void contract_namesBothPermissions() throws Exception {
        List<String> either = operations("x-required-any-permission", EITHER::equals).stream()
                .map(operation -> operation.path().substring(API.length())).toList();

        assertThat(either).containsExactlyInAnyOrderElementsOf(opened().keySet());
    }

    @Test // D63, Q-SEC-5: a role that sees and books stock reads and deletes no other master data
    void otherMasterData_staysClosed() throws Exception {
        List<RequestPostProcessor> bookers = bookers();
        List<Operation> closed = operations("x-required-permission", CLOSED::contains).stream()
                .filter(operation -> !WITH_BODY.contains(operation.method())).toList();

        assertThat(closed).extracting(Operation::path).contains(API + "/products/{productId}/prices",
                API + "/products/{id}/nutrition", API + "/products/export", API + "/product-groups/order",
                API + "/label-formats", API + "/barcode-lookup/{code}", API + "/locations/{id}");
        for (Operation operation : closed) {
            for (RequestPostProcessor booker : bookers) {
                assertRefused(booker, request(HttpMethod.valueOf(operation.method().toUpperCase(Locale.ROOT)),
                        operation.path().replaceAll("\\{\\w+}", "1") + requiredQuery(operation))
                        .header(HttpHeaders.IF_MATCH, "\"0\""));
            }
        }
    }

    @Test // D63, Q-SEC-5: who may read the reference lists changes them only with MASTERDATA_WRITE
    void writing_needsTheOtherPermission() throws Exception {
        List<String> resources = opened().keySet().stream().map(path -> path.split("/")[1]).distinct().toList();
        assertThat(operations("x-access", access -> true)).filteredOn(operation -> !GET.equals(operation.method())
                && resources.contains(operation.path().substring(API.length()).split("/")[1]))
                .hasSizeGreaterThan(30)
                .allSatisfy(operation -> assertThat(permissionsOf(operation)).containsExactly("MASTERDATA_WRITE"));

        long product = id(stock.product());
        long unit = stock.unit(ShippedUnit.GRAM);
        Map<String, Map<String, Object>> creations = new LinkedHashMap<>();
        creations.put("/locations", named("type", "NORMAL"));
        creations.put("/product-groups", named());
        creations.put("/stores", named("color", "#336699"));
        creations.put("/states", named("color", "#AA3300"));
        creations.put("/actions", named("icon", "COOK"));
        creations.put("/container-types", named("tareWeight", 1));
        creations.put("/units", named("namePlural", "Many", "abbreviation", "zz", "kind", "COUNT", "decimals", 0));
        creations.put("/unit-conversions", StockClient.body("productId", product, "fromUnitId", unit, "toUnitId",
                stock.unit(ShippedUnit.PIECE), "factor", 2));
        creations.put("/product-transitions", StockClient.body("productId", product, "actionId", 1, "toStateId", 1,
                "dueMode", "KEEP"));
        creations.put("/products", StockClient.body("name", StockClient.unique("No"), "stockUnitId", unit));
        creations.put("/products/" + product + "/barcodes", StockClient.body("barcode", "X-1"));
        for (RequestPostProcessor booker : bookers()) {
            for (Map.Entry<String, Map<String, Object>> creation : creations.entrySet()) {
                stock.assertProblem(stock.post(API + creation.getKey(), creation.getValue(), null, booker), 403,
                        "FORBIDDEN");
            }
        }
    }

    /** What the operation cannot do without; an unknown parameter of a change would be refused first (API-C-5). */
    private String requiredQuery(Operation operation) {
        return paths.get(operation.path()).get(operation.method()).path("parameters").valueStream()
                .filter(parameter -> parameter.get("in").asString().equals("query")
                        && parameter.path("required").asBoolean(false))
                .map(parameter -> parameter.get("name").asString() + "=1").collect(Collectors.joining("&", "?", ""));
    }

    private static Map<String, Object> named(Object... more) {
        Map<String, Object> request = StockClient.body("name", StockClient.unique("No"), "active", true);
        request.putAll(StockClient.body(more));
        return request;
    }

    private List<RequestPostProcessor> bookers() throws Exception {
        return List.of(users.loginWithPermissions(Permission.STOCK_READ, Permission.STOCK_BOOK),
                users.tokenWithPermissions(Permission.STOCK_READ, Permission.STOCK_BOOK));
    }

    private void assertRefused(RequestPostProcessor user, MockHttpServletRequestBuilder request) throws Exception {
        stock.assertProblem(mvc.perform(request.with(user)), 403, "FORBIDDEN");
    }

    private List<String> permissionsOf(Operation operation) {
        return texts(paths.get(operation.path()).get(operation.method()).path("x-required-permission"));
    }

    private record Operation(String method, String path) {
    }

    private List<Operation> operations(String extension, Predicate<List<String>> wanted) {
        List<Operation> found = new ArrayList<>();
        paths.properties().forEach(path -> path.getValue().properties().forEach(operation -> {
            List<String> permissions = texts(operation.getValue().path(extension));
            if (wanted.test(permissions)) {
                found.add(new Operation(operation.getKey(), path.getKey()));
            }
        }));
        return found;
    }

    private static List<String> texts(JsonNode node) {
        if (node.isMissingNode()) {
            return List.of();
        }
        return node.isArray() ? node.valueStream().map(JsonNode::asString).toList() : List.of(node.asString());
    }
}
