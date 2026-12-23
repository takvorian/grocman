package de.tiktak.grocman.label.api;

import de.tiktak.grocman.label.domain.LabelLayout;
import java.math.BigDecimal;

/**
 * A label format (FM-QR-5); lengths in millimetres. Labels are numbered from 1, row by row from the top left.
 *
 * @param qrSize edge length of the code without its quiet zone (FM-QR-6)
 * @param textLines most lines of text (FM-QR-3)
 * @param fontSize in points
 * @param showBorder prints a frame along the edge of every label (cut lines)
 * @param system shipped with the installation; can be changed and deleted like any other
 */
public record LabelFormatResponse(Long id, Long version, String name, BigDecimal pageWidth, BigDecimal pageHeight,
        BigDecimal marginTop, BigDecimal marginLeft, Integer columns, Integer rows, BigDecimal labelWidth,
        BigDecimal labelHeight, BigDecimal gapHorizontal, BigDecimal gapVertical, BigDecimal qrSize,
        Integer textLines, BigDecimal fontSize, LabelLayout layout, Boolean showBorder, Boolean system,
        Boolean active) {
}
