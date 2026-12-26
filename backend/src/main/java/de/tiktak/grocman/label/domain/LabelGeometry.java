package de.tiktak.grocman.label.domain;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/**
 * Where everything on a sheet stands, in millimetres from the top left: the one source of the PDF, the preview and the
 * check that a format fits (FM-QR-5, FM-QR-6, W27.3).
 *
 * <p>Around the code stays a quiet zone of {@value QrCode#QUIET_ZONE_MODULES} modules, reckoned with the largest
 * module there is (the smallest code), so that it suffices for every product. Text under the code: code, quiet zone
 * and all text lines are centred in the label as one block. Text beside it: the code on the left, centred in the
 * height.
 *
 * <p>Most printers cannot print at the very edge of the sheet. Text, and a code beside its text, therefore keep
 * {@value #PRINTER_MARGIN_MM} mm from the left and right edge of the sheet even when the labels reach it. A code above
 * its text only keeps its quiet zone from the edges of the label, and nothing is kept free at the upper and lower edge
 * of the sheet: there the margins of the format decide.
 */
final class LabelGeometry {

    static final double MM_PER_POINT = 25.4 / 72;
    /** Free space between text and the edge of the label. */
    static final double TEXT_MARGIN_MM = 2;
    static final double PRINTER_MARGIN_MM = 4;
    /** Narrowest column of text a format may have, however small the font is. */
    static final double MIN_TEXT_WIDTH_MM = 10;
    /** Height of a line and position of its baseline, in font sizes. */
    static final double LINE_HEIGHT = 1.2;
    static final double BASELINE = 0.95;
    /** Far below anything that can be printed; only absorbs the rounding of binary fractions. */
    private static final double TOLERANCE_MM = 1e-6;
    private static final int MESSAGE_DECIMALS = 2;

    private final LabelSpec spec;
    private final double labelWidth;
    private final double labelHeight;
    private final double codeSize;
    private final double quietZone;
    private final double lineHeight;
    private final double sideMargin;

    LabelGeometry(LabelSpec spec) {
        this.spec = spec;
        labelWidth = spec.labelWidth().doubleValue();
        labelHeight = spec.labelHeight().doubleValue();
        codeSize = spec.qrSize().doubleValue();
        quietZone = codeSize * QrCode.QUIET_ZONE_MODULES / QrCode.MIN_MODULES;
        lineHeight = spec.fontSize().doubleValue() * MM_PER_POINT * LINE_HEIGHT;
        double marginLeft = spec.marginLeft().doubleValue();
        double marginRight = Math.max(0, spec.pageWidth().doubleValue() - gridWidth());
        sideMargin = Math.max(TEXT_MARGIN_MM, PRINTER_MARGIN_MM - Math.min(marginLeft, marginRight));
    }

    /** What does not fit: gaps and labels on the sheet, code and text in {@code font} on the label. */
    List<FieldViolation> violations(LabelFont font) {
        List<FieldViolation> violations = new ArrayList<>();
        requireWithinSheet("gapHorizontal", spec.gapHorizontal(), spec.pageWidth(), violations);
        requireWithinSheet("gapVertical", spec.gapVertical(), spec.pageHeight(), violations);
        requireFits("columns", ErrorCodes.FIELD_LABELS_TOO_WIDE, gridWidth(), spec.pageWidth(), violations);
        requireFits("rows", ErrorCodes.FIELD_LABELS_TOO_HIGH, gridHeight(), spec.pageHeight(), violations);
        requireFits("labelWidth", ErrorCodes.FIELD_LABEL_TOO_NARROW, neededWidth(font), spec.labelWidth(), violations);
        requireFits("labelHeight", ErrorCodes.FIELD_LABEL_TOO_LOW, neededHeight(), spec.labelHeight(), violations);
        return violations;
    }

    /** Also for a single column or row, where the gap has no effect. */
    private static void requireWithinSheet(String field, BigDecimal gap, BigDecimal pageSide,
            List<FieldViolation> violations) {
        if (gap.compareTo(pageSide) > 0) {
            violations.add(new FieldViolation(field, ErrorCodes.FIELD_MAX, pageSide.stripTrailingZeros()));
        }
    }

