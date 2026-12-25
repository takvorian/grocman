package de.tiktak.grocman.label.domain;

/**
 * One line of text on a label (FM-QR-3).
 *
 * @param text in reading order, wrapped and cut
 * @param printed the same characters from left to right, as the PDF draws them ({@link VisualOrder})
 * @param rightToLeft reading direction of the whole text of the label
 * @param x left end of the text, in millimetres from the left edge of the label
 * @param baseline in millimetres from the upper edge of the label
 * @param width of the text in millimetres
 */
public record LabelLine(String text, String printed, boolean rightToLeft, double x, double baseline, double width) {
}
