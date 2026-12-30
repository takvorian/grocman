package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.common.domain.BaseEntity;
import de.tiktak.grocman.masterdata.domain.Product;
import de.tiktak.grocman.masterdata.domain.Unit;
import jakarta.persistence.AssociationOverride;
import jakarta.persistence.AttributeOverride;
import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import java.math.BigDecimal;
import org.hibernate.annotations.Immutable;
import org.jspecify.annotations.Nullable;

/**
 * One row of a transaction: what it did to one stock entry (FM-BK-1). It holds the content of the entry before and
 * after, so that every booking type is reversed the same way (FM-BK-3). Written once by {@link StockLedger}, never
 * changed (FM-BK-2).
 */
@Entity
@Immutable
public class StockBooking extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "transaction_id", nullable = false)
    private StockTransaction transaction;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_id", nullable = false)
    private Product product;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "stock_entry_id", nullable = false)
    private StockEntry stockEntry;

    @Column(nullable = false)
    private boolean entryCreated;

    @Column(nullable = false, precision = 15, scale = EntryContent.AMOUNT_SCALE)
    private BigDecimal amount;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "unit_id", nullable = false)
    private Unit unit;

    @Column(precision = 15, scale = EntryContent.AMOUNT_SCALE)
    private @Nullable BigDecimal enteredAmount;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "entered_unit_id")
    private @Nullable Unit enteredUnit;

    @Embedded
    @AttributeOverride(name = "amount", column = @Column(name = "amount_old", precision = 15, scale = 4))
    @AttributeOverride(name = "dueDate", column = @Column(name = "due_date_old"))
    @AttributeOverride(name = "chillFrom", column = @Column(name = "chill_from_old"))
    @AttributeOverride(name = "purchasedOn", column = @Column(name = "purchased_on_old"))
    @AttributeOverride(name = "pricePerUnit", column = @Column(name = "price_per_unit_old",
            precision = EntryPrice.PRECISION, scale = EntryPrice.SCALE))
    @AttributeOverride(name = "opened", column = @Column(name = "opened_old"))
    @AttributeOverride(name = "openedOn", column = @Column(name = "opened_on_old"))
    @AttributeOverride(name = "frozenOn", column = @Column(name = "frozen_on_old"))
    @AttributeOverride(name = "tareWeight", column = @Column(name = "tare_weight_old", precision = 15, scale = 4))
    @AttributeOverride(name = "productBarcodeId", column = @Column(name = "product_barcode_old_id"))
    @AssociationOverride(name = "state", joinColumns = @JoinColumn(name = "state_from_id"))
    @AssociationOverride(name = "location", joinColumns = @JoinColumn(name = "location_from_id"))
    @AssociationOverride(name = "containerType", joinColumns = @JoinColumn(name = "container_type_old_id"))
    @AssociationOverride(name = "store", joinColumns = @JoinColumn(name = "store_old_id"))
    private @Nullable EntryContent before;

    @Embedded
    @AttributeOverride(name = "amount", column = @Column(name = "amount_new", nullable = false, precision = 15,
            scale = 4))
    @AttributeOverride(name = "dueDate", column = @Column(name = "due_date_new"))
    @AttributeOverride(name = "chillFrom", column = @Column(name = "chill_from_new"))
    @AttributeOverride(name = "purchasedOn", column = @Column(name = "purchased_on_new"))
    @AttributeOverride(name = "pricePerUnit", column = @Column(name = "price_per_unit_new",
            precision = EntryPrice.PRECISION, scale = EntryPrice.SCALE))
    @AttributeOverride(name = "opened", column = @Column(name = "opened_new", nullable = false))
    @AttributeOverride(name = "openedOn", column = @Column(name = "opened_on_new"))
    @AttributeOverride(name = "frozenOn", column = @Column(name = "frozen_on_new"))
    @AttributeOverride(name = "tareWeight", column = @Column(name = "tare_weight_new", precision = 15, scale = 4))
    @AttributeOverride(name = "productBarcodeId", column = @Column(name = "product_barcode_new_id"))
    @AssociationOverride(name = "state", joinColumns = @JoinColumn(name = "state_to_id"))
    @AssociationOverride(name = "location", joinColumns = @JoinColumn(name = "location_to_id"))
    @AssociationOverride(name = "containerType", joinColumns = @JoinColumn(name = "container_type_new_id"))
    @AssociationOverride(name = "store", joinColumns = @JoinColumn(name = "store_new_id"))
    private EntryContent after;

    protected StockBooking() {
    }

    /** @param before {@code null} for an entry that came from outside */
    StockBooking(StockTransaction transaction, StockEntry entry, boolean entryCreated, @Nullable EntryContent before,
            EntryContent after, @Nullable EnteredAmount entered) {
        this.transaction = transaction;
        this.stockEntry = entry;
        this.product = entry.getProduct();
        this.unit = entry.getProduct().getStockUnit();
        this.entryCreated = entryCreated;
        this.before = before;
        this.after = after;
        this.amount = before == null ? after.amount() : after.amount().subtract(before.amount());
        this.enteredAmount = entered == null ? null : entered.amount();
        this.enteredUnit = entered == null ? null : entered.unit();
    }

    public StockTransaction getTransaction() {
        return transaction;
    }

    public Product getProduct() {
        return product;
    }

    public StockEntry getStockEntry() {
        return stockEntry;
    }

    /** Whether the row created the entry; its reversal closes it (FM-BK-3). */
    public boolean isEntryCreated() {
        return entryCreated;
    }

    /** With its sign, in {@link #getUnit()}. */
    public BigDecimal getAmount() {
        return amount;
    }

    /** The stock unit of the product when the row was booked. */
    public Unit getUnit() {
        return unit;
    }

    public @Nullable BigDecimal getEnteredAmount() {
        return enteredAmount;
    }

    public @Nullable Unit getEnteredUnit() {
        return enteredUnit;
    }

    /** The content before: of a created entry that of the entry it was taken from, with the amount 0. */
    public @Nullable EntryContent getBefore() {
        return before;
    }

    public EntryContent getAfter() {
        return after;
    }
}
