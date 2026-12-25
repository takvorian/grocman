package de.tiktak.grocman.label.domain;

import java.math.BigDecimal;

/** Variants of the shipped formats for tests. */
final class TestFormats {

    /** 70 × 37 mm, 3 × 8, text below. */
    static final LabelSpec A4_24 = ShippedLabelFormat.A4_70_X_37.spec();

    private TestFormats() {
    }

    static LabelSpec grid(LabelSpec s, int columns, int rows) {
        return new LabelSpec(s.pageWidth(), s.pageHeight(), s.marginTop(), s.marginLeft(), columns, rows,
                s.labelWidth(), s.labelHeight(), s.gapHorizontal(), s.gapVertical(), s.qrSize(), s.textLines(),
                s.fontSize(), s.layout(), s.showBorder());
    }

    static LabelSpec label(LabelSpec s, String width, String height, String gapHorizontal, String gapVertical) {
        return new LabelSpec(s.pageWidth(), s.pageHeight(), s.marginTop(), s.marginLeft(), s.columns(), s.rows(),
                new BigDecimal(width), new BigDecimal(height), new BigDecimal(gapHorizontal),
                new BigDecimal(gapVertical), s.qrSize(), s.textLines(), s.fontSize(), s.layout(), s.showBorder());
    }

    static LabelSpec content(LabelSpec s, String qrSize, int textLines, String fontSize, LabelLayout layout,
            boolean showBorder) {
        return new LabelSpec(s.pageWidth(), s.pageHeight(), s.marginTop(), s.marginLeft(), s.columns(), s.rows(),
                s.labelWidth(), s.labelHeight(), s.gapHorizontal(), s.gapVertical(), new BigDecimal(qrSize),
                textLines, new BigDecimal(fontSize), layout, showBorder);
    }

    static LabelSpec margins(LabelSpec s, String marginTop, String marginLeft) {
        return new LabelSpec(s.pageWidth(), s.pageHeight(), new BigDecimal(marginTop), new BigDecimal(marginLeft),
                s.columns(), s.rows(), s.labelWidth(), s.labelHeight(), s.gapHorizontal(), s.gapVertical(),
                s.qrSize(), s.textLines(), s.fontSize(), s.layout(), s.showBorder());
    }
}
