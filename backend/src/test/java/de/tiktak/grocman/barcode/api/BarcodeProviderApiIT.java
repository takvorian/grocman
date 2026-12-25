package de.tiktak.grocman.barcode.api;

import static de.tiktak.grocman.barcode.api.LookupClient.ADMIN;
import static de.tiktak.grocman.barcode.api.LookupClient.PRODUCTS;
import static de.tiktak.grocman.barcode.api.LookupClient.PROVIDERS;
import static de.tiktak.grocman.barcode.api.LookupClient.READER;
import static de.tiktak.grocman.barcode.api.LookupClient.WRITER;
import static de.tiktak.grocman.barcode.api.LookupClient.attempts;
import static de.tiktak.grocman.barcode.api.LookupClient.body;
import static de.tiktak.grocman.barcode.api.LookupClient.errors;
import static de.tiktak.grocman.barcode.api.LookupClient.newBarcode;
import static de.tiktak.grocman.barcode.api.LookupClient.unique;
import static de.tiktak.grocman.barcode.api.LookupClient.with;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import de.tiktak.grocman.barcode.domain.BarcodeFixtures;
import de.tiktak.grocman.barcode.domain.FakeWeb;
import de.tiktak.grocman.barcode.domain.NetworkScope;
import de.tiktak.grocman.masterdata.domain.NamedRecord;
import de.tiktak.grocman.masterdata.domain.TestImages;
import de.tiktak.grocman.masterdata.domain.UnitService;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.ParallelRequests;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** FM-BC-1, FM-BC-6, W23.3, W23.4, D34 (f): the administration of the barcode services. */
@IntegrationTest
@Import(FakeWeb.class)
@ExtendWith(OutputCaptureExtension.class)
class BarcodeProviderApiIT {

    private static final String HOST = "api.example.org";
    private static final String KEY = "s3cret/key+1";
    private static final String TOKEN = "abc123def456";
    private static final String HEADER_VALUE = "Bearer h3ader-secret";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JsonMapper json;

    @Autowired
    private UnitService units;

    @Autowired
    private FakeWeb web;

    private LookupClient api;

    @BeforeEach
    void setUp() {
        web.reset();
        api = new LookupClient(mvc, json, units);
    }

    private static Map<String, Object> path(String field, String path) {
        return body("lookupField", field, "path", path);
    }

    /** The service behind {@code configured-found.json}, with a key and a secret header. */
    private static Map<String, Object> service() {
        return body("name", unique("Catalogue"), "active", true, "timeoutSeconds", 5, "address",
                "https://" + HOST + "/products/{barcode}?key={key}", "key", KEY, "headers",
                List.of(body("name", "X-Access", "value", HEADER_VALUE)), "paths",
                List.of(path("NAME", "$.items[0].title"), path("BRAND", "$.items[0].maker.name"),
                        path("CONTENT", "$.items[0].size"), path("CATEGORY", "$.items[0].group"),
                        path("PICTURE", "$.items[0].images"), path("PRODUCT_PAGE", "$.items[0].link"),
                        path("PROTEIN", "$.items[0].nutrients[?(@.number=='203')].amount"),
                        path("FAT", "$.items[0].nutrients[?(@.number=='204')].amount"),
                        path("ENERGY_KJ", "$.items[0].nutrients[?(@.number==208)].amount")));
    }

    /** What a client that never saw the secrets sends back. */
    private static Map<String, Object> withoutSecrets(Map<String, Object> service, JsonNode stored) {
        Map<String, Object> request = with(service, "headers", List.of(body("name", "x-access")), "version",
                stored.get("version").asLong());
        request.remove("key");
        return request;
    }

    private JsonNode create(Map<String, Object> service) throws Exception {
        return api.post(PROVIDERS, service, ADMIN, 201);
    }

    private static String pathOf(JsonNode provider) {
        return PROVIDERS + "/" + provider.get("id").asLong();
    }

