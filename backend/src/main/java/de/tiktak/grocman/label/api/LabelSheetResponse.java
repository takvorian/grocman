package de.tiktak.grocman.label.api;

import java.util.List;

/**
 * One sheet (W27.3): the first {@code skipped} places are skipped, then come the labels, the last {@code free} places
 * stay free.
 *
 * @param number from 1
 */
public record LabelSheetResponse(Integer number, Integer skipped, Integer free, List<PlacedLabelResponse> labels) {
}
