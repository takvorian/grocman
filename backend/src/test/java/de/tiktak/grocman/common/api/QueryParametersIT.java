package de.tiktak.grocman.common.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.file.domain.SampleFiles;
import de.tiktak.grocman.importing.domain.ImportRunFixture;
import de.tiktak.grocman.importing.persistence.ImportRunRepository;
import de.tiktak.grocman.masterdata.domain.ShippedUnit;
import de.tiktak.grocman.masterdata.domain.UnitService;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.TestUsers;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockPart;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * API-C-4, API-C-5: one rule for the query parameters of the whole API, checked for every operation of the committed
 * contract, so that a new list is covered by itself. A list below a record needs that record in {@link #pathOf}.
 */
@IntegrationTest
class QueryParametersIT {

    private static final Path CONTRACT = Path.of("openapi", "openapi.json");
    /** Guards against a test that silently checks nothing. */
    private static final int MINIMUM_OPERATIONS = 60;
    private static final int MINIMUM_LISTS = 25;
    /** With this code the barcode lookup asks no service (FM-BC-4). */
    private static final String NO_ARTICLE_NUMBER = "x";
    private static final String GET = "get";
    private static final Set<String> TYPED = Set.of("boolean", "integer", "number");
    private static final Set<String> DATES = Set.of("date", "date-time");

    @Autowired
    private MockMvc mvc;
    @Autowired
    private JsonMapper json;
    @Autowired
    private TestUsers users;
    @Autowired
    private UnitService units;
    @Autowired
    private ImportRunRepository importRuns;

    private JsonNode contract;
    private long userId;
    private long productId;
    private String productName;
    private long importRunId;

    @BeforeEach
    void readContract() throws Exception {
        contract = json.readTree(Files.readString(CONTRACT, StandardCharsets.UTF_8));
        userId = users.createUser(false).id();
        importRunId = ImportRunFixture.completedRun(importRuns);
        productName = "Parameters" + UUID.randomUUID();
        String product = json.writeValueAsString(Map.of("name", productName, "stockUnitId",
                units.findShipped(ShippedUnit.GRAM).orElseThrow().id()));
        productId = json.readTree(mvc.perform(post("/api/v1/products").contentType(MediaType.APPLICATION_JSON)
                .content(product).with(TestUsers.withPermissions(Permission.values())))
                .andReturn().getResponse().getContentAsString()).get("id").asLong();
    }

    /** One query parameter of the contract. */
    private record QueryParameter(String name, boolean required, String type, String format, List<String> choices,
            String example) {

        boolean isList() {
            return "array".equals(type);
        }

        boolean isText() {
            return ("string".equals(type) || isList()) && format == null && choices.isEmpty();
        }

        /** A value the parameter takes. */
        String value() {
            if (example != null) {
                return example;
            }
            if (!choices.isEmpty()) {
                return choices.getFirst();
            }
            if (name.equals("language")) {
                return "en";
            }
            return switch (format == null ? type : format) {
                case "boolean" -> "true";
                case "date" -> "2026-01-01";
                case "date-time" -> "2026-01-01T00:00:00Z";
                default -> "1";
            };
        }
    }

    /** One operation with its query parameters. */
    private record ApiOperation(String method, String path, String bodyType, List<QueryParameter> parameters) {

        boolean hasJsonBody() {
            return MediaType.APPLICATION_JSON_VALUE.equals(bodyType);
        }

        String query(QueryParameter without) {
            return parameters.stream().filter(parameter -> parameter.required() && parameter != without)
                    .map(parameter -> parameter.name() + "=" + parameter.value())
                    .reduce("", (query, parameter) -> query + parameter + "&");
        }
    }

    @Test // API-C-5: a form the endpoint cannot use is 400 INVALID on the parameter, never a 500, never ignored
    void malformedParameters_areRefusedByEveryOperation() throws Exception {
        List<String> wrong = new ArrayList<>();
        List<ApiOperation> operations = operations();
        for (ApiOperation operation : operations) {
            for (QueryParameter parameter : operation.parameters()) {
                for (String malformed : malformed(parameter)) {
                    requireInvalid(wrong, operation, parameter, malformed);
                }
                // A JSON body is read before the parameters: its own error is the answer then.
                for (String value : operation.hasJsonBody() ? List.<String>of() : ofWrongType(parameter)) {
                    requireInvalid(wrong, operation, parameter, parameter.name() + "=" + value);
                }
            }
        }

        assertThat(operations).hasSizeGreaterThan(MINIMUM_OPERATIONS);
        assertThat(operations.stream().filter(QueryParametersIT::isList)).hasSizeGreaterThan(MINIMUM_LISTS);
        assertThat(wrong).as("%s requests", wrong.size()).isEmpty();
    }

    @Test // API-C-5: a header, a cookie, an unknown name and the markers of Spring's data binding change nothing
    void whatIsNoQueryParameter_changesNothing() throws Exception {
        List<String> wrong = new ArrayList<>();
        for (ApiOperation operation : operations().stream().filter(found -> GET.equals(found.method())).toList()) {
            String required = operation.query(null);
            String plain = answer(send(operation, required, Map.of()));
            for (QueryParameter parameter : operation.parameters()) {
                String name = parameter.name();
                String header = name.substring(0, 1).toUpperCase(Locale.ROOT) + name.substring(1);
                for (String value : List.of("false", "1", "PURCHASE,", "")) {
                    compare(wrong, operation, required, Map.of(header, value), plain);
                }
                for (String marker : List.of("_" + name + "=on", "!" + name + "=1,", "_" + name + "[0]=1")) {
                    compare(wrong, operation, required + marker, Map.of(), plain);
                }
            }
            for (String unknown : List.of("_=1735392000", "unknown=1", "unknown=", "unknown[0]=1", "unknown.x=1",
                    "unknown=1&unknown=2", "[0]=1", ".x=1", "class.name=1", "[=1", "%5D=1",
                    "x".repeat(5000) + "=1")) {
                compare(wrong, operation, required + unknown, Map.of(), plain);
            }
        }

        assertThat(wrong).as("%s requests", wrong.size()).isEmpty();
    }

    @Test // API-C-4: a list of values is one parameter with commas or the name repeated, alike everywhere
    void severalValues_areReadInBothForms() throws Exception {
        List<String> wrong = new ArrayList<>();
        int checked = 0;
        for (ApiOperation operation : operations().stream().filter(found -> GET.equals(found.method())).toList()) {
            for (QueryParameter parameter : operation.parameters().stream().filter(QueryParameter::isList).toList()) {
                String given = operation.query(parameter) + parameter.name() + "=" + parameter.value();
                MockHttpServletResponse once = send(operation, given, Map.of());
                assertThat(once.getStatus()).as("%s?%s", operation.path(), given).isEqualTo(200);
                compare(wrong, operation, given + "&" + parameter.name() + "=" + parameter.value(), Map.of(),
                        answer(once));
                compare(wrong, operation, given + "," + parameter.value(), Map.of(), answer(once));
                checked++;
            }
        }

        assertThat(checked).isGreaterThan(MINIMUM_LISTS);
        assertThat(wrong).as("%s requests", wrong.size()).isEmpty();
    }

    @Test // API-C-5: no text a client can send in the query ends in a 500, on any database
    void unusualTexts_neverFail() throws Exception {
        List<String> wrong = new ArrayList<>();
        for (ApiOperation operation : operations().stream().filter(found -> GET.equals(found.method())).toList()) {
            for (QueryParameter parameter : operation.parameters().stream().filter(QueryParameter::isText).toList()) {
                for (String text : List.of("%00", "a%00b", "%EF%BF%BF", "%25_%5C", "%C2%85", "x".repeat(5000))) {
                    String query = operation.query(parameter) + parameter.name() + "=" + text;
                    MockHttpServletResponse response = send(operation, query, Map.of());
                    if (response.getStatus() >= 500) {
                        wrong.add(operation.path() + "?" + query + " -> " + problem(response));
                    }
                }
            }
        }

        assertThat(wrong).as("%s requests", wrong.size()).isEmpty();
    }

    /** What Spring's firewall rejects in a name: control characters, and what is not assigned to a character. */
    private static final List<String> REJECTED_NAMES = List.of("x%00", "%00", "a%00b", "%0A", "x%0D%0A", "%09x", "%7F",
            "x%C2%85");

    @Test // API-C-5: a name the firewall rejects, or none at all, is an unreadable request for every operation
    void unusableNames_areMalformed() throws Exception {
        List<String> wrong = new ArrayList<>();
        for (ApiOperation operation : operations()) {
            List<String> names = new ArrayList<>(REJECTED_NAMES);
            operation.parameters().forEach(parameter -> names.addAll(List.of(parameter.name() + "%00",
                    parameter.name() + "%0A")));
            for (String query : Stream.concat(names.stream().map(name -> name + "=1"), Stream.of("=1", "=", "a=1&=1"))
                    .toList()) {
                MockHttpServletResponse response = send(operation, query, Map.of());
                if (!isMalformed(response)) {
                    wrong.add(operation.method() + " " + operation.path() + "?" + query + " -> " + problem(response));
                }
            }
        }

        assertThat(wrong).as("%s requests", wrong.size()).isEmpty();
    }

    private boolean isMalformed(MockHttpServletResponse response) throws Exception {
        return response.getStatus() == 400 && json.readTree(response.getContentAsString(StandardCharsets.UTF_8))
                .path("code").asString().equals(ErrorCodes.MALFORMED_REQUEST);
    }

    @Test // API-C-5: a mistyped "preview" must not book: whatever changes something refuses names it does not know
    void unknownNames_areRefusedByEveryChange() throws Exception {
        List<String> wrong = new ArrayList<>();
        List<ApiOperation> changes = operations().stream().filter(found -> !GET.equals(found.method())).toList();
        for (ApiOperation operation : changes) {
            for (String name : List.of("previw", "_", "_preview", "_csrf", "unknown.x", "unknown[0]", "x".repeat(64))) {
                requireUnknown(wrong, operation, name + "=1", name);
            }
            requireUnknown(wrong, operation, "%21preview=1", "query");
            requireUnknown(wrong, operation, "%3Cb%3E=1&caf%C3%A9=1", "query");
            requireUnknown(wrong, operation, "x".repeat(65) + "=", "query");
        }

        assertThat(changes).hasSizeGreaterThan(MINIMUM_OPERATIONS);
        assertThat(wrong).as("%s requests", wrong.size()).isEmpty();
    }

    private void requireUnknown(List<String> wrong, ApiOperation operation, String query, String field)
            throws Exception {
        MockHttpServletResponse response = send(operation, query, Map.of());
        String found = problem(response);
        if (!found.equals("400 " + field + ":" + ErrorCodes.FIELD_UNKNOWN_PARAMETER)) {
            wrong.add(operation.method() + " " + operation.path() + "?" + query + " -> " + found);
        }
    }

    @Test // API-C-5: known and unknown names together, not more than ten of the unknown ones, in both languages
    void unknownNames_areReportedWithTheOthers() throws Exception {
        ApiOperation purchase = operations().stream().filter(found -> found.path().equals("/api/v1/stock/purchases"))
                .findFirst().orElseThrow();
        String many = IntStream.range(0, 30).mapToObj(number -> "n" + number + "=1").collect(Collectors.joining("&"));

        assertThat(problem(send(purchase, "Preview=true&previw=true", Map.of())))
                .isEqualTo("400 preview:INVALID previw:UNKNOWN_PARAMETER");
        assertThat(problem(send(purchase, many, Map.of())).split(" ")).hasSize(1 + 10);
        assertThat(send(purchase, "previw=true", Map.of("Accept-Language", "de"))
                .getContentAsString(StandardCharsets.UTF_8)).contains("Dieser Abfrageparameter ist nicht bekannt.");
        assertThat(send(purchase, "previw=true", Map.of("Accept-Language", "en"))
                .getContentAsString(StandardCharsets.UTF_8)).contains("This query parameter is not known.");
    }

    private void requireInvalid(List<String> wrong, ApiOperation operation, QueryParameter parameter,
            String malformed) throws Exception {
        String query = operation.query(parameter) + malformed;
        String found = problem(send(operation, query, Map.of()));
        // The format of a QR code is a text that its endpoint compares with the formats there are.
        boolean refusedByFormat = operation.path().endsWith("/qr-code")
                && found.equals("400 format:" + ErrorCodes.FIELD_VALUE_NOT_ALLOWED);
        if (!refusedByFormat && !found.equals("400 " + parameter.name() + ":" + ErrorCodes.FIELD_INVALID)) {
            wrong.add(operation.method() + " " + operation.path() + "?" + query + " -> " + found);
        }
    }

    private void compare(List<String> wrong, ApiOperation operation, String query, Map<String, String> headers,
            String expected) throws Exception {
        MockHttpServletResponse response = send(operation, query, headers);
        if (!answer(response).equals(expected)) {
            wrong.add("GET " + operation.path() + "?" + query + " " + headers + " -> " + problem(response));
        }
    }

    @ParameterizedTest // API-C-5: the cases of the reviews of M2
    @CsvSource(delimiter = '|', textBlock = """
            /stock?locationId%5B0%5D=1              | locationId
            /stock?q.x=1                            | q
            /stock?sort%5B300%5D=product            | sort
            /stock?locationId=                      | locationId
            /stock?locationId=1&locationId=2        | locationId
            /stock?withoutState=yes                 | withoutState
            /stock-transactions?type.x=1            | type
            /stock-transactions/totals?type%5B0%5D= | type
            /stock-transactions/export?reversed=    | reversed
            /products?active.x=1                    | active
            /products?locationId=                   | locationId
            /products?kind=food                     | kind
            /products?createdSince=20260101         | createdSince
            /units?active.x=1                       | active
            /units?q=                               | q
            /units?kind=MASS&kind=VOLUME            | kind
            """)
    void reportedCases_areRefusedAtTheirParameter(String pathAndQuery, String field) throws Exception {
        assertThat(problem(read(pathAndQuery, Map.of()))).isEqualTo("400 " + field + ":INVALID");
    }

    @Test // API-C-5: the header "Active: false" emptied the products, "Size: 1" cut every page, "Type" was a 500
    void headersNamedLikeFilters_areNotRead() throws Exception {
        for (String path : List.of("/products?q=" + productName, "/units?size=3", "/stock?size=3",
                "/stock-transactions?size=3")) {
            MockHttpServletResponse plain = read(path, Map.of());
            assertThat(plain.getStatus()).as(path).isEqualTo(200);
            assertThat(answer(read(path, Map.of("Active", "false", "Page", "7", "Type", "PURCHASE,", "Q", "nothing",
                    "Kind", "x", "Sort", "x", "Status", "EXPIRED")))).as(path).isEqualTo(answer(plain));
        }
        assertThat(json.readTree(read("/products?q=" + productName, Map.of("Active", "false"))
                .getContentAsString(StandardCharsets.UTF_8)).get("totalElements").asInt()).isEqualTo(1);
        assertThat(json.readTree(read("/units", Map.of("Size", "1")).getContentAsString(StandardCharsets.UTF_8))
                .get("size").asInt()).isEqualTo(Paging.DEFAULT_SIZE);
    }

    @Test // API-C-5: every unusable parameter is named, in the language of the request
    void severalMalformedParameters_areReportedTogether() throws Exception {
        String query = "/products?active=&q=a&q=b&kind.x=1&unknown.x=1";

        assertThat(problem(read(query, Map.of()))).isEqualTo("400 q:INVALID active:INVALID kind:INVALID");
        assertThat(read(query, Map.of("Accept-Language", "de")).getContentAsString(StandardCharsets.UTF_8))
                .contains("Der Wert ist ung\u00FCltig.");
    }

    @ParameterizedTest // API-C-5: one rule for every part of a form, with or without a file name (a Blob has one)
    @CsvSource(textBlock = """
            dryRn,  '',   UNKNOWN_PARAMETER
            dryRn,  blob, UNKNOWN_PARAMETER
            dryRun, '',   INVALID
            dryRun, blob, INVALID
            DryRun, blob, INVALID
            """)
    void otherPartOfTheForm_isRefusedAndNothingImported(String part, String fileName, String code) throws Exception {
        String renamed = "Renamed" + UUID.randomUUID();
        MockPart csv = new MockPart("file", "products.csv", ("id,name\r\n" + productId + "," + renamed)
                .getBytes(StandardCharsets.UTF_8));

        assertThat(problem(sendForm("/api/v1/products/import", csv, extra(part, fileName))))
                .isEqualTo("400 " + (part.equals("dryRn") ? part : "dryRun") + ":" + code);
        assertThat(nameOfProduct()).isEqualTo(productName);
        assertThat(sendForm("/api/v1/products/import", csv).getStatus()).isEqualTo(200);
        assertThat(nameOfProduct()).isEqualTo(renamed);
    }

    @ParameterizedTest // API-C-5, API-C-10: a second file is not dropped silently
    @ValueSource(strings = {"", "more.png"})
    void otherPartOfAnUpload_isRefused(String fileName) throws Exception {
        MockPart file = new MockPart("file", "logo.png", SampleFiles.PNG);

        assertThat(problem(sendForm("/api/v1/files", file, extra("more", fileName))))
                .isEqualTo("400 more:UNKNOWN_PARAMETER");
        assertThat(sendForm("/api/v1/files", file).getStatus()).isEqualTo(201);
    }

    @Test // API-C-5: the check of the session comes before the query
    void changeOfASessionWithoutCsrfToken_isForbiddenFirst() throws Exception {
        MockHttpServletResponse response = mvc.perform(post("/api/v1/stock/consumptions?x=1")
                .with(users.loginWithPermissions(Permission.STOCK_BOOK).withoutCsrfHeader())).andReturn().getResponse();

        assertThat(answer(response)).startsWith("403 ").contains(ErrorCodes.CSRF_TOKEN_INVALID);
    }

    private static MockPart extra(String name, String fileName) {
        return new MockPart(name, fileName.isEmpty() ? null : fileName, "true".getBytes(StandardCharsets.UTF_8));
    }

    private MockHttpServletResponse sendForm(String path, MockPart... parts) throws Exception {
        return mvc.perform(multipart(path).part(parts).with(TestUsers.withPermissions(Permission.values())))
                .andReturn().getResponse();
    }

    private String nameOfProduct() throws Exception {
        return json.readTree(read("/products/" + productId, Map.of()).getContentAsString(StandardCharsets.UTF_8))
                .get("name").asString();
    }

    private MockHttpServletResponse read(String pathAndQuery, Map<String, String> headers) throws Exception {
        MockHttpServletRequestBuilder sent = get(URI.create("/api/v1" + pathAndQuery))
                .with(TestUsers.withPermissions(Permission.values()));
        headers.forEach(sent::header);
        return mvc.perform(sent).andReturn().getResponse();
    }

    private static List<String> malformed(QueryParameter parameter) {
        String name = parameter.name();
        String value = parameter.value();
        String given = name + "=" + value;
        List<String> malformed = new ArrayList<>(List.of(name + "[0]=" + value, name + "[300]=" + value,
                name + "[]=" + value, name + "[x]=" + value, name + ".x=" + value, name + ".=" + value,
                name + "[=" + value, given + "&" + name + "[0]=" + value, name, name + "=", name + "=%20",
                given + "&" + name + "=", otherCase(name) + "=" + value, given + "&" + otherCase(name) + "=" + value,
                name.toUpperCase(Locale.ROOT) + "[0]=" + value, otherCase(name) + ".x=" + value));
        if (parameter.isList()) {
            malformed.addAll(List.of(given + ",", name + "=," + value, given + ",," + value, name + "=,",
                    name + "=%20" + value, given + "%20", given + "%00", given + ",%20" + value));
        } else {
            malformed.add(given + "&" + given);
        }
        if (parameter.isList() && !name.equals(Paging.SORT)) {
            malformed.add(given + "&" + given + "," + value);
        }
        return malformed;
    }

    private static String otherCase(String name) {
        return name.substring(0, 1).toUpperCase(Locale.ROOT) + name.substring(1);
    }

    /** Values that Spring's own conversion partly accepts: {@code yes}, {@code 0x1}, a lower-case constant. */
    private static List<String> ofWrongType(QueryParameter parameter) {
        if ("boolean".equals(parameter.type())) {
            return List.of("yes", "on", "0", "TRUE", "maybe", "%20true", "true%20");
        }
        if ("integer".equals(parameter.type())) {
            return List.of("0x1", "%231", "1%202", "1.0", "x", "%201", "1%20", "9".repeat(30));
        }
        if ("number".equals(parameter.type())) {
            return List.of("1%202", "1,5", "x", "NaN", "%201", "1%20");
        }
        if (parameter.format() != null && DATES.contains(parameter.format())) {
            return List.of("20260101", "2026-02-30", "1767225600000", "2026-01-01%2B01:00", "0001-01-01", "today",
                    "%20" + parameter.value(), parameter.value() + "%20", parameter.value() + "%0A");
        }
        return parameter.choices().stream().limit(1)
                .flatMap(choice -> Stream.of(choice.toLowerCase(Locale.ROOT), "%20" + choice, choice + "%20"))
                .filter(choice -> !parameter.choices().contains(choice)).toList();
    }

    private static boolean isList(ApiOperation operation) {
        return GET.equals(operation.method())
                && operation.parameters().stream().anyMatch(parameter -> parameter.name().equals(Paging.SORT));
    }

    private MockHttpServletResponse send(ApiOperation operation, String query, Map<String, String> headers)
            throws Exception {
        HttpMethod method = HttpMethod.valueOf(operation.method().toUpperCase(Locale.ROOT));
        URI uri = URI.create(pathOf(operation) + "?" + query.replace("[", "%5B").replace("]", "%5D"));
        AbstractMockHttpServletRequestBuilder<?> sent = MediaType.MULTIPART_FORM_DATA_VALUE.equals(operation.bodyType())
                ? multipart(method, uri).file("file", new byte[0]) : request(method, uri);
        if (operation.bodyType() != null) {
            sent.contentType(operation.bodyType());
        }
        sent.with(TestUsers.withPermissions(Permission.values()));
        headers.forEach(sent::header);
        return mvc.perform(sent).andReturn().getResponse();
    }

    /** Existing records for reading; a changing request that got through would find none. */
    private String pathOf(ApiOperation operation) {
        String id = GET.equals(operation.method()) ? "1" : Long.toString(Long.MAX_VALUE);
        return operation.path().replace("{locale}", "en").replace("{userId}", Long.toString(userId))
                .replace("/products/{id}", "/products/" + productId).replace("{productId}", Long.toString(productId))
                .replace("/imports/runs/{id}", "/imports/runs/" + importRunId)
                .replace("{code}", NO_ARTICLE_NUMBER).replaceAll("\\{\\w+}", id);
    }

    private static String answer(MockHttpServletResponse response) throws Exception {
        return response.getStatus() + " " + response.getContentAsString(StandardCharsets.UTF_8);
    }

    /** {@code <status> <field>:<CODE> …}; the whole answer has to be problem details with texts. */
    private String problem(MockHttpServletResponse response) throws Exception {
        if (response.getStatus() < 400) {
            return Integer.toString(response.getStatus());
        }
        JsonNode problem = json.readTree(response.getContentAsString(StandardCharsets.UTF_8));
        return response.getStatus() + " " + String.join(" ", problem.path("errors").valueStream()
                .map(error -> error.path("field").asString() + ":" + (error.path("message").asString().isBlank()
                        ? "WITHOUT_TEXT" : error.path("code").asString())).toList());
    }

    private List<ApiOperation> operations() {
        List<ApiOperation> operations = new ArrayList<>();
        contract.path("paths").properties().forEach(path -> path.getValue().properties().forEach(operation -> {
            List<QueryParameter> parameters = operation.getValue().path("parameters").valueStream()
                    .filter(parameter -> parameter.path("in").asString().equals("query"))
                    .map(this::parameter).toList();
            if (!GET.equals(operation.getKey()) || !parameters.isEmpty()) {
                operations.add(new ApiOperation(operation.getKey(), path.getKey(), operation.getValue()
                        .at("/requestBody/content").propertyNames().stream().findFirst().orElse(null), parameters));
            }
        }));
        return operations;
    }

    private QueryParameter parameter(JsonNode parameter) {
        JsonNode schema = resolved(parameter.path("schema"));
        JsonNode type = schema.path("type");
        String name = type.isArray() ? type.get(0).asString() : type.asString();
        JsonNode values = "array".equals(name) ? resolved(schema.path("items")) : schema;
        List<String> choices = values.path("enum").valueStream().filter(choice -> !choice.isNull())
                .map(JsonNode::asString).toList();
        return new QueryParameter(parameter.path("name").asString(), parameter.path("required").asBoolean(false), name,
                schema.has("format") && !TYPED.contains(name) ? schema.path("format").asString() : null, choices,
                parameter.has("example") ? parameter.path("example").asString() : null);
    }

    private JsonNode resolved(JsonNode schema) {
        return schema.has("$ref") ? contract.at(schema.path("$ref").asString().substring(1)) : schema;
    }
}
