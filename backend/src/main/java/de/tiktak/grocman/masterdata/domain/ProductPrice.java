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
import java.util.Comparator;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * A price entry (FM-PR-1): what a product cost on a day, as far as known in which store. The product and the source
 * never change. {@code stockAmount} is what the package holds in {@code unit}, the stock unit of the product when the
 * package was recorded, and {@code pricePerUnit} the price of one such unit. A later change of the stock unit or of a
 * conversion leaves all three as they are (FM-PR-6, FM-PR-8), and so does a corrected price the content.
 */
@Entity
public class ProductPrice extends BaseEntity {

    /** Longest note (column {@code note}). */
    public static final int NOTE_MAX_LENGTH = 500;
    /** Decimal places of a price ({@code DECIMAL(12,4)}). */
    static final int PRICE_SCALE = 4;
    /** The latest entry last; ids grow in the order the entries are recorded. */
    static final Comparator<ProductPrice> CHRONOLOGICAL = Comparator.comparing(ProductPrice::getPriceDate)
            .thenComparing(ProductPrice::getId);
    /** Decimal places of the content in the stock unit ({@code DECIMAL(21,10)}): prices are calculated from it. */
    static final int STOCK_AMOUNT_SCALE = 10;
    private static final int STOCK_AMOUNT_PRECISION = 21;
    private static final int PRICE_PRECISION = 12;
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

    @Column(nullable = false, precision = STOCK_AMOUNT_PRECISION, scale = STOCK_AMOUNT_SCALE)
    private BigDecimal stockAmount;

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

    /** The purchase that recorded the price (FM-PR-2); its table belongs to the stock module. */
    @Column(updatable = false)
    private @Nullable Long stockTransactionId;

    /** What one package of the barcode cost in this purchase, as it was calculated then (FM-P-4). */
    @Column(precision = PRICE_PRECISION, scale = PRICE_SCALE)
    private @Nullable BigDecimal barcodePrice;

    protected ProductPrice() {
    }

    /** A new entry; the draft and its references have been checked. */
    ProductPrice(Product product, PriceSource source, PriceDraft draft, PriceReferences references,
            StockUnitPrice perStockUnit) {
        this.product = product;
        this.source = source;
        store(draft, references);
        price(perStockUnit);
    }

    /** The entry of a line of a purchase (FM-PR-2). */
    static ProductPrice ofPurchase(long stockTransactionId, PreparedPrice prepared) {
        ObservedPrice observed = prepared.observed();
        ProductPrice price = new ProductPrice(observed.product(), PriceSource.PURCHASE, observed.toDraft(),
                observed.references(), prepared.perStockUnit());
        price.stockTransactionId = stockTransactionId;
        price.barcodePrice = prepared.barcodePrice();
        return price;
    }

    /** Replaces what was observed, but not what follows from it for the stock unit. */
    void change(PriceDraft draft, PriceReferences references) {
        store(draft, references);
    }

    /** Sets the content and the price in a stock unit. */
    void changePrice(StockUnitPrice perStockUnit) {
        price(perStockUnit);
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

    private void price(StockUnitPrice perStockUnit) {
        stockAmount = perStockUnit.amount();
        pricePerUnit = perStockUnit.price();
        unit = perStockUnit.unit();
    }

    static BigDecimal withoutTrailingZeros(BigDecimal value) {
        BigDecimal stripped = value.stripTrailingZeros();
        return stripped.scale() < 0 ? stripped.setScale(0, RoundingMode.UNNECESSARY) : stripped;
    }

    /** Whether the draft is about the same package: amount, unit and barcode. */
    boolean hasPackageOf(PriceDraft draft) {
        PriceDraft current = toDraft();
        return current.packAmount().compareTo(draft.packAmount()) == 0 && current.packUnitId() == draft.packUnitId()
                && Objects.equals(current.productBarcodeId(), draft.productBarcodeId());
    }

    /** Whether a price fits {@code DECIMAL(12,4)} without rounding. */
    static boolean isStorablePrice(BigDecimal price) {
        return fits(price, PRICE_PRECISION, PRICE_SCALE);
    }

    /** Whether an amount fits {@code DECIMAL(15,4)} without rounding. */
    static boolean isStorableAmount(BigDecimal amount) {
        return fits(amount, AMOUNT_PRECISION, UnitConverter.AMOUNT_SCALE);
    }

    private static boolean fits(BigDecimal value, int precision, int scale) {
        BigDecimal stripped = value.stripTrailingZeros();
        return stripped.scale() <= scale && stripped.precision() - stripped.scale() <= precision - scale;
    }

    /** The barcode is deleted; the price stays (FM-PR-8). */
    void forgetBarcode() {
        productBarcode = null;
        barcodePrice = null;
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

    public BigDecimal getStockAmount() {
        return stockAmount;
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

    public @Nullable Long getStockTransactionId() {
        return stockTransactionId;
    }

    @Nullable BigDecimal getBarcodePrice() {
        return barcodePrice;
    }
}
