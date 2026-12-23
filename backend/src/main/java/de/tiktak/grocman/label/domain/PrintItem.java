package de.tiktak.grocman.label.domain;

/** Labels wanted of one product: in a batch print and in the print list (FM-QR-4, W27.6). */
public record PrintItem(long productId, int copies) {

    /** Most labels of one product. */
    public static final int MAX_COPIES = 500;
    /** Most products of one print, and in the print list of a user. */
    public static final int MAX_ITEMS = 500;
}