    private List<JsonNode> all() throws Exception {
        List<JsonNode> all = new ArrayList<>();
        api.get(PROVIDERS, ADMIN, 200).get("content").forEach(all::add);
        return all;
    }

    private JsonNode food() throws Exception {
        return all().getFirst();
    }

    private static Map<String, Object> shippedRequest(JsonNode provider) {
        return body("name", provider.get("name").asString(), "active", true, "timeoutSeconds", 3, "version",
                provider.get("version").asLong());
    }

    @Test // FM-BC-1, FM-BC-5, D33: shipped with the first installation, all active, without credentials
    void theShippedServices_areThere() throws Exception {
        assertThat(all()).extracting(provider -> provider.get("name").asString()).containsExactly("Open Food Facts",
                "Open Beauty Facts", "Open Products Facts", "Open Pet Food Facts");
        assertThat(all()).allSatisfy(provider -> {
            assertThat(provider.get("active").asBoolean()).isTrue();
            assertThat(provider.get("timeoutSeconds").asInt()).isEqualTo(3);
            assertThat(provider.get("needsKey").asBoolean()).isFalse();
            assertThat(provider.has("address")).isFalse();
            assertThat(provider.get("contactUsed").asString()).isEqualTo("https://github.com/takvorian/grocman");
            assertThat(provider.get("dataLicence").get("name").asString()).isEqualTo("ODbL 1.0");
        });
    }

    @Test // FM-BC-6, Q-SEC-9: created, readable, but never with its secrets
    void aConfiguredService_isCreatedAtTheEnd() throws Exception {
        Map<String, Object> service = service();

        JsonNode created = create(service);

        assertThat(all().getLast()).isEqualTo(created).isEqualTo(api.get(pathOf(created), ADMIN, 200));
        assertThat(created.has("service")).isFalse();
        assertThat(created.get("address").asString()).isEqualTo(service.get("address"));
        assertThat(created.get("needsKey").asBoolean()).isTrue();
        assertThat(created.get("keyStored").asBoolean()).isTrue();
        assertThat(created.get("headers").get(0).get("name").asString()).isEqualTo("X-Access");
        assertThat(created.get("headers").get(0).get("valueStored").asBoolean()).isTrue();
        assertThat(created.get("paths")).hasSize(9);
        assertThat(created.toString()).doesNotContain("s3cret", "h3ader");
    }

    @Test // FM-BC-6, FM-BC-2, FM-NU-3: the lookup uses it like a shipped one
    void aConfiguredService_isAsked() throws Exception {
        String barcode = newBarcode();
        create(service());
        web.answer(FakeWeb.FOOD, 404, BarcodeFixtures.read("off-not-found"));
        web.answer(HOST, 200, BarcodeFixtures.read("configured-found"));

        JsonNode suggestion = api.lookUp(barcode).get("suggestion");

        assertThat(web.requests().getLast()).satisfies(request -> {
            assertThat(request.address())
                    .hasToString("https://api.example.org/products/" + barcode + "?key=s3cret%2Fkey%2B1");
            assertThat(request.headers()).containsEntry("X-Access", HEADER_VALUE).containsKey("User-Agent");
            assertThat(request.scope()).isEqualTo(NetworkScope.HOME_NETWORK);
            assertThat(request.timeout()).hasSeconds(5);
        });
        assertThat(suggestion.get("name").asString()).isEqualTo("Landmilch 3,5 %");
        assertThat(suggestion.get("brand").asString()).isEqualTo("Hof Beispiel");
        assertThat(suggestion.get("content").get("amount").asInt()).isEqualTo(1000);
        assertThat(suggestion.get("content").get("unit").get("abbreviation").asString()).isEqualTo("ml");
        assertThat(suggestion.get("nutrition").get("reference").get("unit").get("abbreviation").asString())
                .isEqualTo("ml");
        assertThat(suggestion.get("nutrition").get("energyKcal").decimalValue()).isEqualByComparingTo("64.1");
        assertThat(suggestion.get("nutrition").get("fat").decimalValue()).isEqualByComparingTo("3.5");
        assertThat(suggestion.get("nutrition").get("protein").decimalValue()).isEqualByComparingTo("3.4");
        assertThat(suggestion.get("source").has("dataLicence")).isFalse();
    }

