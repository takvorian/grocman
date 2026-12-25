package de.tiktak.grocman.label.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.google.zxing.Result;
import com.google.zxing.ResultMetadataType;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.NotFoundException;
import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.label.persistence.LabelFormatRepository;
import de.tiktak.grocman.masterdata.domain.ProductLabel;
import de.tiktak.grocman.masterdata.domain.ProductLookup;
import java.awt.Color;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.math.BigDecimal;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.stream.Collectors;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.assertj.core.data.Offset;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

/** Batch print and test page, read back from the PDF in millimetres (FM-QR-3 to FM-QR-6, W27.2 to W27.4). */
class LabelPrintServiceTest {

    /** Well below what a printer can place. */
    private static final Offset<Double> TOLERANCE = within(0.01);
    private static final long FORMAT = 5;
    private static final long LENTILS = 1;
    private static final long MUESLI = 20_000;
    private static final long PEAS = 3;
    /** "Shalom" with all its points. */
    private static final String POINTED = "ש\u05B8\u05C1לו\u05B9ם";

    private final LabelFormatRepository formats = mock();
    private final ProductLookup products = mock();
    private final LabelFont font = new LabelFont();
    private final LabelPrintService prints = new LabelPrintService(formats, products, font, new LabelPdf(font));
    private final Map<Long, ProductLabel> known = new HashMap<>();

    @BeforeEach
    void products() {
        add(LENTILS, "Rote Linsen", null);
        add(MUESLI, "Früchtemüsli", "Knuspriges Früchtemüsli mit gerösteten Haselnüssen, "
                + "getrockneten Äpfeln, Kokosraspeln, Sonnenblumenkernen und Honig (500 g)");
        add(PEAS, "Kichererbsen, getrocknet", "Kichererbsen getr.");
        when(products.findLabels(anyCollection())).thenAnswer(call -> call.<Collection<Long>>getArgument(0).stream()
                .distinct().filter(known::containsKey).collect(Collectors.toMap(id -> id, known::get)));
    }

    private void add(long id, String name, String labelText) {
        known.put(id, new ProductLabel(id, 0, name, labelText, true));
    }

    private void use(LabelSpec spec) {
        use(spec, true);
    }

    private void use(LabelSpec spec, boolean active) {
        when(formats.findById(FORMAT)).thenReturn(Optional.of(
                LabelFormat.ofUser(new LabelFormatDraft("Test", spec, active))));
    }

    private static PrintItem item(long productId, int copies) {
        return new PrintItem(productId, copies);
    }

    private void assertRefused(int start, List<PrintItem> items, FieldViolation... expected) {
        assertThatThrownBy(() -> prints.plan(FORMAT, start, items)).isInstanceOfSatisfying(ValidationException.class,
                refused -> assertThat(refused.getViolations()).containsExactly(expected));
    }

    private static void assertRectangle(Rectangle2D actual, double x, double y, double width, double height) {
        assertThat(actual.getX()).isCloseTo(x, TOLERANCE);
        assertThat(actual.getY()).isCloseTo(y, TOLERANCE);
        assertThat(actual.getWidth()).isCloseTo(width, TOLERANCE);
        assertThat(actual.getHeight()).isCloseTo(height, TOLERANCE);
    }

