package de.tiktak.grocman.label.domain;

import java.util.List;

/**
 * A batch print worked out to the last line of text (FM-QR-4): what the preview shows and the PDF prints.
 *
 * @param codeX left edge of every code, in millimetres from the left edge of its label; {@code codeY} from the upper
 *     edge
 * @param totalLabels labels on all sheets together (W27.2)
 */
public record LabelPrint(LabelSpec spec, double codeX, double codeY, int totalLabels, List<LabelSheet> sheets) {
}