    @Test // FM-P-9, D34 (g): the picture server learns neither the key nor the headers
    void thePictureOfAConfiguredService_isLoadedWithoutSecrets() throws Exception {
        String barcode = newBarcode();
        create(service());
        JsonNode product = api.product(unique("Milk"), barcode);
        web.answer(FakeWeb.FOOD, 404, BarcodeFixtures.read("off-not-found"));
        web.answer(HOST, 200, BarcodeFixtures.read("configured-found"));
        web.answer("pictures.example.org", TestImages.png(10, 10));

        api.put(PRODUCTS + product.get("id").asLong() + "/lookup-picture", body("code", barcode, "version",
                product.get("version").asLong()), WRITER, 200);

        assertThat(web.requests().getLast()).satisfies(request -> {
            assertThat(request.address()).hasToString("https://pictures.example.org/4006381333931.jpg");
            assertThat(request.headers()).containsOnlyKeys("User-Agent");
            assertThat(request.scope()).isEqualTo(NetworkScope.PUBLIC);
        });
    }

    @Test // D34 (f): HTTP 404 and an answer without a name
    void notFoundOfAConfiguredService_isKept() throws Exception {
        create(service());
        web.answer(FakeWeb.FOOD, 404, BarcodeFixtures.read("off-not-found"));
        web.answer(HOST, 200, "{\"items\": [{\"title\": \" \"}]}");
        String withoutName = newBarcode();
        String unknown = newBarcode();

        assertThat(api.lookUp(withoutName).get("status").asString()).isEqualTo("NOT_FOUND");
        web.answer(HOST, 404, "nothing");
        assertThat(api.lookUp(unknown).get("status").asString()).isEqualTo("NOT_FOUND");

        assertThat(attempts(api.lookUp(withoutName))).allMatch(attempt -> attempt.endsWith(":NOT_FOUND*"));
        assertThat(web.requests()).hasSize(4);
    }

    @Test // FM-BC-3: answers read with other settings are forgotten
    void changingAConfiguredService_forgetsItsAnswers() throws Exception {
        String barcode = newBarcode();
        Map<String, Object> service = service();
        JsonNode created = create(service);
        web.answer(FakeWeb.FOOD, 404, BarcodeFixtures.read("off-not-found"));
        web.answer(HOST, 200, BarcodeFixtures.read("configured-found"));
        api.lookUp(barcode);

        api.put(pathOf(created), with(withoutSecrets(service, created), "paths",
                List.of(path("NAME", "$.items[0].maker.name"))), ADMIN, 200);

        assertThat(api.lookUp(barcode).get("suggestion").get("name").asString()).isEqualTo("Hof Beispiel");
        assertThat(web.requests().getLast().headers()).containsEntry("x-access", HEADER_VALUE);
        assertThat(web.requests().getLast().address().getQuery()).isEqualTo("key=" + KEY);
    }

    @Test // FM-BC-6: there is no stored value to keep
    void aNewHeaderWithoutValue_isRefused() throws Exception {
        Map<String, Object> service = service();
        JsonNode created = create(service);

        assertThat(errors(api.put(pathOf(created), with(withoutSecrets(service, created), "headers",
                List.of(body("name", "X-Access"), body("name", "X-New"))), ADMIN, 400)))
                .containsExactly("headers[1].value:REQUIRED");
    }