    /** The PDF shows exactly the plan (and so the preview): every sheet, code and line of text at its place. */
    private static void assertPrinted(LabelPrint plan, List<PrintedSheets.Page> pages) {
        LabelGeometry geometry = new LabelGeometry(plan.spec());
        double codeSize = plan.spec().qrSize().doubleValue();
        assertThat(pages).hasSameSizeAs(plan.sheets());
        for (int sheet = 0; sheet < pages.size(); sheet++) {
            PrintedSheets.Page page = pages.get(sheet);
            assertThat(page.width()).isCloseTo(plan.spec().pageWidth().doubleValue(), TOLERANCE);
            assertThat(page.height()).isCloseTo(plan.spec().pageHeight().doubleValue(), TOLERANCE);
            List<LabelSheet.PlacedLabel> labels = plan.sheets().get(sheet).labels();
            assertThat(page.codes()).hasSameSizeAs(labels);
            assertThat(page.frames()).hasSize(plan.spec().showBorder() ? labels.size() : 0);
            int text = 0;
            for (int index = 0; index < labels.size(); index++) {
                double x = geometry.labelX(labels.get(index).position());
                double y = geometry.labelY(labels.get(index).position());
                assertRectangle(page.codes().get(index), x + plan.codeX(), y + plan.codeY(), codeSize, codeSize);
                if (plan.spec().showBorder()) {
                    assertRectangle(page.frames().get(index), x, y, plan.spec().labelWidth().doubleValue(),
                            plan.spec().labelHeight().doubleValue());
                }
                for (LabelLine line : labels.get(index).lines()) {
                    PrintedSheets.Text printed = page.texts().get(text++);
                    assertThat(printed.text()).isEqualTo(line.printed());
                    assertThat(printed.x()).isCloseTo(x + line.x(), TOLERANCE);
                    assertThat(printed.baseline()).isCloseTo(y + line.baseline(), TOLERANCE);
                    assertThat(printed.width()).isCloseTo(line.width(), within(0.05));
                    assertThat(printed.fontSize()).isCloseTo(plan.spec().fontSize().doubleValue(), TOLERANCE);
                    assertThat(printed.embedded()).isTrue();
                }
            }
            assertThat(page.texts()).hasSize(text);
        }
    }

    @ParameterizedTest // FM-QR-3 to FM-QR-6, W27.3: exact measures; codes readable with a free quiet zone
    @EnumSource(ShippedLabelFormat.class)
    void shippedFormats_printExactlyAndReadably(ShippedLabelFormat shipped) throws Exception {
        use(shipped.spec());
        List<PrintItem> items = List.of(item(LENTILS, 2), item(MUESLI, 2), item(PEAS, shipped.spec().labelsPerSheet()));

        byte[] pdf = prints.print(FORMAT, 2, items);

        List<PrintedSheets.Page> pages = PrintedSheets.read(pdf);
        assertPrinted(prints.plan(FORMAT, 2, items), pages);
        assertThat(pages).hasSize(2);
        BufferedImage firstPage = PrintedSheets.render(pdf, 0);
        for (int label : List.of(0, 2)) {
            Rectangle2D code = pages.getFirst().codes().get(label);
            assertThat(code.getWidth()).as("FM-QR-6").isGreaterThanOrEqualTo(12 - 0.001);
            // Quiet zone of 4 modules, reckoned with the modules of this code (21 or 25 per side), minus a pixel.
            double quietZone = code.getWidth() * 4 / (label == 0 ? 21 : 25);
            BufferedImage image = PrintedSheets.cut(firstPage, code, quietZone - 0.1);
            Result read = PrintedSheets.decode(image);
            assertThat(read.getText()).isEqualTo("grocman:p:" + (label == 0 ? LENTILS : MUESLI));
            assertThat(read.getResultMetadata()).containsEntry(ResultMetadataType.ERROR_CORRECTION_LEVEL, "M");
            assertWhiteBorder(image, (int) ((quietZone - 0.2) * 600 / 25.4));
        }
    }

    private static void assertWhiteBorder(BufferedImage image, int depth) {
        for (int along = 0; along < Math.min(image.getWidth(), image.getHeight()); along++) {
            for (int inside = 0; inside < depth; inside++) {
                assertThat(new int[] {image.getRGB(along, inside), image.getRGB(inside, along),
                    image.getRGB(along, image.getHeight() - 1 - inside),
                    image.getRGB(image.getWidth() - 1 - inside, along)}).containsOnly(Color.WHITE.getRGB());
            }
        }
    }

