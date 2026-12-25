package de.tiktak.grocman.label.api;

import java.util.List;

/**
 * One label on a sheet.
 *
 * @param position on the sheet, from 1, row by row from the top left
 * @param lines the text as printed: wrapped, cut with "…", characters the font lacks replaced (FM-QR-3)
 */
public record PlacedLabelResponse(Integer position, Long productId, List<LabelLineResponse> lines) {
}
