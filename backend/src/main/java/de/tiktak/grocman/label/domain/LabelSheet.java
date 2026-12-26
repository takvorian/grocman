package de.tiktak.grocman.label.domain;

import java.util.List;

/**
 * One printed sheet (W27.3): first the places skipped, then the labels, then the places left free.
 *
 * @param number from 1
 */
public record LabelSheet(int number, int skipped, List<PlacedLabel> labels, int free) {

    /**
     * One label.
     *
     * @param position on the sheet, from 1, row by row
     */
    public record PlacedLabel(int position, long productId, List<LabelLine> lines) {
    }
}