    @Test // FM-QR-4, W27.2, W27.3: start position on the first sheet only, sheet change, places left free
    void startPosition_andSheetChange() {
        use(TestFormats.A4_24);

        LabelPrint plan = prints.plan(FORMAT, 23, List.of(item(LENTILS, 1), item(PEAS, 25), item(MUESLI, 1)));

        assertThat(plan.totalLabels()).isEqualTo(27);
        assertThat(plan.sheets()).extracting(LabelSheet::number).containsExactly(1, 2, 3);
        assertThat(plan.sheets()).extracting(LabelSheet::skipped).containsExactly(22, 0, 0);
        assertThat(plan.sheets()).extracting(LabelSheet::free).containsExactly(0, 0, 23);
        assertThat(plan.sheets().getFirst().labels()).extracting(LabelSheet.PlacedLabel::position)
                .containsExactly(23, 24);
        assertThat(plan.sheets().getFirst().labels()).extracting(LabelSheet.PlacedLabel::productId)
                .containsExactly(LENTILS, PEAS);
        assertThat(plan.sheets().get(1).labels()).hasSize(24);
        assertThat(plan.sheets().getLast().labels()).singleElement().satisfies(last -> {
            assertThat(last.position()).isEqualTo(1);
            assertThat(last.productId()).isEqualTo(MUESLI);
        });
    }

    @Test // FM-QR-4: measured on paper: label 5 of the 70 × 37 sheet, code 20 mm, one centred line of 7 pt
    void measuresInMillimetres() throws IOException {
        use(TestFormats.A4_24);

        PrintedSheets.Page page = PrintedSheets.read(prints.print(FORMAT, 5, List.of(item(LENTILS, 1)))).getFirst();

        // Column 2, row 2: label from x = 70, y = 37.5; the code is centred, 4/21 of its size below the edge.
        assertRectangle(page.codes().getFirst(), 95, 37.5 + 3.810, 20, 20);
        PrintedSheets.Text text = page.texts().getFirst();
        assertThat(text.text()).isEqualTo("Rote Linsen");
        assertThat(text.x() + text.width() / 2).isCloseTo(105, within(0.03));
        assertThat(text.baseline()).isCloseTo(37.5 + 3.810 + 20 + 3.810 + 0.95 * 7 * 25.4 / 72, TOLERANCE);
    }

    @Test // FM-QR-3: label text before name, wrapped to the lines of the format, then cut with an ellipsis
    void text_isWrappedAndCut() {
        LabelSpec twoLines = ShippedLabelFormat.A4_52_5_X_29_7.spec();
        use(twoLines);

        List<LabelSheet.PlacedLabel> labels = prints.plan(FORMAT, 1, List.of(item(LENTILS, 1), item(PEAS, 1),
                item(MUESLI, 1))).sheets().getFirst().labels();

        assertThat(labels.get(0).lines()).extracting(LabelLine::text).containsExactly("Rote Linsen");
        assertThat(labels.get(1).lines()).extracting(LabelLine::text).containsExactly("Kichererbsen getr.");
        List<LabelLine> cut = labels.get(2).lines();
        assertThat(cut).hasSize(2);
        assertThat(cut.getFirst().text()).startsWith("Knuspriges Früchtemüsli").doesNotEndWith("…");
        assertThat(cut.getLast().text()).endsWith("…");
        double textWidth = new LabelGeometry(twoLines).textWidth();
        assertThat(cut).allSatisfy(line -> assertThat(line.width()).isLessThanOrEqualTo(textWidth));
    }

    @Test // FM-QR-3: ligatures stay off, so that the printed width is the measured one
    void ligatures_areNotUsed() throws IOException {
        add(PEAS, "Pfefferoni fünffach fiffig", null);
        use(TestFormats.A4_24);
        List<PrintItem> items = List.of(item(PEAS, 1));

        assertPrinted(prints.plan(FORMAT, 1, items), PrintedSheets.read(prints.print(FORMAT, 1, items)));
    }

    @Test // FM-QR-5, W27.4: the test page has the frames of all labels and nothing else, in every format
    void testPage_showsTheFramesOnly() throws IOException {
        LabelSpec spec = ShippedLabelFormat.A4_38_1_X_21_2.spec();
        use(spec, false);

        PrintedSheets.Page page = PrintedSheets.read(prints.testPage(FORMAT)).getFirst();

        assertThat(page.codes()).isEmpty();
        assertThat(page.texts()).isEmpty();
        assertThat(page.frames()).hasSize(65);
        assertRectangle(page.frames().getFirst(), 4.75, 10.7, 38.1, 21.2);
        assertRectangle(page.frames().get(1), 4.75 + 40.6, 10.7, 38.1, 21.2);
        assertRectangle(page.frames().getLast(), 4.75 + 4 * 40.6, 10.7 + 12 * 21.2, 38.1, 21.2);
        when(formats.findById(FORMAT)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> prints.testPage(FORMAT)).isInstanceOf(NotFoundException.class);
    }

