package de.tiktak.grocman.label.api;

import java.math.BigDecimal;
import java.util.List;

/**
 * The answer of {@code POST /api/v1/labels?preview=true} (W27.3): exactly what the PDF of the same request prints.
 * Lengths in millimetres, rounded to 0.001; the grid of the sheet follows from the format.
 *
 * @param totalLabels labels on all sheets together
 * @param codeX left edge of every code (without quiet zone), from the left edge of its label
 * @param codeY upper edge of every code, from the upper edge of its label
 * @param codeSize edge length of every code
 */
public record LabelPreviewResponse(Integer totalLabels, BigDecimal codeX, BigDecimal codeY, BigDecimal codeSize,
        List<LabelSheetResponse> sheets) {
}
