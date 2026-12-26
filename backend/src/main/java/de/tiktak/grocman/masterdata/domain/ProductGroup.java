package de.tiktak.grocman.masterdata.domain;

import jakarta.persistence.Entity;

/**
 * A product group (FM-L-3, W10.2): name, description, active flag, and its position in the default order. Stores may
 * have an own order ({@link StoreProductGroupOrder}).
 */
@Entity
public class ProductGroup extends OrderedRecord {

    protected ProductGroup() {
    }

    /** A new product group at position {@code sortOrder} of the default order. */
    public ProductGroup(ProductGroupDraft draft, int sortOrder) {
        super(draft.name(), draft.description(), draft.active(), sortOrder);
    }

    /** Replaces everything the user edits (W10.2). */
    public void apply(ProductGroupDraft draft) {
        rename(draft.name());
        describe(draft.description());
        setActive(draft.active());
    }
}
