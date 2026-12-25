package de.tiktak.grocman.barcode.domain;

import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.barcode.domain.LookupOutcome.Elsewhere;
import de.tiktak.grocman.barcode.domain.LookupOutcome.Failed;
import de.tiktak.grocman.barcode.domain.LookupOutcome.Found;
import de.tiktak.grocman.barcode.domain.LookupOutcome.NotFound;
import de.tiktak.grocman.common.json.ExternalJson;
import de.tiktak.grocman.common.text.MessageResolver;
import de.tiktak.grocman.masterdata.domain.NutritionValues;
import de.tiktak.grocman.testsupport.MutableClock;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mockito;

/** FM-BC-5, D33, D34: the answers of the Open Food Facts family, with recorded ones. */
class OpenFactsProviderTest {

    private static final ProviderAccess ACCESS = new ProviderAccess("GrocMan/1.0 (https://example.org)",
            Duration.ofSeconds(3), null);

    private final List<WebCall> requests = new ArrayList<>();
    private WebAnswer answer;

    private LookupOutcome lookUp(OpenFactsDatabase database, String barcode, int status, String body,
            @Nullable String retryAfter) {
        answer = new WebAnswer(status, body.getBytes(StandardCharsets.UTF_8), retryAfter);
        MessageResolver languages = Mockito.mock(MessageResolver.class);
        Mockito.when(languages.defaultLocale()).thenReturn(Locale.GERMAN);
        ServiceRequests service = new ServiceRequests(request -> {
            requests.add(request);
            return answer;
        }, new ExternalJson(), new MutableClock(Instant.parse("2026-12-23T10:00:00Z")));
        return new OpenFactsProvider(database, service, languages).lookup(barcode, ACCESS).outcome();
    }

    private LookupOutcome lookUp(String barcode, int status, String fixture) {
        return lookUp(OpenFactsDatabase.FOOD, barcode, status, BarcodeFixtures.read(fixture), null);
    }

    private ServiceProduct found(String barcode, String fixture) {
        return ((Found) lookUp(barcode, 200, fixture)).product();
    }

    private static NutritionValues values(String... values) {
        BigDecimal[] numbers = new BigDecimal[values.length];
        for (int index = 0; index < values.length; index++) {
            numbers[index] = values[index] == null ? null : new BigDecimal(values[index]);
        }
        return new NutritionValues(numbers[0], numbers[1], numbers[2], numbers[3], numbers[4], numbers[5], numbers[6],
                numbers[7]);
    }

    @Test // D34 (a), (e): version of the interface, needed fields only, User-Agent, nothing about the installation
    void theRequest_namesVersionFieldsAndApplication() {
        lookUp(BarcodeFixtures.NOT_FOUND, 404, "off-not-found");

        WebCall request = requests.getFirst();
        assertThat(request.address().toString()).startsWith(
                "https://world.openfoodfacts.org/api/v3.6/product/4099512736480?fields=code,product_name,")
                .endsWith("&lc=de");
        assertThat(request.headers()).containsOnlyKeys("User-Agent", "Accept")
                .containsEntry("User-Agent", "GrocMan/1.0 (https://example.org)");
        assertThat(request.scope()).isEqualTo(NetworkScope.PUBLIC);
        assertThat(request.timeout()).isEqualTo(Duration.ofSeconds(3));
    }

    @Test // D34 (f): an entry without any name is as good as none
    void aProductWithoutName_isNotFound() {
        assertThat(lookUp(BarcodeFixtures.ANY, 200, "off-without-name")).isInstanceOf(NotFound.class);
    }

    @Test
    void anUnknownBarcode_isNotFound() {
        assertThat(lookUp(BarcodeFixtures.NOT_FOUND, 404, "off-not-found")).isInstanceOf(NotFound.class);
    }

    @Test // D34 (c)
    void aBarcodeOfAnotherDatabase_leadsThere() {
        assertThat(lookUp(BarcodeFixtures.BEAUTY, 404, "off-elsewhere-beauty"))
                .isEqualTo(new Elsewhere("openBeautyFacts"));
    }

