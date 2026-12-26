package de.tiktak.grocman.label.domain;

import java.math.BigDecimal;

/**
 * The label formats shipped with the installation (FM-QR-5), in the order they are created: once, at the first
 * installation, named {@code common.labelFormat.<VALUE>} in the installation language (Q-I18N-7). Afterwards they are
 * user data.
 */
public enum ShippedLabelFormat {

    A4_70_X_37(sheet("0.5", "0", 3, 8), label("70", "37", "0"), "20", 2, "7", LabelLayout.TEXT_BELOW, false),
    A4_52_5_X_29_7(sheet("0", "0", 4, 10), label("52.5", "29.7", "0"), "13", 2, "6", LabelLayout.TEXT_BELOW, false),
    A4_38_1_X_21_2(sheet("10.7", "4.75", 5, 13), label("38.1", "21.2", "2.5"), "14", 3, "7",
            LabelLayout.TEXT_BESIDE, false),
    A4_63_5_X_38_1(sheet("15.15", "7.25", 3, 7), label("63.5", "38.1", "2.5"), "20", 2, "8",
            LabelLayout.TEXT_BELOW, false),
    /** Plain paper: the frames are the cut lines. */
    A4_PLAIN_PAPER(sheet("12.5", "10.5", 3, 8), label("63", "34", "0"), "18", 2, "7", LabelLayout.TEXT_BELOW, true);

    private static final String NAME_KEY = "common.labelFormat.";
    private static final String A4_WIDTH = "210";
    private static final String A4_HEIGHT = "297";

    private final LabelSpec spec;

    ShippedLabelFormat(Sheet sheet, Label label, String qrSize, int textLines, String fontSize, LabelLayout layout,
            boolean showBorder) {
        spec = new LabelSpec(new BigDecimal(A4_WIDTH), new BigDecimal(A4_HEIGHT), sheet.marginTop(),
                sheet.marginLeft(), sheet.columns(), sheet.rows(), label.width(), label.height(),
                label.gapHorizontal(), BigDecimal.ZERO, new BigDecimal(qrSize), textLines, new BigDecimal(fontSize),
                layout, showBorder);
    }

    private record Sheet(BigDecimal marginTop, BigDecimal marginLeft, int columns, int rows) {
    }

    private record Label(BigDecimal width, BigDecimal height, BigDecimal gapHorizontal) {
    }

    private static Sheet sheet(String marginTop, String marginLeft, int columns, int rows) {
        return new Sheet(new BigDecimal(marginTop), new BigDecimal(marginLeft), columns, rows);
    }

    private static Label label(String width, String height, String gapHorizontal) {
        return new Label(new BigDecimal(width), new BigDecimal(height), new BigDecimal(gapHorizontal));
    }

    public LabelSpec spec() {
        return spec;
    }

    /** Text key of the shipped name. */
    public String nameKey() {
        return NAME_KEY + name();
    }
}