    private static void requireFits(String field, String code, double needed, BigDecimal available,
            List<FieldViolation> violations) {
        if (needed > available.doubleValue() + TOLERANCE_MM) {
            violations.add(new FieldViolation(field, code,
                    BigDecimal.valueOf(needed).setScale(MESSAGE_DECIMALS, RoundingMode.CEILING),
                    available.stripTrailingZeros()));
        }
    }

    /** From the left edge of the sheet to the right edge of the last column. */
    private double gridWidth() {
        return columnX(spec.columns() - 1) + labelWidth;
    }

    /** From the upper edge of the sheet to the lower edge of the last row. */
    private double gridHeight() {
        return rowY(spec.rows() - 1) + labelHeight;
    }

    private double neededWidth(LabelFont font) {
        double text = Math.max(MIN_TEXT_WIDTH_MM, font.narrowestLine(spec.fontSize().doubleValue()));
        return isTextBeside() ? textX() + text + sideMargin
                : Math.max(codeSize + 2 * quietZone, text + 2 * sideMargin);
    }

    private double neededHeight() {
        return isTextBeside() ? Math.max(codeSize + 2 * quietZone, textHeight()) : quietZone + contentHeight();
    }

    private boolean isTextBeside() {
        return spec.layout() == LabelLayout.TEXT_BESIDE;
    }

    private double textHeight() {
        return spec.textLines() * lineHeight;
    }

    /** Code, quiet zone and text below each other. */
    private double contentHeight() {
        return codeSize + quietZone + textHeight();
    }

    private double columnX(int column) {
        return spec.marginLeft().doubleValue() + column * (labelWidth + spec.gapHorizontal().doubleValue());
    }

    private double rowY(int row) {
        return spec.marginTop().doubleValue() + row * (labelHeight + spec.gapVertical().doubleValue());
    }

    /** Left edge of the label at {@code position} (from 1) on its sheet. */
    double labelX(int position) {
        return columnX((position - 1) % spec.columns());
    }

    /** Upper edge of the label at {@code position} (from 1) on its sheet. */
    double labelY(int position) {
        return rowY((position - 1) / spec.columns());
    }

    /** Left edge of the code, from the left edge of the label. */
    double codeX() {
        return isTextBeside() ? Math.max(quietZone, sideMargin) : (labelWidth - codeSize) / 2;
    }

    /** Upper edge of the code, from the upper edge of the label. */
    double codeY() {
        return isTextBeside() ? (labelHeight - codeSize) / 2
                : Math.max(quietZone, (labelHeight - contentHeight()) / 2);
    }

    /** Left edge of the space for text, from the left edge of the label. */
    double textX() {
        return isTextBeside() ? codeX() + codeSize + quietZone : sideMargin;
    }

    /** Width a line of text may have, with all its ink. */
    double textWidth() {
        return labelWidth - textX() - sideMargin;
    }

    /** Places the wrapped lines of a text on the label. */
    List<LabelLine> place(List<String> lines, boolean rightToLeft, LabelFont font) {
        double fontSize = spec.fontSize().doubleValue();
        double top = isTextBeside() ? (labelHeight - lines.size() * lineHeight) / 2 : codeY() + codeSize + quietZone;
        List<LabelLine> placed = new ArrayList<>();
        for (int index = 0; index < lines.size(); index++) {
            String printed = VisualOrder.of(lines.get(index), rightToLeft, font);
            LabelFont.Extent extent = font.extent(printed, fontSize);
            double left = isTextBeside() ? textX() : (labelWidth - extent.width()) / 2;
            double x = left - extent.left();
            double width = font.width(printed, fontSize);
            double baseline = top + index * lineHeight + BASELINE * fontSize * MM_PER_POINT;
            placed.add(new LabelLine(lines.get(index), printed, rightToLeft, x, baseline, width));
        }
        return placed;
    }
}
