package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.common.domain.BaseEntity;
import de.tiktak.grocman.masterdata.domain.ContainerType;
import de.tiktak.grocman.masterdata.domain.Product;
import de.tiktak.grocman.masterdata.domain.Store;
import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import java.math.BigDecimal;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

/**
 * A concrete quantity of a product (FM-S-1). Its content changes only through {@link StockLedger}; note, container type
 * and tare also through {@link StockEntryDetails} (FM-S-2). It is never deleted: with the amount 0 it is closed.
 */
@Entity
public class StockEntry extends BaseEntity {

    /** Longest note (column {@code note}). */
    public static final int NOTE_MAX_LENGTH = 500;
    private static final int EXTERNAL_REF_MAX_LENGTH = 100;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_id", nullable = false, updatable = false)
    private Product product;

    @Embedded
    private EntryContent content;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "store_id", updatable = false)
    private @Nullable Store store;

    /** Only the database empties it, when the barcode is deleted; an update never writes it back. */
    @Column(updatable = false)
    private @Nullable Long productBarcodeId;

    @Column(length = NOTE_MAX_LENGTH)
    private @Nullable String note;

    private @Nullable Instant closedAt;

    @Column(length = EXTERNAL_REF_MAX_LENGTH, updatable = false)
    private @Nullable String externalRef;

    protected StockEntry() {
    }

    StockEntry(NewStockEntry entry) {
        product = entry.product();
        content = entry.content();
        store = entry.store();
        productBarcodeId = entry.productBarcodeId();
        note = Notes.stored(entry.note());
        externalRef = entry.externalRef();
    }

    /** Only for {@link StockLedger}. The amount 0 closes the entry, any other opens it (FM-S-2). */
    void apply(EntryContent newContent, Instant now) {
        content = newContent;
        closedAt = newContent.amount().signum() == 0 ? now : null;
    }

    /** Only for {@link StockEntryDetails}: what changes without a booking. */
    void changeDetails(@Nullable String newNote, @Nullable ContainerType containerType,
            @Nullable BigDecimal tareWeight) {
        note = Notes.stored(newNote);
        content = content.withContainer(containerType, tareWeight);
    }

    public Product getProduct() {
        return product;
    }

    public EntryContent getContent() {
        return content;
    }

    public @Nullable Store getStore() {
        return store;
    }

    public @Nullable Long getProductBarcodeId() {
        return productBarcodeId;
    }

    public @Nullable String getNote() {
        return note;
    }

    public @Nullable Instant getClosedAt() {
        return closedAt;
    }

    public boolean isClosed() {
        return closedAt != null;
    }

    public @Nullable String getExternalRef() {
        return externalRef;
    }
}
