package de.tiktak.grocman.barcode.api;

import static de.tiktak.grocman.barcode.api.LookupClient.PRODUCTS;
import static de.tiktak.grocman.barcode.api.LookupClient.READER;
import static de.tiktak.grocman.barcode.api.LookupClient.WRITER;
import static de.tiktak.grocman.barcode.api.LookupClient.body;
import static de.tiktak.grocman.barcode.api.LookupClient.errors;
import static de.tiktak.grocman.barcode.api.LookupClient.newBarcode;
import static de.tiktak.grocman.barcode.api.LookupClient.unique;
import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.barcode.domain.BarcodeFixtures;
import de.tiktak.grocman.barcode.domain.FakeWeb;
import de.tiktak.grocman.file.domain.FileService;
import de.tiktak.grocman.masterdata.domain.TestImages;
import de.tiktak.grocman.masterdata.domain.UnitService;
import de.tiktak.grocman.testsupport.IntegrationTest;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** FM-P-9, D34 (b), (g): the picture of a suggestion and the origin of what was taken over. */
@IntegrationTest
@Import(FakeWeb.class)
class ProductLookupApiIT {

    private static final String PICTURES = "images.openfoodfacts.org";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JsonMapper json;

    @Autowired
    private UnitService units;

    @Autowired
    private FileService files;

    @Autowired
    private FakeWeb web;

    private LookupClient api;
    private String barcode;
    private JsonNode product;
    private String path;

    @BeforeEach
    void createProduct() throws Exception {
        web.reset();
        api = new LookupClient(mvc, json, units);
        barcode = newBarcode();
        product = api.product(unique("Taken over"), barcode);
        path = PRODUCTS + product.get("id").asLong();
        web.answer(FakeWeb.FOOD, 200, BarcodeFixtures.read("off-found-100g"));
    }

    private JsonNode takePicture(int status) throws Exception {
        long version = api.get(path, READER, 200).get("version").asLong();
        return api.put(path + "/lookup-picture", body("code", barcode, "version", version), WRITER, status);
    }

    private JsonNode sources() throws Exception {
        return api.get(path + "/lookup-sources", READER, 200).get("content");
    }

    @Test // FM-P-9, D34 (b), (g): copied, scaled, from the address of the service, with its origin
    void thePicture_isCopiedWithItsOrigin() throws Exception {
        web.answer(PICTURES, TestImages.jpeg(2000, 1000));

        JsonNode answer = takePicture(200);

        JsonNode stored = api.get(path, READER, 200);
        assertThat(stored.get("pictureFileId").asLong()).isEqualTo(answer.get("pictureFileId").asLong());
        assertThat(stored.get("version").asLong()).isEqualTo(answer.get("version").asLong());
        assertThat(files.exists(answer.get("pictureFileId").asLong())).isTrue();
        assertThat(web.requests().getLast().address())
                .hasToString("https://images.openfoodfacts.org/images/products/400/041/702/5005/front_de.169.400.jpg");
        assertThat(web.requests().getLast().headers()).containsOnlyKeys("User-Agent");
        assertThat(sources()).singleElement().satisfies(source -> {
            assertThat(source.get("part").asString()).isEqualTo("PICTURE");
            assertThat(source.get("service").asString()).isEqualTo("Open Food Facts");
            assertThat(source.get("licence").get("name").asString()).isEqualTo("CC BY-SA 3.0");
        });
    }

    @Test // D34 (b): taken over again, the old file and its origin are gone
    void thePicture_canBeTakenOverAgain() throws Exception {
        web.answer(PICTURES, TestImages.jpeg(100, 100));

        long first = takePicture(200).get("pictureFileId").asLong();
        long second = takePicture(200).get("pictureFileId").asLong();

        assertThat(files.exists(first)).isFalse();
        assertThat(files.exists(second)).isTrue();
        assertThat(sources()).hasSize(1);
    }

    @Test // D34 (b): another picture has another origin
    void removingThePicture_removesItsOrigin() throws Exception {
        web.answer(PICTURES, TestImages.jpeg(100, 100));
        long version = takePicture(200).get("version").asLong();
        api.put(path + "/lookup-source", body("code", barcode), WRITER, 200);

        api.delete(path + "/picture?version=" + version, WRITER, 200);

        assertThat(sources()).singleElement()
                .satisfies(source -> assertThat(source.get("part").asString()).isEqualTo("DATA"));
    }

