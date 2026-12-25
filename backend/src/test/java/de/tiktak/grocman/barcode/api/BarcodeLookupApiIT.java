package de.tiktak.grocman.barcode.api;

import static de.tiktak.grocman.barcode.api.LookupClient.LOOKUP;
import static de.tiktak.grocman.barcode.api.LookupClient.PROVIDERS;
import static de.tiktak.grocman.barcode.api.LookupClient.READER;
import static de.tiktak.grocman.barcode.api.LookupClient.WRITER;
import static de.tiktak.grocman.barcode.api.LookupClient.attempts;
import static de.tiktak.grocman.barcode.api.LookupClient.body;
import static de.tiktak.grocman.barcode.api.LookupClient.errors;
import static de.tiktak.grocman.barcode.api.LookupClient.newBarcode;
import static de.tiktak.grocman.barcode.api.LookupClient.unique;
import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.barcode.domain.BarcodeFixtures;
import de.tiktak.grocman.barcode.domain.FakeWeb;
import de.tiktak.grocman.barcode.domain.ProviderSearch;
import de.tiktak.grocman.masterdata.domain.UnitService;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.ParallelRequests;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** FM-P-5, FM-BC-2 to FM-BC-5, D33, D34: the lookup of a barcode. */
@IntegrationTest
@Import(FakeWeb.class)
class BarcodeLookupApiIT {

    private static final String FOOD = "Open Food Facts";
    private static final String BEAUTY = "Open Beauty Facts";
    private static final String PRODUCTS = "Open Products Facts";
    private static final String PET_FOOD = "Open Pet Food Facts";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JsonMapper json;

    @Autowired
    private UnitService units;

    @Autowired
    private ProviderSearch search;

    @Autowired
    private FakeWeb web;

    private LookupClient api;

    @BeforeEach
    void setUp() {
        web.reset();
        api = new LookupClient(mvc, json, units);
    }

    private void deactivate(String... names) throws Exception {
        for (JsonNode provider : api.get(PROVIDERS, LookupClient.ADMIN, 200).get("content")) {
            if (List.of(names).contains(provider.get("name").asString())) {
                api.put(PROVIDERS + "/" + provider.get("id").asLong(), body("name", provider.get("name").asString(),
                        "active", false, "timeoutSeconds", 3, "version", provider.get("version").asLong()),
                        LookupClient.ADMIN, 200);
            }
        }
    }

    @Test // FM-P-5: it leads to the product, and no service learns of the scan
    void aKnownBarcode_leadsToItsProduct() throws Exception {
        String barcode = newBarcode();
        JsonNode product = api.product(unique("Known"), barcode);

        JsonNode answer = api.lookUp(barcode);

        assertThat(answer.get("status").asString()).isEqualTo("KNOWN");
        assertThat(answer.get("product").get("id").asLong()).isEqualTo(product.get("id").asLong());
        assertThat(answer.get("product").get("name").asString()).isEqualTo(product.get("name").asString());
        assertThat(answer.has("suggestion")).isFalse();
        assertThat(web.requests()).isEmpty();
    }

    @Test // FM-BC-2, FM-NU-3, FM-P-5, D34 (b)
    void anUnknownBarcode_givesASuggestionInOwnUnitsAndGroups() throws Exception {
        String name = unique("Marzipan");
        JsonNode group = api.post("/api/v1/product-groups", body("name", unique("Schoko"), "active", true), WRITER,
                201);
        JsonNode similar = api.product("Ritter Sport " + name, newBarcode());
        web.answer(FakeWeb.FOOD, 200, BarcodeFixtures.read("off-found-100g")
                .replace("\"Marzipan\"", "\"" + name + "\"").replace("product_name_de", "product_name_en")
                .replace("\"Schokoladen\"", "\"" + group.get("name").asString() + "\"")
                .replace("categories_tags_de", "categories_tags_en"));

        JsonNode answer = api.lookUp(newBarcode());

        assertThat(answer.get("status").asString()).isEqualTo("FOUND");
        JsonNode suggestion = answer.get("suggestion");
        assertThat(suggestion.get("name").asString()).isEqualTo(name);
        assertThat(suggestion.get("brand").asString()).isEqualTo("Ritter Sport");
        assertThat(suggestion.get("contentText").asString()).isEqualTo("100g");
        assertThat(suggestion.get("content").get("amount").decimalValue()).isEqualByComparingTo("100");
        assertThat(suggestion.get("content").get("unit").get("abbreviation").asString()).isEqualTo("g");
        assertThat(suggestion.get("category").asString()).isEqualTo(group.get("name").asString());
        assertThat(suggestion.get("productGroup").get("id").asLong()).isEqualTo(group.get("id").asLong());
        assertThat(suggestion.get("nutrition").get("reference").get("amount").asInt()).isEqualTo(100);
        assertThat(suggestion.get("nutrition").get("reference").get("unit").get("abbreviation").asString())
                .isEqualTo("g");
        assertThat(suggestion.get("nutrition").get("energyKcal").asInt()).isEqualTo(496);
        assertThat(suggestion.get("nutrition").get("saturatedFat").asInt()).isEqualTo(11);
        assertThat(suggestion.get("pictureAddress").asString()).startsWith("https://images.openfoodfacts.org/");
        JsonNode source = suggestion.get("source");
        assertThat(source.get("service").asString()).isEqualTo(FOOD);
        assertThat(source.get("productAddress").asString()).startsWith("https://world.openfoodfacts.org/product/");
        assertThat(source.get("dataLicence").get("name").asString()).isEqualTo("ODbL 1.0");
        assertThat(source.get("pictureLicence").get("name").asString()).isEqualTo("CC BY-SA 3.0");
        assertThat(answer.get("similarProducts").get(0).get("id").asLong()).isEqualTo(similar.get("id").asLong());
        assertThat(attempts(answer)).containsExactly(FOOD + ":FOUND");
    }

