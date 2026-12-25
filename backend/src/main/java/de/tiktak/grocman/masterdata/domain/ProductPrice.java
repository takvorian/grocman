package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import org.jspecify.annotations.Nullable;

/**
 * A price entry (FM-PR-1): what a product cost on a day, as far as known in which store. The product and the source
 * never change. {@code pricePerUnit} counts per {@code unit}, the stock unit of the product when the price was
 * recorded; a later change of the product's stock unit leaves both as they are (FM-PR-6).
 */
@Entity
public class ProductPrice extends BaseEntity {

    /** Longest note (column {@code note}). */
    public static final int NOTE_MAX_LENGTH = 500;
    /** Decimal places of a price ({@code DECIMAL(12,4)}). */
    static final int PRICE_SCALE = 4;
    private static final int PRICE_PRECISION = 12;
    /** Digits before the decimal point of a price. */
    static final int PRICE_INTEGER_DIGITS = PRICE_PRECISION - PRICE_SCALE;
    private static final int AMOUNT_PRECISION = 15;
    private static final int SOURCE_LENGTH = 20;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_id", nullable = false, updatable = false)
    private Product product;

    @Column(nullable = false)
    private LocalDate priceDate;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "store_id")
    private @Nullable Store store;

    @Column(nullable = false, precision = PRICE_PRECISION, scale = PRICE_SCALE)
    private BigDecimal pricePerUnit;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "unit_id", nullable = false)
    private Unit unit;

    @Column(nullable = false, precision = PRICE_PRECISION, scale = PRICE_SCALE)
    private BigDecimal packPrice;

    @Column(nullable = false, precision = AMOUNT_PRECISION, scale = UnitConverter.AMOUNT_SCALE)
    private BigDecimal packAmount;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "pack_unit_id", nullable = false)
    private Unit packUnit;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "product_barcode_id")
    private @Nullable ProductBarcode productBarcode;

    @Column(nullable = false)
    private boolean discounted;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false, length = SOURCE_LENGTH)
    private PriceSource source;

    @Column(nullable = false)
    private boolean excluded;

    @Column(length = NOTE_MAX_LENGTH)
    private @Nullable String note;

    protected ProductPrice() {
    }

    /** A new entry; the draft and its references have been checked. */
    ProductPrice(Product product, PriceSource source, PriceDraft draft, PriceReferences references,
            BigDecimal pricePerStockUnit) {
        this.product = product;
        this.source = source;
        store(draft, references);
        price(pricePerStockUnit);
    }

    /** Replaces what was observed, but not the price per unit. */
    void change(PriceDraft draft, PriceReferences references) {
        store(draft, references);
    }

    /** Sets the price per present stock unit of the product. */
    void changePrice(BigDecimal pricePerStockUnit) {
        price(pricePerStockUnit);
    }

    private void store(PriceDraft draft, PriceReferences references) {
        priceDate = draft.date();
        store = references.store();
        packPrice = draft.packPrice().setScale(PRICE_SCALE, RoundingMode.UNNECESSARY);
        packAmount = StoredAmount.of(draft.packAmount());
        packUnit = references.packUnit();
        productBarcode = references.barcode();
        discounted = draft.discounted();
        note = OrderedRecord.optionalText(draft.note());
    }

    private void price(BigDecimal pricePerStockUnit) {
        pricePerUnit = pricePerStockUnit;
        unit = product.getStockUnit();
    }

    /** The barcode is deleted; the price stays (FM-PR-8). */
    void forgetBarcode() {
        productBarcode = null;
    }

    /** What a user would enter for this price. */
    PriceDraft toDraft() {
        return new PriceDraft(priceDate, store == null ? null : store.getId(), packPrice, packAmount,
                packUnit.getId(), productBarcode == null ? null : productBarcode.getId(), discounted, note);
    }

    public Product getProduct() {
        return product;
    }

    public LocalDate getPriceDate() {
        return priceDate;
    }

    public @Nullable Store getStore() {
        return store;
    }

    public BigDecimal getPricePerUnit() {
        return pricePerUnit;
    }

    public Unit getUnit() {
        return unit;
    }

    public BigDecimal getPackPrice() {
        return packPrice;
    }

    public BigDecimal getPackAmount() {
        return packAmount;
    }

    public Unit getPackUnit() {
        return packUnit;
    }

    public @Nullable ProductBarcode getProductBarcode() {
        return productBarcode;
    }

    public boolean isDiscounted() {
        return discounted;
    }

    public PriceSource getSource() {
        return source;
    }

    public boolean isExcluded() {
        return excluded;
    }

    void setExcluded(boolean excluded) {
        this.excluded = excluded;
    }

    public @Nullable String getNote() {
        return note;
    }
}