    @Test // W27.4: the viewer is asked to print in actual size
    void document_asksForActualSize() throws IOException {
        use(TestFormats.A4_24);
        try (PDDocument document = Loader.loadPDF(prints.testPage(FORMAT))) {
            assertThat(document.getDocumentCatalog().getViewerPreferences().getPrintScaling()).isEqualTo("None");
        }
    }

    @Test // FM-QR-4: what cannot be printed is reported at its field
    void invalidPrints_areRefused() {
        use(TestFormats.A4_24);
        assertRefused(25, List.of(item(99, 1), item(LENTILS, 1), item(98, 1)),
                new FieldViolation("items[0].productId", ErrorCodes.FIELD_UNKNOWN_ID),
                new FieldViolation("items[2].productId", ErrorCodes.FIELD_UNKNOWN_ID),
                new FieldViolation("startPosition", ErrorCodes.FIELD_MAX, 24));
        List<PrintItem> most = List.of(item(LENTILS, 500), item(PEAS, 500), item(LENTILS, 500), item(PEAS, 500));
        assertThat(prints.plan(FORMAT, 24, most).totalLabels()).isEqualTo(2000);
        assertRefused(1, List.of(item(LENTILS, 500), item(PEAS, 500), item(LENTILS, 500), item(PEAS, 500),
                item(MUESLI, 1)), new FieldViolation("items", ErrorCodes.FIELD_TOO_MANY_LABELS, 2000));

        use(TestFormats.A4_24, false);
        assertRefused(1, most, new FieldViolation("formatId", ErrorCodes.FIELD_REFERENCE_INACTIVE));
        when(formats.findById(FORMAT)).thenReturn(Optional.empty());
        assertRefused(1, most, new FieldViolation("formatId", ErrorCodes.FIELD_UNKNOWN_ID));
    }

    @Test // FM-QR-3: Hebrew runs from the right on paper; wrapped, cut and previewed in reading order
    void rightToLeftText_isPrintedInVisualOrder() throws IOException {
        add(PEAS, "שלום עולם", null);
        add(MUESLI, "חלב טרי 500 (מהדרין) " + "עם הרבה מאוד מילים נוספות ".repeat(5), null);
        use(TestFormats.A4_24);
        List<PrintItem> items = List.of(item(PEAS, 1), item(MUESLI, 1));

        LabelPrint plan = prints.plan(FORMAT, 1, items);
        List<PrintedSheets.Page> pages = PrintedSheets.read(prints.print(FORMAT, 1, items));

        assertPrinted(plan, pages);
        assertThat(pages.getFirst().texts().getFirst().text()).isEqualTo("םלוע םולש");
        List<LabelLine> cut = plan.sheets().getFirst().labels().getLast().lines();
        assertThat(cut).hasSize(2).allMatch(LabelLine::rightToLeft);
        assertThat(cut.getFirst().text()).startsWith("חלב טרי 500 (מהדרין)");
        assertThat(cut.getFirst().printed()).endsWith("(ןירדהמ) 500 ירט בלח");
        assertThat(cut.getLast().text()).endsWith("…");
        assertThat(cut.getLast().printed()).startsWith("…");
        assertThat(plan.sheets().getFirst().labels().getFirst().lines().getFirst().text()).isEqualTo("שלום עולם");
    }

    /** All ink of the text of the labels, as drawn in the PDF, lies in the area for text of its label. */
    private void assertInkInside(LabelSpec spec, List<PrintItem> items) throws IOException {
        LabelGeometry geometry = new LabelGeometry(spec);
        List<LabelSheet> sheets = prints.plan(FORMAT, 1, items).sheets();
        List<PrintedSheets.Page> pages = PrintedSheets.read(prints.print(FORMAT, 1, items));
        for (int sheet = 0; sheet < pages.size(); sheet++) {
            List<Double> labels = sheets.get(sheet).labels().stream().flatMap(label -> label.lines().stream()
                    .map(line -> geometry.labelX(label.position()))).toList();
            List<PrintedSheets.Text> texts = pages.get(sheet).texts();
            assertThat(texts).hasSameSizeAs(labels);
            for (int index = 0; index < texts.size(); index++) {
                PrintedSheets.Text text = texts.get(index);
                double left = labels.get(index) + geometry.textX();
                assertThat(text.ink().getMinX()).as("%s: %s", spec, text).isGreaterThanOrEqualTo(left - 0.01);
                assertThat(text.ink().getMaxX()).as("%s: %s", spec, text)
                        .isLessThanOrEqualTo(left + geometry.textWidth() + 0.01);
            }
        }
    }