    @Test // D34 (a): application, version and the contact decided by the owner; nothing else
    void theService_learnsOnlyTheApplicationAndTheBarcode() throws Exception {
        String barcode = newBarcode();
        web.answer(FakeWeb.FOOD, 200, BarcodeFixtures.read("off-found-drink"));

        api.lookUp(barcode);

        assertThat(web.requests()).singleElement().satisfies(request -> {
            assertThat(request.address().getPath()).isEqualTo("/api/v3.6/product/" + barcode);
            assertThat(request.headers()).containsOnlyKeys("User-Agent", "Accept");
            assertThat(request.headers().get("User-Agent"))
                    .matches("GrocMan/\\S+ \\(https://github\\.com/takvorian/grocman\\)");
        });
    }

    @ParameterizedTest // FM-BC-4: labels of the shop scale, wrong check digits and internal codes
    @ValueSource(strings = {"4000417025006", "ABC-123", "12345", "40004170250050000"})
    void acodeThatIsNoArticleNumber_isNotLookedUp(String code) throws Exception {
        JsonNode answer = api.lookUp(code);

        assertThat(answer.get("status").asString()).isEqualTo("NOT_SEARCHABLE");
        assertThat(answer.get("attempts")).isEmpty();
        assertThat(web.requests()).isEmpty();
    }

    @Test // FM-P-4
    void aTextNoBarcodeCanBe_isInvalid() throws Exception {
        assertThat(errors(api.get(LOOKUP + "Käse1", WRITER, 400))).containsExactly("code:BARCODE_INVALID");
    }

    @Test // FM-BC-3, D34 (d): kept, whoever asks, until "search again"
    void aFoundProduct_isAskedForOnce() throws Exception {
        String barcode = newBarcode();
        web.answer(FakeWeb.FOOD, 200, BarcodeFixtures.read("off-found-100g"));

        JsonNode first = api.lookUp(barcode);
        web.answer(FakeWeb.FOOD, 200, BarcodeFixtures.read("off-found-drink"));
        JsonNode second = api.lookUp(barcode);
        JsonNode again = api.get(LOOKUP + barcode + "?refresh=true", WRITER, 200);
        JsonNode afterwards = api.lookUp(barcode);

        assertThat(second.get("suggestion")).isEqualTo(first.get("suggestion"));
        assertThat(attempts(second)).containsExactly(FOOD + ":FOUND*");
        assertThat(again.get("suggestion").get("name").asString()).isEqualTo("Coca-Cola Original");
        assertThat(attempts(again)).containsExactly(FOOD + ":FOUND");
        assertThat(afterwards.get("suggestion").get("name").asString()).isEqualTo("Coca-Cola Original");
        assertThat(web.requests()).hasSize(2);
    }

    @Test // FM-P-4: 12 digits and the same with a leading zero are one code
    void aUpcCodeAndItsEanForm_shareTheAnswer() throws Exception {
        web.answer(FakeWeb.FOOD, 200, BarcodeFixtures.read("off-found-100g"));

        api.lookUp("036000291452");
        JsonNode ean = api.lookUp("0036000291452");

        assertThat(attempts(ean)).containsExactly(FOOD + ":FOUND*");
        assertThat(web.requests()).hasSize(1);
    }