    @Test
    void aBarcodeOfAnUnknownProductType_isNotFound() {
        String body = BarcodeFixtures.read("off-elsewhere-beauty").replace("\"beauty\"", "\"vehicle\"");

        assertThat(lookUp(OpenFactsDatabase.FOOD, BarcodeFixtures.BEAUTY, 404, body, null))
                .isInstanceOf(NotFound.class);
    }

    @Test // D34 (e), FM-NU-3: estimated, approximate, negative, absurd values and other units are dropped; kcal from kJ
    void incompleteData_givesWhatIsUsable() {
        ServiceProduct product = found(BarcodeFixtures.ANY, "off-incomplete");

        assertThat(product.name()).isEqualTo("Knusper müsli");
        assertThat(product.brand()).isNull();
        assertThat(product.content()).isEqualTo("etwa eine Packung");
        assertThat(product.categories()).isEmpty();
        assertThat(product.pictureAddress()).isNull();
        assertThat(product.nutrition()).isEqualTo(new ServiceNutrition(false, StatedReference.PER_100_G,
                values("239.0", null, null, null, null, null, null, null)));
    }

    @ParameterizedTest // nothing but plain product data is taken from the other databases
    @CsvSource({"BEAUTY", "PRODUCTS", "PET_FOOD"})
    void onlyTheFoodDatabase_hasNutrition(OpenFactsDatabase database) {
        Found found = (Found) lookUp(database, BarcodeFixtures.FOUND, 200, BarcodeFixtures.read("off-found-100g"),
                null);

        assertThat(found.product().nutrition()).isNull();
    }

    @ParameterizedTest
    @CsvSource({"500, HTTP_ERROR", "400, HTTP_ERROR", "301, REDIRECTED", "403, ACCESS_DENIED", "401, ACCESS_DENIED"})
    void anotherStatus_isAFailure(int status, LookupFailure reason) {
        assertThat(lookUp(OpenFactsDatabase.FOOD, BarcodeFixtures.ANY, status, "<html>", null))
                .isEqualTo(new Failed(reason));
    }

    @ParameterizedTest // D34 (d): a 404 of a proxy or a changed interface is no "not found"
    @CsvSource(delimiter = '|', textBlock = """
            404 | <html>not here</html>
            404 | {}
            200 | {}
            200 | not json
            200 | ''
            """)
    void anUnreadableAnswer_isAFailure(int status, String body) {
        assertThat(lookUp(OpenFactsDatabase.FOOD, BarcodeFixtures.ANY, status, body, null))
                .isEqualTo(new Failed(LookupFailure.NOT_READABLE));
    }

    @ParameterizedTest // D34 (c)
    @CsvSource(delimiter = '|', nullValues = "-", textBlock = """
            429 | -                             | 60
            503 | 120                           | 120
            429 | 999999                        | 3600
            429 | 0                             | 60
            429 | soon                          | 60
            429 | Wed, 23 Dec 2026 10:10:00 GMT | 600
            429 | Wed, 23 Dec 2026 09:00:00 GMT | 60
            """)
    void aLimit_namesAPause(int status, String retryAfter, int seconds) {
        assertThat(lookUp(OpenFactsDatabase.FOOD, BarcodeFixtures.ANY, status, "<html>", retryAfter))
                .isEqualTo(new Failed(LookupFailure.RATE_LIMITED, Duration.ofSeconds(seconds)));
    }

    @Test // FM-BC-2, FM-NU-1: name in the language of the installation, categories from the specific to the general
    void aProduct_isRead() {
        assertThat(found(BarcodeFixtures.FOUND, "off-found-100g")).isEqualTo(new ServiceProduct("Marzipan",
                "Ritter Sport", "100g",
                List.of("Schokoladen", "Kakao und Kakaoprodukte", "Süßer Snack", "Imbiss"),
                new ServiceNutrition(false, StatedReference.PER_100_G,
                        values("496", "27", "11", "52", "51", "6.2", "7", "0.01")),
                "https://images.openfoodfacts.org/images/products/400/041/702/5005/front_de.169.400.jpg",
                "https://world.openfoodfacts.org/product/4000417025005"));
    }

