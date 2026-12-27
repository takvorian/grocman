package de.tiktak.grocman.stock.domain;

/**
 * What is to be said about stock (FM-S-3), labelled {@code common.enum.StockStatus.<VALUE>}. Computed by
 * {@link StatusRules} and {@link StockAssessment}, never stored.
 */
public enum StockStatus {
    /** The due date of an entry has passed. */
    EXPIRED(false),
    /** The due date of an entry is near, but has not passed. */
    EXPIRING(false),
    /** An entry belongs into a cooled location (FM-CH-2). */
    TO_CHILL(false),
    /** An entry is opened. */
    OPENED(false),
    /** There is less of a product than its minimum stock. */
    BELOW_MIN(true),
    /** There is nothing of a product of kind food (FM-CK-9). */
    OUT_OF_STOCK(true);

    private final boolean ofProduct;

    StockStatus(boolean ofProduct) {
        this.ofProduct = ofProduct;
    }

    /** Whether it is said about a product as a whole and not about one entry. */
    public boolean isOfProduct() {
        return ofProduct;
    }
}
