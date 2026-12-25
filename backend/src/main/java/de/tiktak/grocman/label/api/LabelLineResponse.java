package de.tiktak.grocman.label.api;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;

/**
 * One printed line of text; lengths in millimetres.
 *
 * @param text in reading order; Hebrew and Arabic characters are not reversed here, the browser does that
 * @param rightToLeft base direction to draw {@code text} with; the same for all lines of a label
 * @param x left end of the text, from the left edge of the label
 * @param baseline from the upper edge of the label
 * @param width of the text
 */
public record LabelLineResponse(
        @Schema(description = "In reading order, also for Hebrew and Arabic: the browser puts it into visual order.")
        String text,
        @Schema(description = "Base direction of the text, the same for all lines of a label (dir=rtl). The position x "
                + "is the left end of the line in either case.")
        Boolean rightToLeft, BigDecimal x, BigDecimal baseline, BigDecimal width) {
}