    @Test // D34 (b)
    void theOriginOfTheData_isRecordedOnceAndGoesWithTheProduct() throws Exception {
        api.put(path + "/lookup-source", body("code", barcode), WRITER, 200);
        JsonNode source = api.put(path + "/lookup-source", body("code", barcode), WRITER, 200).get("content").get(0);

        assertThat(source.get("part").asString()).isEqualTo("DATA");
        assertThat(source.get("barcode").asString()).isEqualTo(barcode);
        assertThat(source.get("productAddress").asString())
                .isEqualTo("https://world.openfoodfacts.org/product/4000417025005");
        assertThat(source.get("licence").get("address").asString()).startsWith("https://opendatacommons.org/");
        assertThat(sources()).hasSize(1);
        assertThat(web.requests()).hasSize(1);

        api.delete(path + "?version=" + api.get(path, READER, 200).get("version").asLong(), WRITER, 204);
        api.get(path + "/lookup-sources", READER, 404);
    }

    @Test // D34 (b), W04.7: the origin goes with the data, not with the picture; a copy has no barcode
    void theOriginOfTheData_goesWithACopy() throws Exception {
        web.answer(PICTURES, TestImages.jpeg(100, 100));
        takePicture(200);
        JsonNode original = api.put(path + "/lookup-source", body("code", barcode), WRITER, 200).get("content").get(0);
        JsonNode copy = api.product(unique("Copy"), "X" + newBarcode());
        String copyPath = PRODUCTS + copy.get("id").asLong();
        int requests = web.requests().size();

        JsonNode answer = api.put(copyPath + "/lookup-source", body("fromProductId", product.get("id").asLong()),
                WRITER, 200);

        assertThat(answer).isEqualTo(api.get(copyPath + "/lookup-sources", READER, 200));
        assertThat(answer.get("content")).singleElement().satisfies(source -> {
            for (String property : List.of("part", "barcode", "service", "productAddress", "licence")) {
                assertThat(source.get(property)).as(property).isEqualTo(original.get(property));
            }
        });
        assertThat(sources()).hasSize(2);
        assertThat(web.requests()).hasSize(requests);
    }

    @Test // D34 (b), W04.7: an inactive product can be copied, so its origin goes along
    void theOriginOfAnInactiveProduct_goesWithACopy() throws Exception {
        String code = newBarcode();
        JsonNode inactive = api.post("/api/v1/products", body("name", unique("Inactive"), "active", false,
                "stockUnitId", product.get("stockUnit").get("id").asLong(), "barcodes",
                List.of(body("barcode", code))), WRITER, 201);
        long source = inactive.get("id").asLong();
        api.put(PRODUCTS + source + "/lookup-source", body("code", code), WRITER, 200);
        long copy = api.product(unique("Copy"), newBarcode()).get("id").asLong();

        JsonNode answer = api.put(PRODUCTS + copy + "/lookup-source",
                body("fromProductId", source), WRITER, 200);

        assertThat(inactive.get("active").asBoolean()).isFalse();
        assertThat(answer.get("content")).singleElement()
                .satisfies(origin -> assertThat(origin.get("barcode").asString()).isEqualTo(code));
    }

    @Test // D34 (b): nothing to take over, nothing lost
    void aProductWithoutOrigin_leavesThatOfTheCopy() throws Exception {
        api.put(path + "/lookup-source", body("code", barcode), WRITER, 200);
        long other = api.product(unique("Other"), newBarcode()).get("id").asLong();

        JsonNode answer = api.put(path + "/lookup-source", body("fromProductId", other), WRITER, 200);
        JsonNode itself = api.put(path + "/lookup-source", body("fromProductId", product.get("id").asLong()), WRITER,
                200);

        assertThat(answer.get("content")).hasSize(1);
        assertThat(itself).isEqualTo(answer);
        assertThat(api.put(PRODUCTS + other + "/lookup-source", body("fromProductId", other), WRITER, 200)
                .get("content")).isEmpty();
    }

