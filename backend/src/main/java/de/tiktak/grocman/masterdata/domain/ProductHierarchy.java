package de.tiktak.grocman.masterdata.domain;

/**
 * What the rule of the one-level hierarchy (FM-P-2) asks about products: for one product as they are stored, for
 * several changed together as they will be afterwards ({@link ProductBatch}).
 */
interface ProductHierarchy {

    boolean isActive(Product product);

    /** Whether the product has a parent. */
    boolean isChild(Product product);

    boolean hasChildren(Product product);
}