    @Test // Q-SEC-9: a new address on the same server keeps the secrets, another server needs them again
    void storedSecrets_neverGoToAnotherServer() throws Exception {
        Map<String, Object> service = service();
        JsonNode created = create(service);
        Map<String, Object> request = withoutSecrets(service, created);

        assertThat(errors(api.put(pathOf(created), with(request, "address",
                "https://evil.example.org/{barcode}?key={key}"), ADMIN, 400)))
                .containsExactlyInAnyOrder("key:SECRET_REENTER", "headers[0].value:SECRET_REENTER");
        assertThat(errors(api.put(pathOf(created), with(request, "address",
                "http://" + HOST + "/{barcode}?key={key}"), ADMIN, 400))).contains("key:SECRET_REENTER");
        JsonNode moved = api.put(pathOf(created), with(request, "address",
                "https://" + HOST + "/v2/{barcode}?key={key}"), ADMIN, 200);

        assertThat(moved.get("keyStored").asBoolean()).isTrue();
        api.put(pathOf(created), with(request, "address", "https://other.example.org/{barcode}?key={key}", "key",
                "new", "headers", List.of(), "version", moved.get("version").asLong()), ADMIN, 200);
    }

    @Test // Q-SEC-9: null deletes the key
    void theKey_canBeDeleted() throws Exception {
        Map<String, Object> service = service();
        JsonNode created = create(service);
        Map<String, Object> request = withoutSecrets(service, created);

        assertThat(errors(api.put(pathOf(created), with(request, "key", null), ADMIN, 400)))
                .containsExactly("key:REQUIRED");
        JsonNode changed = api.put(pathOf(created), with(request, "key", null, "address",
                "https://" + HOST + "/{barcode}"), ADMIN, 200);

        assertThat(changed.get("keyStored").asBoolean()).isFalse();
        assertThat(changed.get("needsKey").asBoolean()).isFalse();
    }

    @Test // FM-BC-6: every invalid field at once
    void invalidSettings_nameTheirFields() throws Exception {
        assertThat(errors(api.post(PROVIDERS, with(service(), "contact", "Müller", "address", "ftp://x/{barcode}",
                "key", " x", "headers", List.of(body("name", "Host", "value", "a"), body("name", "X A", "value", "a"),
                        body("name", "X-A", "value", "a\nb"), body("name", "x-a")),
                "paths", List.of(path("BRAND", "$..x"), path("BRAND", "$.x"))), ADMIN, 400)))
                .containsExactlyInAnyOrder("contact:NOT_PRINTABLE_ASCII", "address:SERVICE_ADDRESS_INVALID",
                        "key:NOT_PRINTABLE_ASCII", "headers[0].name:HEADER_NAME_INVALID",
                        "headers[1].name:HEADER_NAME_INVALID", "headers[2].value:NOT_PRINTABLE_ASCII",
                        "headers[3].name:DUPLICATE", "headers[3].value:REQUIRED", "paths[0].path:JSON_PATH_INVALID",
                        "paths[1].lookupField:DUPLICATE", "paths:REQUIRED");
        assertThat(errors(api.post(PROVIDERS, with(service(), "address", null, "key", null), ADMIN, 400)))
                .containsExactly("address:REQUIRED");
        assertThat(errors(api.post(PROVIDERS, with(service(), "address", "https://" + HOST), ADMIN, 400)))
                .containsExactly("address:BARCODE_PLACEHOLDER_MISSING");
        assertThat(errors(api.post(PROVIDERS, with(service(), "timeoutSeconds", 11, "headers",
                List.of(body("name", "X-A", "value", null))), ADMIN, 400)))
                .containsExactlyInAnyOrder("timeoutSeconds:MAX", "headers[0].value:NOT_NULL");
    }

    @Test // D11
    void aName_isUnique() throws Exception {
        assertThat(errors(api.post(PROVIDERS, with(service(), "name", " OPEN food facts "), ADMIN, 409)))
                .containsExactly("name:NAME_NOT_UNIQUE");
    }

