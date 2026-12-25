package de.tiktak.grocman.label.api;

import static de.tiktak.grocman.label.api.LabelTestClient.LABELS;
import static de.tiktak.grocman.label.api.LabelTestClient.PRODUCTS;
import static de.tiktak.grocman.label.api.LabelTestClient.READER;
import static de.tiktak.grocman.label.api.LabelTestClient.body;
import static de.tiktak.grocman.label.api.LabelTestClient.id;
import static de.tiktak.grocman.label.api.LabelTestClient.item;
import static de.tiktak.grocman.label.api.LabelTestClient.with;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.label.domain.PrintedSheets;
import de.tiktak.grocman.masterdata.domain.UnitService;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.TestUsers;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import javax.imageio.ImageIO;
import org.assertj.core.data.Offset;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Batch print, its preview and the QR code of a product through the API (FM-QR-1, FM-QR-3, FM-QR-4, W27.2-W27.4). */
@IntegrationTest
class LabelsIT {

    private static final String PREVIEW = LABELS + "?preview=true";
    /** The preview rounds to 0.001 mm. */
    private static final Offset<Double> TOLERANCE = within(0.02);

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JsonMapper json;

    @Autowired
    private UnitService units;

    private LabelTestClient api;

    @BeforeEach
    void setUp() {
        api = new LabelTestClient(mvc, json, units);
    }

    private static Map<String, Object> print(JsonNode format, Object startPosition, Object... items) {
        return body("formatId", id(format), "startPosition", startPosition, "items", List.of(items));
    }

    @Test // FM-QR-3, FM-QR-4, W27.3: the preview says exactly what the PDF of the same request prints
    void preview_agreesWithThePdf() throws Exception {
        JsonNode format = api.createFormat("labelWidth", 60, "gapHorizontal", 4, "marginLeft", 9);
        JsonNode lentils = api.product("labelText", "Rote Linsen");
        JsonNode muesli = api.product("labelText",
                "Früchtemüsli mit gerösteten Haselnüssen, "
                + "getrockneten Äpfeln, Kokosraspeln, Mandeln, Honig und Zimt");
        Map<String, Object> request = print(format, 22, item(lentils, 2), item(muesli, 3));

        JsonNode preview = api.expect(api.post(PREVIEW, request, READER), 200);
        MockHttpServletResponse pdf = api.post(LABELS, request, READER);

        assertThat(pdf.getContentType()).isEqualTo(MediaType.APPLICATION_PDF_VALUE);
        List<PrintedSheets.Page> pages = PrintedSheets.read(pdf.getContentAsByteArray());
        assertThat(preview.get("totalLabels").asInt()).isEqualTo(5);
        assertThat(preview.get("sheets")).hasSize(2);
        assertThat(pages).hasSize(2);
        assertThat(preview.get("sheets").get(0).get("skipped").asInt()).isEqualTo(21);
        assertThat(preview.get("sheets").get(1).get("free").asInt()).isEqualTo(22);
        for (int sheet = 0; sheet < 2; sheet++) {
            assertSheet(preview, preview.get("sheets").get(sheet), pages.get(sheet));
        }
        List<String> cut = new ArrayList<>();
        preview.get("sheets").get(1).get("labels").get(0).get("lines").forEach(line ->
                cut.add(line.get("text").asString()));
        assertThat(cut).hasSize(2);
        assertThat(cut.getFirst()).startsWith("Früchtemüsli");
        assertThat(cut.getLast()).endsWith("…");
    }

    private static void assertSheet(JsonNode preview, JsonNode sheet, PrintedSheets.Page page) {
        int text = 0;
        for (int index = 0; index < sheet.get("labels").size(); index++) {
            JsonNode label = sheet.get("labels").get(index);
            int place = label.get("position").asInt() - 1;
            double x = 9 + place % 3 * 64;
            double y = 0.5 + place / 3 * 37;
            assertThat(page.codes().get(index).getX()).isCloseTo(x + preview.get("codeX").asDouble(), TOLERANCE);
            assertThat(page.codes().get(index).getY()).isCloseTo(y + preview.get("codeY").asDouble(), TOLERANCE);
            assertThat(page.codes().get(index).getWidth()).isCloseTo(preview.get("codeSize").asDouble(), TOLERANCE);
            for (JsonNode line : label.get("lines")) {
                PrintedSheets.Text printed = page.texts().get(text++);
                assertThat(printed.text()).isEqualTo(line.get("text").asString());
                assertThat(printed.x()).isCloseTo(x + line.get("x").asDouble(), TOLERANCE);
                assertThat(printed.baseline()).isCloseTo(y + line.get("baseline").asDouble(), TOLERANCE);
            }
        }
        assertThat(page.texts()).hasSize(text);
    }

    @Test // FM-QR-3, FM-P-8: without label text the name is printed, also of an inactive product
    void nameIsPrinted_whenThereIsNoLabelText() throws Exception {
        JsonNode product = api.product("name", "Dal " + System.nanoTime(), "active", false);
        Map<String, Object> request = body("formatId", id(api.createFormat()), "items", List.of(item(product, 1)));

        JsonNode label = api.expect(api.post(PREVIEW, request, READER), 200).get("sheets").get(0).get("labels")
                .get(0);

        assertThat(label.get("position").asInt()).as("without start position the first").isEqualTo(1);
        assertThat(id(product)).isEqualTo(label.get("productId").asLong());
        assertThat(label.get("lines").get(0).get("text")).isEqualTo(product.get("name"));
    }