    @Test
    void theOrigin_isNamedExactlyOnce() throws Exception {
        assertThat(errors(api.put(path + "/lookup-source", body(), WRITER, 400))).containsExactly("code:REQUIRED");
        assertThat(errors(api.put(path + "/lookup-source", body("code", barcode, "fromProductId", 1), WRITER, 400)))
                .containsExactly("fromProductId:INVALID");
        assertThat(errors(api.put(path + "/lookup-source", body("fromProductId", 999_999_999), WRITER, 400)))
                .containsExactly("fromProductId:UNKNOWN_ID");
        api.put(PRODUCTS + "999999999/lookup-source", body("fromProductId", product.get("id").asLong()), WRITER, 404);
    }

    @Test // FM-P-9: only what the lookup of a barcode of this product returned
    void aBarcodeOfAnotherProduct_isRefused() throws Exception {
        String other = newBarcode();
        api.product(unique("Other"), other);

        assertThat(errors(api.put(path + "/lookup-picture", body("code", other, "version", 0), WRITER, 400)))
                .containsExactly("code:BARCODE_NOT_OF_PRODUCT");
        assertThat(errors(api.put(path + "/lookup-source", body("code", newBarcode()), WRITER, 400)))
                .containsExactly("code:BARCODE_NOT_OF_PRODUCT");
        assertThat(web.requests()).isEmpty();
    }

    @Test // FM-BC-4
    void aCodeThatIsNoArticleNumber_isRefused() throws Exception {
        String code = "X" + barcode;
        api.post(path + "/barcodes", body("barcode", code), WRITER, 201);

        assertThat(errors(api.put(path + "/lookup-source", body("code", code), WRITER, 400)))
                .containsExactly("code:BARCODE_NOT_SEARCHABLE");
    }

    @Test // D34 (g): only the picture servers of the service
    void aPictureOnAnotherServer_isNotLoaded() throws Exception {
        web.answer(FakeWeb.FOOD, 200, BarcodeFixtures.read("off-found-100g").replace(PICTURES, "evil.example.org"));

        assertThat(takePicture(422).get("code").asString()).isEqualTo("LOOKUP_PICTURE_NOT_LOADED");
        assertThat(web.hosts()).containsExactly(FakeWeb.FOOD);
    }

    @Test
    void aMissingPicture_isNoPicture() throws Exception {
        web.answer(PICTURES, 404, "gone");

        assertThat(takePicture(422).get("code").asString()).isEqualTo("LOOKUP_PICTURE_NOT_LOADED");
    }

    @Test // FM-P-9: the same checks as for an upload
    void somethingElseThanAPicture_isRefused() throws Exception {
        web.answer(PICTURES, 200, "<svg xmlns='http://www.w3.org/2000/svg'/>");

        assertThat(takePicture(422).get("code").asString()).isEqualTo("LOOKUP_PICTURE_UNUSABLE");
        assertThat(sources()).isEmpty();
    }

    @Test
    void aProductTheServiceHasNoPictureOf_getsNone() throws Exception {
        web.answer(FakeWeb.FOOD, 200, "{\"product\": {\"product_name\": \"Plain\"}}");

        assertThat(takePicture(422).get("code").asString()).isEqualTo("LOOKUP_WITHOUT_PICTURE");
    }

    @Test
    void aBarcodeNoServiceKnows_givesNothing() throws Exception {
        web.answer(FakeWeb.FOOD, 404, BarcodeFixtures.read("off-not-found"));

        assertThat(takePicture(422).get("code").asString()).isEqualTo("LOOKUP_NOT_FOUND");
    }

    @Test // API-C-6: neither picture nor origin is stored
    void anOutdatedVersion_isAConflict() throws Exception {
        web.answer(PICTURES, TestImages.jpeg(100, 100));

        assertThat(api.put(path + "/lookup-picture", body("code", barcode, "version", 99), WRITER, 409).get("code")
                .asString()).isEqualTo("CONCURRENT_MODIFICATION");
        assertThat(errors(api.put(path + "/lookup-picture", body("code", barcode), WRITER, 400)))
                .containsExactly("version:REQUIRED");
        assertThat(sources()).isEmpty();
    }

    @Test // Q-SEC-5
    void takingOver_needsMasterDataWrite() throws Exception {
        api.put(path + "/lookup-picture", body("code", barcode, "version", 0), READER, 403);
        api.put(path + "/lookup-source", body("code", barcode), READER, 403);
        api.get(path + "/lookup-sources", LookupClient.ADMIN, 403);
        api.put(PRODUCTS + "999999999/lookup-source", body("code", barcode), WRITER, 404);
    }
}
