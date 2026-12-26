package de.tiktak.grocman.label.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import java.math.BigDecimal;
import java.util.List;
import org.assertj.core.data.Offset;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

/** Positions on the sheet and the check that everything fits (FM-QR-5, FM-QR-6, W27.5). */
class LabelGeometryTest {

    private static final Offset<Double> EXACT = within(1e-9);
    private static final LabelSpec A4_24 = TestFormats.A4_24;

    private static final LabelFont FONT = new LabelFont();

    private static List<FieldViolation> violations(LabelSpec spec) {
        return new LabelGeometry(spec).violations(FONT);
    }

    private static void assertRefused(LabelSpec spec, String field, String code, String... args) {
        assertThat(violations(spec)).singleElement().satisfies(refused -> {
            assertThat(refused.field()).isEqualTo(field);
            assertThat(refused.code()).isEqualTo(code);
            assertThat(refused.args()).as("numbers, so that the message has the separator of its language")
                    .allMatch(BigDecimal.class::isInstance).extracting(arg -> ((BigDecimal) arg).toPlainString())
                    .containsExactly(args);
        });
    }

    @ParameterizedTest // FM-QR-5, FM-QR-6: every shipped format passes the check of the format maintenance
    @EnumSource(ShippedLabelFormat.class)
    void shippedFormats_fit(ShippedLabelFormat shipped) {
        assertThat(violations(shipped.spec())).isEmpty();
        assertThat(shipped.spec().qrSize()).isGreaterThanOrEqualTo(new BigDecimal(LabelSpec.MIN_QR_SIZE));
    }

    @ParameterizedTest // FM-QR-5: the sheets the specification names, centred on A4
    @CsvSource({"A4_70_X_37,24,70,37", "A4_52_5_X_29_7,40,52.5,29.7", "A4_38_1_X_21_2,65,38.1,21.2",
        "A4_63_5_X_38_1,21,63.5,38.1"})
    void shippedFormats_haveTheSizesOfTheSpecification(ShippedLabelFormat shipped, int labels, BigDecimal width,
            BigDecimal height) {
        LabelSpec spec = shipped.spec();
        assertThat(spec.labelsPerSheet()).isEqualTo(labels);
        assertThat(spec.labelWidth()).isEqualByComparingTo(width);
        assertThat(spec.labelHeight()).isEqualByComparingTo(height);
        assertThat(spec.pageWidth()).isEqualByComparingTo("210");
        assertThat(spec.pageHeight()).isEqualByComparingTo("297");
        assertThat(spec.showBorder()).isFalse();
        LabelGeometry geometry = new LabelGeometry(spec);
        assertThat(geometry.labelX(1)).isCloseTo(210 - geometry.labelX(labels) - width.doubleValue(), EXACT);
        assertThat(geometry.labelY(1)).isCloseTo(297 - geometry.labelY(labels) - height.doubleValue(), EXACT);
    }

    @Test // FM-QR-5: plain paper has cut lines, one line between two neighbours
    void plainPaper_hasCutLines() {
        LabelSpec spec = ShippedLabelFormat.A4_PLAIN_PAPER.spec();
        assertThat(spec.showBorder()).isTrue();
        assertThat(spec.gapHorizontal()).isZero();
        assertThat(spec.gapVertical()).isZero();
    }

    @Test // W27.2: positions count row by row from the top left
    void positions_countRowByRow() {
        LabelGeometry geometry = new LabelGeometry(TestFormats.label(A4_24, "60", "30", "5", "2"));
        assertThat(geometry.labelX(1)).isCloseTo(0, EXACT);
        assertThat(geometry.labelY(1)).isCloseTo(0.5, EXACT);
        assertThat(geometry.labelX(3)).isCloseTo(130, EXACT);
        assertThat(geometry.labelY(3)).isCloseTo(0.5, EXACT);
        assertThat(geometry.labelX(5)).isCloseTo(65, EXACT);
        assertThat(geometry.labelY(5)).isCloseTo(32.5, EXACT);
    }

    @Test // W27.5: a column or a row too many, a tenth of a millimetre too much; filling the sheet exactly is allowed
    void labelsBeyondTheSheet_areRefused() {
        assertRefused(TestFormats.grid(A4_24, 4, 8), "columns", ErrorCodes.FIELD_LABELS_TOO_WIDE, "280.00", "210");
        assertRefused(TestFormats.grid(A4_24, 3, 9), "rows", ErrorCodes.FIELD_LABELS_TOO_HIGH, "333.50", "297");
        assertThat(violations(TestFormats.label(A4_24, "70", "37.0625", "0", "0"))).isEmpty();
        assertRefused(TestFormats.label(A4_24, "70", "37.0626", "0", "0"), "rows",
                ErrorCodes.FIELD_LABELS_TOO_HIGH, "297.01", "297");
        assertRefused(TestFormats.label(A4_24, "70", "37", "0.0001", "0"), "columns",
                ErrorCodes.FIELD_LABELS_TOO_WIDE, "210.01", "210");
    }

    @Test // FM-QR-6: code (20 mm) with quiet zone 4/21 on both sides and 2 lines of 7 pt need 33.5457 mm of height
    void labelTooLowForCodeAndText_isRefused() {
        assertThat(violations(TestFormats.label(A4_24, "70", "33.546", "0", "0"))).isEmpty();
        assertRefused(TestFormats.label(A4_24, "70", "33.545", "0", "0"), "labelHeight",
                ErrorCodes.FIELD_LABEL_TOO_LOW, "33.55", "33.545");
        assertRefused(TestFormats.content(A4_24, "20", 3, "10", LabelLayout.TEXT_BELOW, false), "labelHeight",
                ErrorCodes.FIELD_LABEL_TOO_LOW, "40.32", "37");
    }

