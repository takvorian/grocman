package de.tiktak.grocman.label.api;

import java.math.BigDecimal;

/**
 * One printed line of text; lengths in millimetres.
 *
 * @param x left end of the text, from the left edge of the label
 * @param baseline from the upper edge of the label
 * @param width of the text
 */
public record LabelLineResponse(String text, BigDecimal x, BigDecimal baseline, BigDecimal width) {
}
