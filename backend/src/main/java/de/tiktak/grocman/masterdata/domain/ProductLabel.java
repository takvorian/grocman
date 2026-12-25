package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.error.FieldViolation;
import java.util.Optional;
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

    /** This label with another text, as if it had been saved with the product: trimmed, blank as none (W04.8). */
    public ProductLabel withLabelText(String text) {
        return new ProductLabel(id, version, name, SingleLineText.stored(text), active);
    }

    /** Why a product would refuse {@code text} as its label text; empty when it would not. */
    public static Optional<FieldViolation> violation(String field, String text) {
        return SingleLineText.violation(field, text, Product.LABEL_TEXT_MAX_LENGTH);
    }
}