    @Test // FM-QR-3: each point stands over or under its letter, not beside it
    void hebrewPoints_standAtTheirLetter() throws IOException {
        add(PEAS, "ש\u05B8", null);
        add(LENTILS, "ש", null);
        use(TestFormats.A4_24);

        List<PrintedSheets.Text> texts = PrintedSheets.read(prints.print(FORMAT, 1,
                List.of(item(PEAS, 1), item(LENTILS, 1)))).getFirst().texts();

        Rectangle2D pointed = texts.getFirst().ink();
        Rectangle2D plain = texts.getLast().ink();
        assertThat(pointed.getWidth()).as("the point adds nothing to the side").isCloseTo(plain.getWidth(), TOLERANCE);
        assertThat(pointed.getMaxY()).as("but below").isGreaterThan(plain.getMaxY() + 0.1);
    }

    @ParameterizedTest // FM-QR-3: pointed Hebrew in the largest font of a label of 25 mm; a point wider than its letter
    @ValueSource(strings = {POINTED, "ו\u05B8ו\u05B8ו\u05B8ו\u05B8ו\u05B8ו\u05B8", "ا\u064Eل\u0651ح\u064E"})
    void marks_stayInTheAreaForText(String text) throws IOException {
        LabelSpec labels = TestFormats.label(TestFormats.grid(TestFormats.margins(TestFormats.A4_24, "5", "5"), 8, 4),
                "25", "70", "0", "0");
        LabelSpec largest = TestFormats.content(labels, "12", 2, "23", LabelLayout.TEXT_BELOW, false);
        LabelSpec tooLarge = TestFormats.content(labels, "12", 2, "23.1", LabelLayout.TEXT_BELOW, false);
        assertThat(new LabelGeometry(largest).violations(font)).isEmpty();
        assertThat(new LabelGeometry(tooLarge).violations(font)).isNotEmpty();
        add(PEAS, text, null);
        use(largest);

        assertInkInside(largest, List.of(item(PEAS, 9)));
    }

    @Test // FM-QR-3, W27.5: 72 pt on a label of 18 mm: refused when saved, and even then nothing beside the label
    void hugeFont_neverLeavesTheLabel() {
        LabelSpec labels = TestFormats.label(TestFormats.grid(TestFormats.margins(TestFormats.A4_24, "0.5", "6"), 11,
                4), "18", "60", "0", "0");
        LabelSpec huge = TestFormats.content(labels, "12", 1, "72", LabelLayout.TEXT_BELOW, false);
        assertThat(new LabelGeometry(huge).violations(font)).extracting(FieldViolation::code)
                .containsExactly(ErrorCodes.FIELD_LABEL_TOO_NARROW);
        add(LENTILS, "Weizenmehl", null);
        use(huge);

        assertLinesInside(prints.plan(FORMAT, 1, List.of(item(LENTILS, 1))));
    }

