package de.tiktak.grocman.label.domain;

import de.tiktak.grocman.common.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;

/**
 * A product in the print list of a user (W27.6). It belongs to both: the database deletes it with its user and with its
 * product (foreign keys with cascade), so it never keeps a product from being deleted.
 */
@Entity
public class PrintListEntry extends BaseEntity {

    @Column(nullable = false, updatable = false)
    private long userId;

    @Column(nullable = false, updatable = false)
    private long productId;

    @Column(nullable = false)
    private int copies;

    protected PrintListEntry() {
    }

    PrintListEntry(long userId, long productId, int copies) {
        this.userId = userId;
        this.productId = productId;
        this.copies = copies;
    }

    public long getProductId() {
        return productId;
    }

    public int getCopies() {
        return copies;
    }

    void setCopies(int copies) {
        this.copies = copies;
    }
}
