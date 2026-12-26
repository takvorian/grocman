package de.tiktak.grocman;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import de.tiktak.grocman.delivery.domain.WebDelivery;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.TestUsers;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.ResolvableType;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * API-C-12: the committed contract {@code openapi/openapi.json} must match the description generated from the code.
 * {@code ./gradlew updateOpenApi} runs this test with {@value #UPDATE_PROPERTY}=true and rewrites the file.
 */
@IntegrationTest
class OpenApiContractTest {

    static final String UPDATE_PROPERTY = "grocman.openapi.update";
    private static final String REQUEST_SUFFIX = "Request";
    private static final String APPLICATION_PACKAGE = "de.tiktak.grocman";
    private static final String SUCCESS_CLASS = "2";
    /** No content, not modified, range not satisfiable (the latter answered without problem details). */
    private static final List<String> WITHOUT_BODY = List.of("204", "304", "416");
    /** Guards against a rule that silently checks nothing (fewer handlers found than the application has). */
    private static final int MINIMUM_OPERATIONS = 50;
    /** The contract describes the API; only these operations of the application lie outside it (E3). */
    private static final String API_PREFIX = "/api/";
    private static final List<String> OUTSIDE_THE_CONTRACT = List.of("get " + WebDelivery.APP_DOWNLOAD_PATH);
    /**
     * The words openapi-generator 7.28.0 escapes in Kotlin, plus {@code get} and {@code set}. For a property with an
     * enum it names the enum after the property, and the serializer it writes for an escaped name does not compile
     * ({@code object &#x60;Field&#x60;Serializer}): the Android client could not be built.
     */
    private static final Set<String> NO_NAMES_FOR_ENUMS = Set.of("abstract", "actual", "annotation", "as", "break",
            "class", "companion", "const", "constructor", "continue", "contract", "crossinline", "data", "delegate",
            "do", "dynamic", "else", "enum", "expect", "external", "false", "field", "file", "final", "finally", "for",
            "fun", "get", "if", "import", "in", "infix", "init", "inline", "inner", "interface", "internal", "is",
            "it", "lateinit", "noinline", "null", "object", "open", "operator", "out", "override", "package", "param",
            "private", "property", "protected", "public", "receiver", "reified", "return", "sealed", "set", "setparam",
            "super", "suspend", "tailrec", "this", "throw", "true", "try", "typealias", "typeof", "val", "value",
            "var", "vararg", "when", "where", "while");
    private static final Path CONTRACT = Path.of("openapi", "openapi.json");
    private static final JsonMapper PRINTER = JsonMapper.builder()
            .enable(SerializationFeature.INDENT_OUTPUT)
            .enable(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS)
            .build();

    @Autowired
    private MockMvc mvc;
    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    private RequestMappingHandlerMapping handlers;

    @Test
    void committedContract_matchesTheCode() throws Exception {
        String generated = normalize(mvc.perform(get("/v3/api-docs").with(TestUsers.withPermissions())).andReturn().getResponse()
                .getContentAsString(StandardCharsets.UTF_8));
        if (Boolean.getBoolean(UPDATE_PROPERTY)) {
            Files.writeString(CONTRACT, generated, StandardCharsets.UTF_8);
        }
        String committed = Files.exists(CONTRACT) ? Files.readString(CONTRACT, StandardCharsets.UTF_8) : "";
        assertThat(committed)
                .as("%s does not match the API generated from the code. Review the change and run "
                        + "'./gradlew updateOpenApi' to update the contract.", CONTRACT.toAbsolutePath())
                .isEqualTo(generated);
    }

    @Test // API-C: a response never contains null, so only request schemas may admit the type null
    void onlyRequestSchemas_admitNull() throws Exception {
        JsonNode schemas = PRINTER.readTree(mvc.perform(get("/v3/api-docs").with(TestUsers.withPermissions()))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8)).path("components").path("schemas");
        List<String> admittingNull = schemas.properties().stream()
                .filter(schema -> !schema.getKey().endsWith(REQUEST_SUFFIX) && admitsNull(schema.getValue()))
                .map(Map.Entry::getKey).toList();

        assertThat(admittingNull).isEmpty();
    }

    @Test // API-C-12: the Kotlin client generated from the contract must compile
    void enumProperties_haveNamesTheKotlinClientCanUse() throws Exception {
        JsonNode contract = PRINTER.readTree(mvc.perform(get("/v3/api-docs").with(TestUsers.withPermissions()))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));

        assertThat(enumProperties(contract, "")).as("the rule finds enums").anyMatch(path -> path.endsWith("/kind"));
        assertThat(unusableEnumProperties(contract)).as("rename these properties").isEmpty();
    }

    @ParameterizedTest // the rule itself: a plain property may have such a name, an enum or a list of enums may not
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            {"type": "string", "enum": ["NAME"]}                              | true
            {"type": ["string", "null"], "enum": ["NAME", null]}              | true
            {"type": "array", "items": {"type": "string", "enum": ["NAME"]}}  | true
            {"type": "string"}                                                | false
            {"type": "array", "items": {"type": "string"}}                    | false
            """)
    void anEnumNamedLikeAKotlinWord_isFound(String property, boolean found) {
        JsonNode contract = PRINTER.readTree("{\"components\": {\"schemas\": {\"X\": {\"properties\": {\"field\": "
                + property + "}}}}}");

        assertThat(unusableEnumProperties(contract)).hasSize(found ? 1 : 0);
    }

    private static List<String> unusableEnumProperties(JsonNode contract) {
        return enumProperties(contract, "").stream()
                .filter(path -> NO_NAMES_FOR_ENUMS.contains(
                        path.substring(path.lastIndexOf('/') + 1).toLowerCase(Locale.ROOT)))
                .toList();
    }

    /** The paths of all properties, however deep, whose value or elements are an enum. */
    private static List<String> enumProperties(JsonNode node, String path) {
        List<String> found = new ArrayList<>();
        node.path("properties").properties().stream()
                .filter(property -> property.getValue().has("enum") || property.getValue().path("items").has("enum"))
                .forEach(property -> found.add(path + "/" + property.getKey()));
        if (node.isArray()) {
            node.values().forEach(element -> found.addAll(enumProperties(element, path)));
        }
        node.properties().forEach(child -> found.addAll(enumProperties(child.getValue(), path + "/" + child.getKey())));
        return found;
    }

    /**
     * API-C-12: every operation documents exactly the success status its handler declares (@ResponseStatus on the
     * method or class, else 200; ArchitectureTest checks that a built ResponseEntity agrees), plus 206 where the
     * handler answers with a Resource, whose byte ranges Spring MVC serves. A documented 204 has no content.
     * Operations outside {@code /api} are not part of the contract; they are exactly {@link #OUTSIDE_THE_CONTRACT}.
     */
    @Test
    void documentedSuccessStatus_isTheDeclaredOne() throws Exception {
        JsonNode paths = PRINTER.readTree(mvc.perform(get("/v3/api-docs").with(TestUsers.withPermissions()))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8)).path("paths");
        List<String> checked = new ArrayList<>();
        List<String> outside = new ArrayList<>();
        handlers.getHandlerMethods().forEach((mapping, handler) -> {
            if (!handler.getBeanType().getPackageName().startsWith(APPLICATION_PACKAGE)) {
                return;
            }
            Set<String> expected = expectedSuccessStatuses(handler);
            for (String path : mapping.getPatternValues()) {
                for (RequestMethod method : mapping.getMethodsCondition().getMethods()) {
                    String operation = method.name().toLowerCase(Locale.ROOT) + " " + path;
                    if (!path.startsWith(API_PREFIX)) {
                        outside.add(operation);
                        continue;
                    }
                    JsonNode responses = paths.path(path).path(method.name().toLowerCase(Locale.ROOT))
                            .path("responses");
                    assertThat(responses.isObject()).as("%s is documented", operation).isTrue();
                    assertThat(responses.propertyNames().stream().filter(code -> code.startsWith(SUCCESS_CLASS)))
                            .as(operation).containsExactlyInAnyOrderElementsOf(expected);
                    for (String withoutBody : WITHOUT_BODY) {
                        assertThat(responses.path(withoutBody).has("content"))
                                .as("%s: %s has no content", operation, withoutBody).isFalse();
                    }
                    checked.add(operation);
                }
            }
        });
        assertThat(checked).as("operations checked").hasSizeGreaterThan(MINIMUM_OPERATIONS);
        assertThat(outside).as("operations outside the contract").containsExactlyElementsOf(OUTSIDE_THE_CONTRACT);
        assertThat(paths.has(WebDelivery.APP_DOWNLOAD_PATH)).as("the download is not documented").isFalse();
    }

    private static Set<String> expectedSuccessStatuses(HandlerMethod handler) {
        ResponseStatus annotated = handler.getMethodAnnotation(ResponseStatus.class);
        if (annotated == null) {
            annotated = AnnotatedElementUtils.findMergedAnnotation(handler.getBeanType(), ResponseStatus.class);
        }
        HttpStatus declared = annotated == null ? HttpStatus.OK : annotated.code();
        Set<String> expected = new HashSet<>(Set.of(Integer.toString(declared.value())));
        ResolvableType body = ResolvableType.forMethodReturnType(handler.getMethod()).as(ResponseEntity.class)
                .getGeneric(0);
        if (Resource.class.isAssignableFrom(body.toClass())) {
            expected.add(Integer.toString(HttpStatus.PARTIAL_CONTENT.value()));
        }
        return expected;
    }

    private static boolean admitsNull(JsonNode schema) {
        JsonNode type = schema.path("type");
        boolean here = type.isArray() && type.values().stream().anyMatch(value -> value.asString().equals("null"));
        return here || schema.values().stream().anyMatch(OpenApiContractTest::admitsNull);
    }

    /** Sorted keys, two-space indentation, LF, trailing newline: identical on every platform. */
    private static String normalize(String json) {
        JsonNode tree = PRINTER.readTree(json);
        return PRINTER.writeValueAsString(PRINTER.treeToValue(tree, Object.class)).replace("\r\n", "\n") + "\n";
    }
}
