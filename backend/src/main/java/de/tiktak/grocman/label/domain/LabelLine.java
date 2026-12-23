package de.tiktak.grocman.label.domain;

/**
 * One line of text on a label, as printed (FM-QR-3).
 *
 * @param x left end of the text, in millimetres from the left edge of the label
 * @param baseline in millimetres from the upper edge of the label
 * @param width of the text in millimetres
 */
public record LabelLine(String text, double x, double baseline, double width) {
}