    @Test // FM-QR-6: text beside the code: the quiet zone counts in the height, a column of text of 10 mm in the width
    void textBeside_needsRoomToo() {
        LabelSpec beside = TestFormats.content(A4_24, "20", 1, "7", LabelLayout.TEXT_BESIDE, false);
        assertThat(violations(TestFormats.label(beside, "42", "27.62", "0", "0"))).isEmpty();
        assertRefused(TestFormats.label(beside, "42", "27.61", "0", "0"), "labelHeight",
                ErrorCodes.FIELD_LABEL_TOO_LOW, "27.62", "27.61");
        assertRefused(TestFormats.label(beside, "41", "37", "0", "0"), "labelWidth",
                ErrorCodes.FIELD_LABEL_TOO_NARROW, "41.81", "41");
        LabelSpec largeText = TestFormats.content(A4_24, "12", 3, "36", LabelLayout.TEXT_BESIDE, false);
        assertRefused(largeText, "labelHeight", ErrorCodes.FIELD_LABEL_TOO_LOW, "45.72", "37");
    }

    @Test // FM-QR-6: the quiet zone stays free above the code even when the label is just high enough
    void codeKeepsItsQuietZone() {
        LabelGeometry geometry = new LabelGeometry(TestFormats.label(A4_24, "70", "33.546", "0", "0"));
        assertThat(geometry.codeY()).isCloseTo(20 * 4 / 21.0, EXACT);
        assertThat(geometry.codeX()).isCloseTo(25, EXACT);
    }

    @Test // FM-QR-4: on sheets without margin, text and code stay 4 mm off the edge, where printers cannot print
    void sheetsWithoutMargin_keepContentPrintable() {
        assertThat(new LabelGeometry(A4_24).textWidth()).isCloseTo(62, EXACT);
        assertThat(new LabelGeometry(ShippedLabelFormat.A4_63_5_X_38_1.spec()).textWidth()).isCloseTo(59.5, EXACT);
        LabelSpec beside = TestFormats.content(A4_24, "12", 1, "7", LabelLayout.TEXT_BESIDE, false);
        assertThat(new LabelGeometry(beside).codeX()).isCloseTo(4, EXACT);
    }

    /** Labels of 18 × 60 mm, 11 beside each other, with a code of 12 mm and one line of text. */
    private static LabelSpec narrowLabels(String fontSize) {
        LabelSpec labels = TestFormats.label(TestFormats.grid(TestFormats.margins(A4_24, "0.5", "6"), 11, 4), "18",
                "60", "0", "0");
        return TestFormats.content(labels, "12", 1, fontSize, LabelLayout.TEXT_BELOW, false);
    }

    @Test // W27.5, FM-QR-3: the widest character of the font plus "…" needs 0.912 mm per point; 14 mm are free here
    void fontTooLargeForTheLabelWidth_isRefused() {
        assertThat(violations(narrowLabels("15.3"))).isEmpty();
        assertRefused(narrowLabels("15.4"), "labelWidth", ErrorCodes.FIELD_LABEL_TOO_NARROW, "18.06", "18");
        assertRefused(narrowLabels("72"), "labelWidth", ErrorCodes.FIELD_LABEL_TOO_NARROW, "69.70", "18");
    }

    @Test // W27.5, FM-QR-3: the same beside the code, where 38.19 mm are free
    void fontTooLargeBesideTheCode_isRefused() {
        assertThat(violations(TestFormats.content(A4_24, "20", 1, "41.8", LabelLayout.TEXT_BESIDE, false))).isEmpty();
        assertRefused(TestFormats.content(A4_24, "20", 1, "41.9", LabelLayout.TEXT_BESIDE, false), "labelWidth",
                ErrorCodes.FIELD_LABEL_TOO_NARROW, "70.05", "70");
    }

    @Test // FM-QR-4: the smaller of the two side margins counts, whichever side it is on
    void smallestSideMargin_keepsContentPrintable() {
        LabelSpec narrow = TestFormats.label(A4_24, "60", "37", "0", "0");
        assertThat(new LabelGeometry(TestFormats.margins(narrow, "0.5", "29")).textWidth()).isCloseTo(54, EXACT);
        assertThat(new LabelGeometry(TestFormats.margins(narrow, "0.5", "1")).textWidth()).isCloseTo(54, EXACT);
        assertThat(new LabelGeometry(TestFormats.margins(narrow, "0.5", "15")).textWidth()).isCloseTo(56, EXACT);
    }

    @Test // W27.5: a gap wider than the sheet is refused even when a single column or row makes it meaningless
    void gapsBeyondTheSheet_areRefused() {
        LabelSpec single = TestFormats.grid(A4_24, 1, 1);
        assertThat(violations(TestFormats.label(single, "70", "37", "210", "297"))).isEmpty();
        assertRefused(TestFormats.label(single, "70", "37", "210.0001", "0"), "gapHorizontal", ErrorCodes.FIELD_MAX,
                "210");
        assertRefused(TestFormats.label(single, "70", "37", "0", "99999999999.9999"), "gapVertical",
                ErrorCodes.FIELD_MAX, "297");
    }
}
