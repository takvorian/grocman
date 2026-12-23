package de.tiktak.grocman.masterdata.domain;

import org.jspecify.annotations.Nullable;

/**
 * What a printed label and a print list need of a product (FM-QR-3), without loading the product.
 *
 * @param version the version of the product, for changing its label text (W27.1)
 * @param labelText the short text for the label, {@code null} for none
 */
public record ProductLabel(long id, long version, String name, @Nullable String labelText, boolean active) {

    /** The text under the code: the label text, else the name (FM-QR-3). */
    public String printedText() {
        return labelText == null ? name : labelText;
    }
}