    @Test // D34 (c), (d): "not found" holds for the family and is kept
    void notFound_holdsForTheWholeFamily() throws Exception {
        String barcode = newBarcode();
        web.answer(FakeWeb.FOOD, 404, BarcodeFixtures.read("off-not-found"));

        JsonNode first = api.lookUp(barcode);
        JsonNode second = api.lookUp(barcode);

        assertThat(first.get("status").asString()).isEqualTo("NOT_FOUND");
        assertThat(attempts(first)).containsExactly(FOOD + ":NOT_FOUND");
        assertThat(attempts(second)).containsExactly(FOOD + ":NOT_FOUND*");
        assertThat(web.hosts()).containsExactly(FakeWeb.FOOD);
    }

    @Test // D34 (c): directly to the database that has it; the detour is not repeated
    void anAnswerNamingAnotherDatabase_leadsThere() throws Exception {
        String barcode = newBarcode();
        web.answer(FakeWeb.FOOD, 404, BarcodeFixtures.read("off-elsewhere-beauty"));
        web.answer(FakeWeb.BEAUTY, 200, BarcodeFixtures.read("obf-found"));

        JsonNode first = api.lookUp(barcode);
        JsonNode second = api.lookUp(barcode);

        assertThat(first.get("status").asString()).isEqualTo("FOUND");
        assertThat(first.get("suggestion").get("source").get("service").asString()).isEqualTo(BEAUTY);
        assertThat(attempts(first)).containsExactly(FOOD + ":OTHER_SERVICE", BEAUTY + ":FOUND");
        assertThat(attempts(second)).containsExactly(BEAUTY + ":FOUND*");
        assertThat(web.hosts()).containsExactly(FakeWeb.FOOD, FakeWeb.BEAUTY);
    }

    @Test // D34 (c), (d): a service that is switched off is never asked; that it has the product is asked for once
    void anInactiveDatabase_isNotAsked() throws Exception {
        String barcode = newBarcode();
        deactivate(BEAUTY);
        web.answer(FakeWeb.FOOD, 404, BarcodeFixtures.read("off-elsewhere-beauty"));

        JsonNode first = api.lookUp(barcode);
        JsonNode second = api.lookUp(barcode);

        assertThat(first.get("status").asString()).isEqualTo("NOT_FOUND");
        assertThat(attempts(first)).containsExactly(FOOD + ":OTHER_SERVICE");
        assertThat(second.get("status").asString()).isEqualTo("NOT_FOUND");
        assertThat(attempts(second)).containsExactly(FOOD + ":OTHER_SERVICE*");
        assertThat(web.hosts()).containsExactly(FakeWeb.FOOD);
    }

    @Test // D34 (c): switched on again, or reachable again, it is asked directly
    void aRememberedDetour_leadsToTheOtherDatabase() throws Exception {
        String barcode = newBarcode();
        web.answer(FakeWeb.FOOD, 404, BarcodeFixtures.read("off-elsewhere-beauty"));

        JsonNode failed = api.lookUp(barcode);
        web.answer(FakeWeb.BEAUTY, 200, BarcodeFixtures.read("obf-found"));
        JsonNode found = api.lookUp(barcode);

        assertThat(failed.get("status").asString()).isEqualTo("UNAVAILABLE");
        assertThat(attempts(found)).containsExactly(FOOD + ":OTHER_SERVICE*", BEAUTY + ":FOUND");
        assertThat(attempts(api.lookUp(barcode))).containsExactly(BEAUTY + ":FOUND*");
        assertThat(web.hosts()).containsExactly(FakeWeb.FOOD, FakeWeb.BEAUTY, FakeWeb.BEAUTY);
    }

    @Test // FM-BC-3, D34 (d): the next one is asked, and an error is not kept
    void aFailingService_leadsToTheNext() throws Exception {
        String barcode = newBarcode();
        web.answer(FakeWeb.BEAUTY, 200, BarcodeFixtures.read("obf-found"));

        JsonNode first = api.lookUp(barcode);
        web.answer(FakeWeb.BEAUTY, 500, "");
        web.answer(FakeWeb.FOOD, 200, BarcodeFixtures.read("off-found-100g"));

        assertThat(attempts(first)).containsExactly(FOOD + ":HTTP_ERROR", BEAUTY + ":FOUND");
        assertThat(attempts(api.lookUp(newBarcode()))).containsExactly(FOOD + ":FOUND");
    }