    @Test // FM-QR-3, W27.5: no line is wider than its area, in the shipped and in 2,000 random formats, valid or not
    void lines_stayInTheirArea() throws IOException {
        add(LENTILS, "W", null);
        add(MUESLI, "‱‱‱‱ WWWWWWWWWWWWWW Früchtemüsli חלב טרי ᙶᙶᙶ Ǆ 😴😴 mit Äpfeln", null);
        add(PEAS, "ו\u05B8 " + POINTED + " ح\u064Eل\u0651ا\u064E " + "ו\u05B8".repeat(40), null);
        List<PrintItem> items = List.of(item(LENTILS, 1), item(MUESLI, 1), item(PEAS, 1));
        for (ShippedLabelFormat shipped : ShippedLabelFormat.values()) {
            use(shipped.spec());
            assertLinesInside(prints.plan(FORMAT, 1, items));
            assertInkInside(shipped.spec(), items);
        }
        Random random = new Random(20_261_225);
        int valid = 0;
        for (int run = 0; run < 2000; run++) {
            LabelSpec spec = randomFormat(random);
            use(spec);
            LabelPrint plan = prints.plan(FORMAT, 1, items);
            assertLinesInside(plan);
            if (run % 10 == 0) {
                assertInkInside(spec, items);
            }
            if (new LabelGeometry(spec).violations(font).isEmpty()) {
                valid++;
                assertThat(plan.sheets()).flatExtracting(LabelSheet::labels)
                        .allSatisfy(label -> assertThat(label.lines()).as("%s", spec).isNotEmpty());
                assertThat(plan.sheets().getFirst().labels().getFirst().lines()).as("%s", spec)
                        .extracting(LabelLine::text).containsExactly("W");
            }
        }
        assertThat(valid).as("random formats that pass the check").isGreaterThan(200);
    }

    private static LabelSpec randomFormat(Random random) {
        LabelSpec grid = TestFormats.grid(TestFormats.A4_24, 1 + random.nextInt(3), 1 + random.nextInt(4));
        LabelSpec labels = TestFormats.label(grid, tenths(random, 180, 700), tenths(random, 180, 700), "0", "0");
        return TestFormats.content(labels, tenths(random, 120, 250), 1 + random.nextInt(3), tenths(random, 40, 400),
                random.nextBoolean() ? LabelLayout.TEXT_BELOW : LabelLayout.TEXT_BESIDE, false);
    }

    private static String tenths(Random random, int from, int to) {
        return BigDecimal.valueOf(random.nextInt(from, to), 1).toPlainString();
    }

    private static void assertLinesInside(LabelPrint plan) {
        LabelSpec spec = plan.spec();
        double textWidth = new LabelGeometry(spec).textWidth();
        double left = spec.layout() == LabelLayout.TEXT_BESIDE ? plan.codeX() + spec.qrSize().doubleValue() : 0;
        double right = spec.labelWidth().doubleValue();
        assertThat(plan.sheets()).flatExtracting(LabelSheet::labels).flatExtracting(LabelSheet.PlacedLabel::lines)
                .allSatisfy(line -> {
                    assertThat(line.width()).as("%s: %s", spec, line).isLessThanOrEqualTo(textWidth);
                    assertThat(line.x()).as("%s: %s", spec, line).isGreaterThan(left);
                    assertThat(line.x() + line.width()).as("%s: %s", spec, line).isLessThan(right);
                });
    }

    @Test // W04.8, FM-QR-3: a text not saved yet is previewed cut as it would be printed; blank shows the name
    void unsavedLabelText_isPreviewedOnly() {
        use(TestFormats.A4_24);
        List<PrintItem> items = List.of(new PrintItem(PEAS, 1, " Hummus "), new PrintItem(PEAS, 1, " "),
                item(PEAS, 1));

        assertThat(prints.plan(FORMAT, 1, items).sheets().getFirst().labels())
                .extracting(label -> label.lines().getFirst().text())
                .containsExactly("Hummus", "Kichererbsen, getrocknet", "Kichererbsen getr.");
        assertThatThrownBy(() -> prints.print(FORMAT, 1, items)).isInstanceOfSatisfying(ValidationException.class,
                refused -> assertThat(refused.getViolations()).containsExactly(
                        new FieldViolation("items[0].labelText", ErrorCodes.FIELD_LABEL_TEXT_UNSAVED),
                        new FieldViolation("items[1].labelText", ErrorCodes.FIELD_LABEL_TEXT_UNSAVED)));
        assertRefused(1, List.of(new PrintItem(PEAS, 1, "a\nb"), new PrintItem(PEAS, 1, "x".repeat(101))),
                new FieldViolation("items[0].labelText", ErrorCodes.FIELD_TEXT_NOT_SINGLE_LINE),
                new FieldViolation("items[1].labelText", ErrorCodes.FIELD_TEXT_TOO_LONG, 100));
    }
}
