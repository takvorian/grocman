package de.tiktak.grocman.label.domain;

import org.jspecify.annotations.Nullable;

/**
 * Labels wanted of one product: in a batch print and in the print list (FM-QR-4, W27.6).
 *
 * @param unsavedLabelText shown by a preview in place of the stored label text (W04.8), blank for none; {@code null}:
 *     the stored one
 */
public record PrintItem(long productId, int copies, @Nullable String unsavedLabelText) {

    /** Most labels of one product. */
    public static final int MAX_COPIES = 500;
    /** Most products of one print, and in the print list of a user. */
    public static final int MAX_ITEMS = 500;

    public PrintItem(long productId, int copies) {
        this(productId, copies, null);
    }
}
