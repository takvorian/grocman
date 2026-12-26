package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;

/**
 * The position of one product group in the own order of one store (FM-L-3, W10.3). A store without rows uses the
 * default order. Each row has its own version: saving a store's order checks the versions the client read, so that
 * two people dragging at the same time do not silently overwrite each other.
 */
@Entity
public class StoreProductGroupOrder extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "store_id", nullable = false, updatable = false)
    private Store store;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_group_id", nullable = false, updatable = false)
    private ProductGroup productGroup;

    @Column(nullable = false)
    private int sortOrder;

    protected StoreProductGroupOrder() {
    }

    public StoreProductGroupOrder(Store store, ProductGroup productGroup, int sortOrder) {
        this.store = store;
        this.productGroup = productGroup;
        this.sortOrder = sortOrder;
    }

    public Store getStore() {
        return store;
    }

    public ProductGroup getProductGroup() {
        return productGroup;
    }

    public int getSortOrder() {
        return sortOrder;
    }

    public void setSortOrder(int sortOrder) {
        this.sortOrder = sortOrder;
    }
}