    @Test // FM-QR-4: limits of the contract and unknown references
    void invalidRequests_areRefused() throws Exception {
        JsonNode format = api.createFormat();
        JsonNode product = api.product();
        api.expectViolations(api.post(LABELS, print(format, 0, item(product, 0), item(product, 501)), READER),
                "startPosition:MIN", "items[0].copies:MIN", "items[1].copies:MAX");
        api.expectViolations(api.post(LABELS, print(format, 1), READER), "items:SIZE");
        api.expectViolations(api.post(LABELS, body("formatId", id(format), "items",
                Collections.nCopies(501, item(product, 1))), READER), "items:SIZE");
        api.expectViolations(api.post(LABELS, print(format, 1, item(product, 500), item(product, 500),
                item(product, 500), item(product, 500), item(product, 1)), READER), "items:TOO_MANY_LABELS");
        api.expectViolations(api.post(PREVIEW, print(format, 25, body("productId", 0, "copies", 1)), READER),
                "startPosition:MAX", "items[0].productId:UNKNOWN_ID");
        api.expectViolations(api.post(LABELS, print(api.createFormat("active", false), 1, item(product, 1)), READER),
                "formatId:REFERENCE_INACTIVE");
        api.expectViolations(api.post(LABELS, body("formatId", 0, "items", List.of(item(product, 1))), READER),
                "formatId:UNKNOWN_ID");
    }

    @Test // FM-QR-1: as SVG and PNG, content from the id
    void qrCode_ofAProduct() throws Exception {
        JsonNode product = api.product();
        String path = PRODUCTS + "/" + id(product) + "/qr-code";

        MockHttpServletResponse svg = api.get(path, READER);
        MockHttpServletResponse png = api.get(path + "?format=png", READER);

        assertThat(svg.getContentType()).isEqualTo("image/svg+xml");
        assertThat(new String(svg.getContentAsByteArray(), StandardCharsets.UTF_8)).startsWith("<svg ");
        assertThat(png.getContentType()).isEqualTo(MediaType.IMAGE_PNG_VALUE);
        assertThat(PrintedSheets.decode(ImageIO.read(new ByteArrayInputStream(png.getContentAsByteArray()))).getText())
                .isEqualTo("grocman:p:" + id(product));
        api.expectViolations(api.get(path + "?format=gif", READER), "format:VALUE_NOT_ALLOWED");
        api.expectProblem(api.get(PRODUCTS + "/0/qr-code", READER), 404, ErrorCodes.NOT_FOUND);
    }

    @Test // Q-SEC-5
    void permissions() throws Exception {
        RequestPostProcessor other = TestUsers.withPermissions(Permission.STOCK_BOOK);
        Map<String, Object> request = body("formatId", 1, "items", List.of(body("productId", 1, "copies", 1)));
        assertThat(api.post(LABELS, request, other).getStatus()).isEqualTo(403);
        assertThat(api.get(PRODUCTS + "/1/qr-code", other).getStatus()).isEqualTo(403);
        assertThat(api.get("/api/v1/scan?code=1", other).getStatus()).isEqualTo(403);
        assertThat(api.get(LABELS + "/print-list", other).getStatus()).isEqualTo(403);
    }

    @Test // W04.8: the product page previews a label text before it is saved; a real print refuses it
    void unsavedLabelText_isPreviewed() throws Exception {
        JsonNode product = api.product("labelText", "Stored");
        JsonNode format = api.createFormat();
        Map<String, Object> request = print(format, 1, with(item(product, 1), "labelText", "Not saved yet"));

        JsonNode line = api.expect(api.post(PREVIEW, request, READER), 200).get("sheets").get(0).get("labels").get(0)
                .get("lines").get(0);

        assertThat(line.get("text").asString()).isEqualTo("Not saved yet");
        assertThat(line.get("rightToLeft").asBoolean()).isFalse();
        api.expectViolations(api.post(LABELS, request, READER), "items[0].labelText:LABEL_TEXT_UNSAVED");
        api.expectViolations(api.post(PREVIEW, print(format, 1, with(item(product, 1), "labelText", "a\tb"),
                with(item(product, 1), "labelText", "x".repeat(101))), READER),
                "items[0].labelText:TEXT_NOT_SINGLE_LINE", "items[1].labelText:TEXT_TOO_LONG");
        assertThat(api.expect(api.get(PRODUCTS + "/" + id(product), READER), 200).get("labelText").asString())
                .isEqualTo("Stored");
    }

    @Test // FM-QR-3: the preview has the text in reading order and names the direction; the PDF has it as on paper
    void rightToLeftText_isPreviewedInReadingOrder() throws Exception {
        Map<String, Object> request = print(api.createFormat(), 1, item(api.product("labelText", "חלב 500"), 1));

        JsonNode line = api.expect(api.post(PREVIEW, request, READER), 200).get("sheets").get(0).get("labels").get(0)
                .get("lines").get(0);

        assertThat(line.get("text").asString()).isEqualTo("חלב 500");
        assertThat(line.get("rightToLeft").asBoolean()).isTrue();
        assertThat(PrintedSheets.read(api.post(LABELS, request, READER).getContentAsByteArray()).getFirst().texts()
                .getFirst().text()).isEqualTo("500 בלח");
    }
}
