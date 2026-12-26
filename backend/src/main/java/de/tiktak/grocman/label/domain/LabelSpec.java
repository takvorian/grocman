package de.tiktak.grocman.label.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * The measures of a label format (FM-QR-5): sheet, grid, code and text. Lengths in millimetres; labels are numbered
 * from 1, row by row from the top left. {@link LabelGeometry} derives every position from it.
 *
 * @param marginTop from the upper edge of the sheet to the first row; {@code marginLeft} likewise
 * @param gapHorizontal between two columns, {@code gapVertical} between two rows
 * @param qrSize edge length of the code itself, without its quiet zone (FM-QR-6)
 * @param textLines most lines of text (FM-QR-3)
 * @param fontSize in points (1/72 inch)
 * @param showBorder prints a frame along the edge of every label, as cut line on plain paper
 */
@Embeddable
public record LabelSpec(
        @Column(nullable = false, precision = LabelSpec.PRECISION, scale = LabelSpec.SCALE) BigDecimal pageWidth,
        @Column(nullable = false, precision = LabelSpec.PRECISION, scale = LabelSpec.SCALE) BigDecimal pageHeight,
        @Column(nullable = false, precision = LabelSpec.PRECISION, scale = LabelSpec.SCALE) BigDecimal marginTop,
        @Column(nullable = false, precision = LabelSpec.PRECISION, scale = LabelSpec.SCALE) BigDecimal marginLeft,
        @Column(name = "column_count", nullable = false) int columns,
        @Column(name = "row_count", nullable = false) int rows,
        @Column(nullable = false, precision = LabelSpec.PRECISION, scale = LabelSpec.SCALE) BigDecimal labelWidth,
        @Column(nullable = false, precision = LabelSpec.PRECISION, scale = LabelSpec.SCALE) BigDecimal labelHeight,
        @Column(nullable = false, precision = LabelSpec.PRECISION, scale = LabelSpec.SCALE) BigDecimal gapHorizontal,
        @Column(nullable = false, precision = LabelSpec.PRECISION, scale = LabelSpec.SCALE) BigDecimal gapVertical,
        @Column(nullable = false, precision = LabelSpec.PRECISION, scale = LabelSpec.SCALE) BigDecimal qrSize,
        @Column(nullable = false) int textLines,
        @Column(nullable = false, precision = LabelSpec.PRECISION, scale = LabelSpec.SCALE) BigDecimal fontSize,
        @Enumerated(EnumType.STRING) @Column(nullable = false, length = LabelSpec.LAYOUT_LENGTH) LabelLayout layout,
        @Column(nullable = false) boolean showBorder) {

    /** Smallest edge length of the code (FM-QR-6), in millimetres. */
    public static final String MIN_QR_SIZE = "12";
    /** Sheets from a small label up to A2 lengthwise. */
    public static final String MIN_PAGE_SIDE = "20";
    public static final String MAX_PAGE_SIDE = "600";
    public static final int MAX_COLUMNS = 50;
    public static final int MAX_ROWS = 100;
    public static final int MAX_TEXT_LINES = 3;
    public static final String MIN_FONT_SIZE = "4";
    public static final String MAX_FONT_SIZE = "72";

    static final int PRECISION = 15;
    static final int SCALE = 4;
    static final int LAYOUT_LENGTH = 30;

    /** Labels on one sheet. */
    public int labelsPerSheet() {
        return columns * rows;
    }

    /** With exactly the decimal places of the columns, as the database returns it. */
    LabelSpec asStored() {
        return new LabelSpec(stored(pageWidth), stored(pageHeight), stored(marginTop), stored(marginLeft), columns,
                rows, stored(labelWidth), stored(labelHeight), stored(gapHorizontal), stored(gapVertical),
                stored(qrSize), textLines, stored(fontSize), layout, showBorder);
    }

    private static BigDecimal stored(BigDecimal value) {
        return value.setScale(SCALE, RoundingMode.UNNECESSARY);
    }
}
