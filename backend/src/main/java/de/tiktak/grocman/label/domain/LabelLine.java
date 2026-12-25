package de.tiktak.grocman.label.domain;

/**
 * One line of text on a label (FM-QR-3).
 *
 * @param text in reading order, wrapped and cut
 * @param printed the same characters in the order the PDF draws them, from left to right ({@link VisualOrder})
 * @param rightToLeft reading direction of the whole text of the label
 * @param x where the first character is drawn, in millimetres from the left edge of the label
 * @param baseline in millimetres from the upper edge of the label
 * @param width of the characters in millimetres; the ink of a mark can exceed it a little, never the area for text
 */
public record LabelLine(String text, String printed, boolean rightToLeft, double x, double baseline, double width) {
}