    @Test // FM-BC-3, D34 (d)
    void whenEveryServiceFails_theAnswerSaysSoAndIsNotKept() throws Exception {
        String barcode = newBarcode();

        JsonNode failed = api.lookUp(barcode);
        web.answer(FakeWeb.FOOD, 200, BarcodeFixtures.read("off-found-100g"));

        assertThat(failed.get("status").asString()).isEqualTo("UNAVAILABLE");
        assertThat(attempts(failed)).containsExactly(FOOD + ":HTTP_ERROR", BEAUTY + ":HTTP_ERROR",
                PRODUCTS + ":HTTP_ERROR", PET_FOOD + ":HTTP_ERROR");
        assertThat(api.lookUp(barcode).get("status").asString()).isEqualTo("FOUND");
    }

    @Test // D34 (c): the whole family pauses
    void afterTooManyRequests_theFamilyIsLeftAlone() throws Exception {
        web.answer(FakeWeb.FOOD, 429, "<html>", Map.of("Retry-After", "600"));

        JsonNode first = api.lookUp(newBarcode());
        JsonNode second = api.lookUp(newBarcode());

        assertThat(first.get("status").asString()).isEqualTo("UNAVAILABLE");
        assertThat(attempts(first)).containsExactly(FOOD + ":RATE_LIMITED");
        assertThat(attempts(second)).containsExactly(FOOD + ":RATE_LIMITED");
        assertThat(web.requests()).hasSize(1);
    }

    @Test // FM-BC-3, FM-BC-5: 15 requests per minute
    void theLimitOfTheFamily_isRespected() throws Exception {
        web.answer(FakeWeb.FOOD, 404, BarcodeFixtures.read("off-not-found"));

        for (int scan = 0; scan < 15; scan++) {
            assertThat(attempts(api.lookUp(newBarcode()))).containsExactly(FOOD + ":NOT_FOUND");
        }

        assertThat(attempts(api.lookUp(newBarcode()))).containsExactly(FOOD + ":RATE_LIMITED");
        assertThat(web.requests()).hasSize(15);
    }

    @Test // FM-BC-1
    void withoutActiveService_theAnswerSaysSo() throws Exception {
        deactivate(FOOD, BEAUTY, PRODUCTS, PET_FOOD);

        assertThat(api.lookUp(newBarcode()).get("status").asString()).isEqualTo("NO_SERVICE");
        assertThat(web.requests()).isEmpty();
    }

    @Test // FM-BC-3, FM-BC-5: the same barcode scanned several times at once costs one request of the 15
    void parallelLookups_allGetTheAnswerOfOneRequest() throws Exception {
        String barcode = newBarcode();
        web.answer(FakeWeb.FOOD, 200, BarcodeFixtures.read("off-found-100g"));
        web.holdRequestsUntil(() -> FakeWeb.waitingFor(search) == 5 || web.requests().size() > 1);

        assertThat(ParallelRequests.run(6, () -> api.lookUp(barcode).get("status").asString()))
                .containsOnly("FOUND");
        assertThat(attempts(api.lookUp(barcode))).containsExactly(FOOD + ":FOUND*");
        assertThat(web.requests()).hasSize(1);
    }

    @Test // FM-BC-3: different barcodes at once, every answer is kept
    void parallelLookupsOfDifferentBarcodes_areAllKept() throws Exception {
        List<String> barcodes = Stream.generate(LookupClient::newBarcode).limit(6).toList();
        web.answer(FakeWeb.FOOD, 200, BarcodeFixtures.read("off-found-100g"));

        ParallelRequests.run(barcodes.stream().<Callable<JsonNode>>map(barcode -> () -> api.lookUp(barcode))
                .toList());

        for (String barcode : barcodes) {
            assertThat(attempts(api.lookUp(barcode))).containsExactly(FOOD + ":FOUND*");
        }
    }

    @Test // D34 (e), FM-NU-2: per 100 g for a drink; the user is told and can correct it
    void theReferenceAmountOfTheService_isNamed() throws Exception {
        web.answer(FakeWeb.FOOD, 200, BarcodeFixtures.read("off-prepared"));

        JsonNode nutrition = api.lookUp(newBarcode()).get("suggestion").get("nutrition");

        assertThat(nutrition.get("reference").get("unit").get("abbreviation").asString()).isEqualTo("ml");
        assertThat(nutrition.get("statedReference").asString()).isEqualTo("PER_100_G");
    }

    @Test // Q-SEC-5: only who may create products
    void lookingUp_needsMasterDataWrite() throws Exception {
        api.get(LOOKUP + newBarcode(), READER, 403);

        assertThat(web.requests()).isEmpty();
    }
}