    @Test // D34 (e): the reference amount of a drink is 100 ml; energy, stated in kJ only, becomes kcal
    void aDrink_hasValuesPer100Millilitres() {
        ServiceProduct product = found(BarcodeFixtures.DRINK, "off-found-drink");

        assertThat(product.content()).isEqualTo("330 ml");
        assertThat(product.nutrition()).isEqualTo(new ServiceNutrition(true, StatedReference.PER_100_ML,
                values("43.0", "0", "0", "10.6", "10.6", null, "0", "0")));
    }

    @Test // D34 (e)
    void theOldNutritionForm_isReadToo() {
        ServiceProduct product = found(BarcodeFixtures.OLD_NUTRITION, "off-found-old-nutrition");

        assertThat(product.name()).isEqualTo("Nutella");
        assertThat(product.nutrition()).isEqualTo(new ServiceNutrition(false, null,
                values("539", "30.9", "10.6", "57.5", "56.3", "0", "6.3", "0.107")));
    }

    @Test // D34 (e): what the package states for the prepared product is not what is in it
    void valuesOfThePreparedProduct_areNotTakenOver() {
        ServiceProduct product = found(BarcodeFixtures.DRINK, "off-prepared");

        assertThat(product.nutrition()).isEqualTo(new ServiceNutrition(true, StatedReference.PER_100_G,
                values("44", "0", "0", "10.9", "10.9", null, "0", "0")));
        assertThat(((Found) lookUp(OpenFactsDatabase.FOOD, BarcodeFixtures.DRINK, 200, BarcodeFixtures
                .read("off-prepared").replace("as_sold", "prepared"), null)).product().nutrition()).isNull();
    }

    @ParameterizedTest // FM-BC-2: the service writes 0 when it could not calculate the content
    @CsvSource({"0", "0.0", "0.001"})
    void aCalculatedContentOfZero_isNone(String calculated) {
        assertThat(content("\"product_quantity_unit\": \"g\", \"product_quantity\": " + calculated)).isNull();
    }

    private @Nullable String content(String properties) {
        return ((Found) lookUp(OpenFactsDatabase.FOOD, BarcodeFixtures.ANY, 200,
                "{\"product\": {\"product_name\": \"Rice\", " + properties + "}}", null)).product().content();
    }

    @ParameterizedTest // FM-BC-2, W05.3: the amount comes from the text of the package, whatever the service calculated
    @CsvSource(delimiter = '|', nullValues = "-", textBlock = """
            100 g x 4             | 100    | 400
            1/2 l                 | 2000   | -
            ca. 500 g             | 500    | -
            1.000 g               | 1      | -
            2 Packungen à 250 g   | 250    | -
            400-500 g             | 500    | -
            eine Packung          | 300    | -
            500 g                 | 0      | 500
            """)
    void theTextOfThePackage_decides(String quantity, String calculated, @Nullable BigDecimal amount) {
        String recorded = BarcodeFixtures.read("off-found-100g");
        assertThat(recorded).contains("\"quantity\":\"100g\"", "\"product_quantity\":100,");
        String content = ((Found) lookUp(OpenFactsDatabase.FOOD, BarcodeFixtures.FOUND, 200,
                recorded.replace("\"quantity\":\"100g\"", "\"quantity\":\"" + quantity + "\"")
                        .replace("\"product_quantity\":100,", "\"product_quantity\":" + calculated + ","), null))
                .product().content();

        assertThat(content).isEqualTo(quantity);
        assertThat(ContentText.read(content).map(ContentText.Content::amount).orElse(null)).isEqualTo(amount);
    }

    @ParameterizedTest // FM-BC-2: without a text the calculated content is all there is
    @CsvSource({"453.592, 453.59 g", "'\"500\"', 500 g", "1000, 1000 g"})
    void withoutText_theCalculatedContentCounts(String calculated, String content) {
        String numbers = "\"product_quantity_unit\": \"g\", \"product_quantity\": " + calculated;

        assertThat(content(numbers)).isEqualTo(content);
        assertThat(content("\"quantity\": \" \", " + numbers)).isEqualTo(content);
        assertThat(ContentText.read(content)).isPresent();
    }
}
