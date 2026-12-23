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
 * height. Texts and codes keep {@value #PRINTER_MARGIN_MM} mm from the left and right edge of the sheet even when the
 * labels reach it, because most printers cannot print there.
 */
final class LabelGeometry {

    static final double MM_PER_POINT = 25.4 / 72;
    /** Free space between text and the edge of the label. */
    static final double TEXT_MARGIN_MM = 2;
    static final double PRINTER_MARGIN_MM = 4;
    /** Narrowest column of text a format may have. */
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

    /** What does not fit: the labels on the sheet, code and text on the label. */
    List<FieldViolation> violations() {
        List<FieldViolation> violations = new ArrayList<>();
        requireFits("columns", ErrorCodes.FIELD_LABELS_TOO_WIDE, gridWidth(), spec.pageWidth(), violations);
        requireFits("rows", ErrorCodes.FIELD_LABELS_TOO_HIGH, gridHeight(), spec.pageHeight(), violations);
        requireFits("labelWidth", ErrorCodes.FIELD_LABEL_TOO_NARROW, neededWidth(), spec.labelWidth(), violations);
        requireFits("labelHeight", ErrorCodes.FIELD_LABEL_TOO_LOW, neededHeight(), spec.labelHeight(), violations);
        return violations;
    }

    private static void requireFits(String field, String code, double needed, BigDecimal available,
            List<FieldViolation> violations) {
        if (needed > available.doubleValue() + TOLERANCE_MM) {
            violations.add(new FieldViolation(field, code,
                    BigDecimal.valueOf(needed).setScale(MESSAGE_DECIMALS, RoundingMode.CEILING).toPlainString(),
                    available.stripTrailingZeros().toPlainString()));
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

    private double neededWidth() {
        return isTextBeside() ? textX() + MIN_TEXT_WIDTH_MM + sideMargin
                : Math.max(codeSize + 2 * quietZone, MIN_TEXT_WIDTH_MM + 2 * sideMargin);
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
    private double textX() {
        return isTextBeside() ? codeX() + codeSize + quietZone : sideMargin;
    }

    /** Width a line of text may have. */
    double textWidth() {
        return labelWidth - textX() - sideMargin;
    }

    /** Places the wrapped lines on the label. */
    List<LabelLine> place(List<String> lines, LabelFont font) {
        double fontSize = spec.fontSize().doubleValue();
        double top = isTextBeside() ? (labelHeight - lines.size() * lineHeight) / 2 : codeY() + codeSize + quietZone;
        List<LabelLine> placed = new ArrayList<>();
        for (int index = 0; index < lines.size(); index++) {
            double width = font.width(lines.get(index), fontSize);
            double x = isTextBeside() ? textX() : (labelWidth - width) / 2;
            double baseline = top + index * lineHeight + BASELINE * fontSize * MM_PER_POINT;
            placed.add(new LabelLine(lines.get(index), x, baseline, width));
        }
        return placed;
    }
}
