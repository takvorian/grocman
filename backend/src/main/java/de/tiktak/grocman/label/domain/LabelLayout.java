package de.tiktak.grocman.label.domain;

/** Where the text of a label stands (FM-QR table {@code label_format}). Labels: {@code common.enum.LabelLayout.…}. */
public enum LabelLayout {
    /** Centred under the code. */
    TEXT_BELOW,
    /** To the right of the code, left-aligned. */
    TEXT_BESIDE
}