    @Test // D11: two requests at once; the loser gets the answer of the check
    void aRaceForAName_isWonOnce() throws Exception {
        Map<String, Object> service = service();

        List<Integer> statuses = ParallelRequests.run(4, () -> mvc.perform(post(PROVIDERS).with(ADMIN)
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(service))).andReturn()
                .getResponse().getStatus());

        assertThat(statuses).containsExactlyInAnyOrder(201, 409, 409, 409);
    }

    @Test // FM-BC-6, W23.4: a shipped service can be switched off, but neither changed nor deleted
    void aShippedService_keepsWhatItIs() throws Exception {
        JsonNode food = food();
        Map<String, Object> request = shippedRequest(food);

        assertThat(errors(api.put(pathOf(food), with(request, "name", "Mine", "address",
                "https://" + HOST + "/{barcode}", "key", "k", "headers", List.of(body("name", "X-A", "value", "a")),
                "paths", List.of(path("NAME", "$.a"))), ADMIN, 400))).containsExactlyInAnyOrder(
                        "name:PROVIDER_VALUE_FIXED", "address:PROVIDER_VALUE_FIXED", "key:PROVIDER_VALUE_FIXED",
                        "headers:PROVIDER_VALUE_FIXED", "paths:PROVIDER_VALUE_FIXED");
        assertThat(api.delete(pathOf(food) + "?version=" + food.get("version").asLong(), ADMIN, 422).get("code")
                .asString()).isEqualTo("BARCODE_PROVIDER_NOT_DELETABLE");
        JsonNode changed = api.put(pathOf(food), with(request, "active", false, "timeoutSeconds", 10), ADMIN, 200);

        assertThat(changed.get("active").asBoolean()).isFalse();
        assertThat(changed.get("timeoutSeconds").asInt()).isEqualTo(10);
    }

    @Test // D34 (a): the contact can be replaced; brackets cannot break out of the comment
    void anotherContact_isSent() throws Exception {
        JsonNode food = food();
        api.put(pathOf(food), with(shippedRequest(food), "contact", " me@example.org (x) "), ADMIN, 200);
        web.answer(FakeWeb.FOOD, 404, BarcodeFixtures.read("off-not-found"));

        api.lookUp(newBarcode());

        assertThat(web.requests().getLast().headers().get("User-Agent")).endsWith(" (me@example.org  x)");
    }

    @Test // W23.3: the order decides who is asked first
    void theOrder_isTheOrderOfTheRequests() throws Exception {
        create(service());
        web.answer(HOST, 200, BarcodeFixtures.read("configured-found"));
        List<JsonNode> reversed = new ArrayList<>(all());
        Collections.reverse(reversed);
        List<Map<String, Object>> order = reversed.stream().map(provider -> body("id", provider.get("id").asLong(),
                "version", provider.get("version").asLong())).toList();

        api.put(PROVIDERS + "/order", body("providers", order), ADMIN, 200);
        api.lookUp(newBarcode());

        assertThat(web.hosts()).containsExactly(HOST);
        assertThat(all().getFirst().get("sortOrder").asInt()).isEqualTo(1);
        assertThat(api.put(PROVIDERS + "/order", body("providers", order), ADMIN, 409).get("code").asString())
                .isEqualTo("CONCURRENT_MODIFICATION");
        assertThat(api.put(PROVIDERS + "/order", body("providers", order.subList(1, 3)), ADMIN, 409).get("code")
                .asString()).isEqualTo("ORDER_MISMATCH");
        assertThat(errors(api.put(PROVIDERS + "/order", body("providers", List.of(order.getFirst(),
                order.getFirst())), ADMIN, 400))).containsExactly("providers:DUPLICATE");
    }

    @Test // FM-BC-6: with its cached answers
    void aConfiguredService_canBeDeleted() throws Exception {
        String barcode = newBarcode();
        JsonNode created = create(service());
        web.answer(FakeWeb.FOOD, 404, BarcodeFixtures.read("off-not-found"));
        web.answer(HOST, 200, BarcodeFixtures.read("configured-found"));
        api.lookUp(barcode);

        api.delete(pathOf(created) + "?version=99", ADMIN, 409);
        api.delete(pathOf(created) + "?version=" + created.get("version").asLong(), ADMIN, 204);

        api.get(pathOf(created), ADMIN, 404);
        assertThat(api.lookUp(barcode).get("status").asString()).isEqualTo("NOT_FOUND");
    }

    @Test // FM-BC-6, W23.3, Q-SEC-9: raw answer beside its mapping; a service that repeats the secrets gives none away
    void aTest_showsRawAnswerAndMapping(CapturedOutput output) throws Exception {
        JsonNode created = create(with(service(), "active", false));
        web.answer(HOST, 200, BarcodeFixtures.read("configured-found").replace("Hof Beispiel",
                KEY + " s3cret%2Fkey%2B1 s3cret%2fkey%2b1 s3cret\\/key+1 " + HEADER_VALUE)
                .replace("Landmilch 3,5 %", "Landmilch " + HEADER_VALUE));

        JsonNode answer = api.post(pathOf(created) + "/test", body("barcode", newBarcode()), ADMIN, 200);
        api.post(pathOf(created) + "/test", body("barcode", newBarcode()), ADMIN, 200);

        assertThat(answer.get("result").asString()).isEqualTo("FOUND");
        assertThat(answer.get("raw").get("status").asInt()).isEqualTo(200);
        assertThat(answer.get("raw").get("truncated").asBoolean()).isFalse();
        assertThat(answer.get("raw").get("body").asString()).contains("\"title\": \"Landmilch ***\"");
        assertThat(answer.get("values").get(0).get("lookupField").asString()).isEqualTo("NAME");
        assertThat(answer.get("values").get(1).get("value").asString()).isEqualTo("*** *** *** *** ***");
        assertThat(answer.get("suggestion").get("name").asString()).isEqualTo("Landmilch ***");
        assertThat(answer.get("suggestion").has("brand")).isFalse();
        assertThat(answer.toString() + output).doesNotContain("s3cret", "h3ader");
        assertThat(web.requests()).hasSize(2);
    }

    @ParameterizedTest // FM-BC-6, FM-BC-2: ordinary header values are ordinary words of the answer
    @CsvSource(delimiter = '|', textBlock = """
            Accept-Language | de
            X-Version       | 1
            X-Scope         | product
            X-Market        | Nudeln
            X-Description   | Bandnudeln Nudeln
            """)
    void aHeaderValueThatIsAWordOfTheAnswer_changesNothing(String header, String value) throws Exception {
        create(with(service(), "headers", List.of(body("name", header, "value", value)), "paths",
                List.of(path("NAME", "$.product.name"), path("CONTENT", "$.product.size"),
                        path("PICTURE", "$.product.picture"))));
        web.answer(FakeWeb.FOOD, 404, BarcodeFixtures.read("off-not-found"));
        web.answer(HOST, 200, "{\"product\": {\"name\": \"Bandnudeln Nudeln\", \"size\": \"1 kg\", "
                + "\"picture\": \"https://" + HOST + "/de/product/1.jpg\"}}");

        JsonNode suggestion = api.lookUp(newBarcode()).get("suggestion");

        assertThat(suggestion.get("name").asString()).isEqualTo("Bandnudeln Nudeln");
        assertThat(suggestion.get("content").get("amount").asInt()).isEqualTo(1);
        assertThat(suggestion.get("pictureAddress").asString()).isEqualTo("https://" + HOST + "/de/product/1.jpg");
    }

    /** The service with a credential in a header, and an answer that repeats the given text in every field but one. */
    private void answerRepeating(String credential, String name) throws Exception {
        create(with(service(), "headers", List.of(body("name", "X-Api-Token", "value", TOKEN))));
        web.answer(FakeWeb.FOOD, 404, BarcodeFixtures.read("off-not-found"));
        String address = "https://" + HOST + "/" + credential;
        web.answer(HOST, 200, json.writeValueAsString(body("items", List.of(body("title", name, "maker",
                body("name", "Hof " + credential), "size", "500 g " + credential, "group", credential, "link", address,
                "images", address + ".jpg", "nutrients", List.of(body("number", "203", "amount", 3.4)))))));
    }

    @ParameterizedTest // Q-SEC-9: who looks up a barcode sees no credential, neither now nor from the cache
    @ValueSource(strings = {TOKEN, KEY, "?key=s3cret%2fkey%2B1", "s3cret&#47;key%2B1"})
    void aValueThatRepeatsACredential_isDropped(String credential) throws Exception {
        answerRepeating(credential, "Milk");
        String barcode = newBarcode();

        for (JsonNode answer : List.of(api.lookUp(barcode), api.lookUp(barcode))) {
            JsonNode suggestion = answer.get("suggestion");
            assertThat(suggestion.get("name").asString()).isEqualTo("Milk");
            assertThat(suggestion.get("nutrition").get("protein").decimalValue()).isEqualByComparingTo("3.4");
            for (String dropped : List.of("brand", "contentText", "content", "category", "pictureAddress")) {
                assertThat(suggestion.has(dropped)).as(dropped).isFalse();
            }
            assertThat(suggestion.get("source").has("productAddress")).isFalse();
            assertThat(answer.toString()).doesNotContain(credential);
        }
        assertThat(attempts(api.lookUp(barcode))).last().asString().endsWith(":FOUND*");
    }

    @ParameterizedTest // Q-SEC-9, D34 (f): without a usable name it is not found, and remembered as such
    @ValueSource(strings = {TOKEN, KEY})
    void aNameThatRepeatsACredential_isNoName(String credential) throws Exception {
        answerRepeating(credential, "Milk " + credential);
        String barcode = newBarcode();

        JsonNode answer = api.lookUp(barcode);

        assertThat(answer.get("status").asString()).isEqualTo("NOT_FOUND");
        assertThat(answer.toString()).doesNotContain(credential);
        assertThat(attempts(api.lookUp(barcode))).last().asString().endsWith(":NOT_FOUND*");
    }

    @Test // Q-SEC-9: cleaning a text takes invisible characters out, which may put a credential together again
    void aCredentialInterruptedByAnInvisibleCharacter_isDropped() throws Exception {
        String interrupted = TOKEN.substring(0, 5) + Character.toString(0x200B) + TOKEN.substring(5);
        answerRepeating("Milk", "Milk " + interrupted);

        JsonNode answer = api.lookUp(newBarcode());

        assertThat(answer.get("status").asString()).isEqualTo("NOT_FOUND");
        assertThat(answer.toString()).doesNotContain(TOKEN);
    }

    @Test // Q-SEC-9: a name is shortened to what a product can have, but no part of a credential may be left of it
    void aNameShortenedWithinACredential_isNoName() throws Exception {
        answerRepeating(TOKEN, "M".repeat(NamedRecord.NAME_MAX_LENGTH - TOKEN.length() / 2) + TOKEN);

        assertThat(api.lookUp(newBarcode()).get("status").asString()).isEqualTo("NOT_FOUND");
    }

    @ParameterizedTest // FM-BC-6: upper and lower case of a header name mean the same
    @ValueSource(strings = {"accept", "Accept", "ACCEPT"})
    void anOwnAcceptHeader_replacesTheDefault(String name) throws Exception {
        JsonNode created = create(with(service(), "headers", List.of(body("name", name, "value",
                "application/vnd.example+json"))));
        web.answer(HOST, 200, BarcodeFixtures.read("configured-found"));

        api.post(pathOf(created) + "/test", body("barcode", newBarcode()), ADMIN, 200);

        assertThat(web.received()).singleElement().satisfies(headers -> assertThat(headers.get("Accept"))
                .containsExactly("application/vnd.example+json"));
        assertThat(errors(api.post(PROVIDERS, with(service(), "headers", List.of(body("name", name, "value", "a"),
                body("name", "aCCept", "value", "b"))), ADMIN, 400))).containsExactly("headers[1].name:DUPLICATE");
    }

    @Test // Q-SEC-9: the longest key and header value, on every database
    void theLongestSecrets_areStored() throws Exception {
        String longest = "k".repeat(4096);
        JsonNode created = create(with(service(), "key", longest, "headers",
                List.of(body("name", "X-Access", "value", longest))));
        web.answer(HOST, 200, BarcodeFixtures.read("configured-found"));

        api.post(pathOf(created) + "/test", body("barcode", newBarcode()), ADMIN, 200);

        assertThat(web.requests().getLast().address().getQuery()).isEqualTo("key=" + longest);
        assertThat(web.requests().getLast().headers()).containsEntry("X-Access", longest);
        assertThat(errors(api.post(PROVIDERS, with(service(), "key", longest + "k", "headers",
                List.of(body("name", "X-Access", "value", longest + "k"))), ADMIN, 400)))
                .containsExactlyInAnyOrder("key:SIZE", "headers[0].value:SIZE");
    }

    @Test // W23.3: a mapping that does not fit yet still shows what was read
    void aTestWithoutName_showsTheOtherValues() throws Exception {
        JsonNode created = create(service());
        web.answer(HOST, 200, "{\"items\": [{\"size\": \"1 l\"}]}");

        JsonNode answer = api.post(pathOf(created) + "/test", body("barcode", newBarcode()), ADMIN, 200);

        assertThat(answer.get("result").asString()).isEqualTo("NOT_FOUND");
        assertThat(answer.get("values")).hasSize(1);
        assertThat(answer.has("suggestion")).isFalse();
    }

    @Test // FM-BC-3, W23.3
    void aFailedTest_namesItsReason() throws Exception {
        JsonNode created = create(service());
        web.answer(HOST, 403, "wrong key");

        JsonNode answer = api.post(pathOf(created) + "/test", body("barcode", newBarcode()), ADMIN, 200);

        assertThat(answer.get("result").asString()).isEqualTo("FAILED");
        assertThat(answer.get("failure").asString()).isEqualTo("ACCESS_DENIED");
        assertThat(answer.get("raw").get("body").asString()).isEqualTo("wrong key");
    }

    @Test // FM-BC-3: 2 MiB are enough for every product
    void anOversizedAnswer_isRefused() throws Exception {
        JsonNode created = create(service());
        web.answer(HOST, new byte[2 * 1024 * 1024 + 1]);

        JsonNode answer = api.post(pathOf(created) + "/test", body("barcode", newBarcode()), ADMIN, 200);

        assertThat(answer.get("failure").asString()).isEqualTo("TOO_LARGE");
        assertThat(answer.has("raw")).isFalse();
    }

    @Test // FM-BC-4
    void aTest_needsABarcodeThatIsLookedUp() throws Exception {
        assertThat(errors(api.post(pathOf(food()) + "/test", body("barcode", "4000417025006"), ADMIN, 400)))
                .containsExactly("barcode:BARCODE_NOT_SEARCHABLE");
        api.post(PROVIDERS + "/999999999/test", body("barcode", newBarcode()), ADMIN, 404);
        assertThat(web.requests()).isEmpty();
    }

    @Test // Q-SEC-5
    void theAdministration_needsSettingsAdmin() throws Exception {
        String path = pathOf(food());

        api.get(PROVIDERS, READER, 403);
        api.get(path, WRITER, 403);
        api.post(PROVIDERS, service(), WRITER, 403);
        api.put(path, service(), WRITER, 403);
        api.put(PROVIDERS + "/order", body("providers", List.of()), WRITER, 403);
        api.delete(path + "?version=0", WRITER, 403);
        api.post(path + "/test", body("barcode", newBarcode()), WRITER, 403);
    }
}
