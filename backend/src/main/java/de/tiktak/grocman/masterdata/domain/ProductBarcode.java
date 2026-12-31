package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import org.jspecify.annotations.Nullable;

/**
 * A barcode of a product with the content of its package (FM-P-4). A code belongs to one product
 * ({@link BarcodeCodes#key}, unique in the database); the product never changes. The conversion "1 purchase unit =
 * content" is kept by {@link BarcodeConversions}.
 */
@Entity
public class ProductBarcode extends BaseEntity {

    /** Longest note (column {@code note}). */
    public static final int NOTE_MAX_LENGTH = 500;
    private static final int PRICE_PRECISION = 12;
    private static final int PRICE_SCALE = 4;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_id", nullable = false, updatable = false)
    private Product product;

    @Column(nullable = false, length = BarcodeCodes.MAX_LENGTH)
    private String barcode;

    @Column(nullable = false, length = BarcodeCodes.MAX_LENGTH)
    private String normalizedBarcode;

    /** Set exactly when {@code unit} is. */
    @Column(precision = 15, scale = UnitConverter.AMOUNT_SCALE)
    private @Nullable BigDecimal amount;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "unit_id")
    private @Nullable Unit unit;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "store_id")
    private @Nullable Store store;

    @Column(precision = PRICE_PRECISION, scale = PRICE_SCALE)
    private @Nullable BigDecimal lastPrice;

    /** {@code null}: nobody has typed a last price in. */
    @Embedded
    private @Nullable TypedPrice typedPrice;

    @Column(length = NOTE_MAX_LENGTH)
    private @Nullable String note;

    protected ProductBarcode() {
    }

    /**
     * A new barcode; the draft and its references have been checked.
     *
     * @param today the day of the installation
     */
    ProductBarcode(Product product, BarcodeDraft draft, @Nullable Unit unit, @Nullable Store store,
            LocalDate today) {
        this.product = product;
        store(draft, unit, store);
        typePrice(draft.lastPrice(), today, 0);
    }

    /**
     * For a new barcode that is saved for a preview and taken back: it claims no code, so nobody who saves one waits
     * for the preview or is refused because of it. The caller has checked that the code is free.
     */
    void claimNoCode() {
        normalizedBarcode = BarcodeCodes.unclaimedKey();
    }

    /**
     * Replaces everything but the product.
     *
     * @param today the day of the installation
     * @param lastPriceId the price entry of this barcode recorded last, 0 without one
     */
    void change(BarcodeDraft draft, @Nullable Unit newUnit, @Nullable Store newStore, LocalDate today,
            long lastPriceId) {
        store(draft, newUnit, newStore);
        typePrice(draft.lastPrice(), today, lastPriceId);
    }

    /**
     * Takes over what another system says (FM-IMP-3): everything but the product and the last price, which follows from
     * what was typed in and bought here only (FM-PR-5).
     */
    void follow(BarcodeDraft draft, @Nullable Unit newUnit, @Nullable Store newStore) {
        store(draft, newUnit, newStore);
    }

    private void store(BarcodeDraft draft, @Nullable Unit newUnit, @Nullable Store newStore) {
        barcode = BarcodeCodes.stored(draft.barcode());
        normalizedBarcode = BarcodeCodes.key(draft.barcode());
        amount = StoredAmount.of(draft.amount());
        unit = newUnit;
        store = newStore;
        note = OrderedRecord.optionalText(draft.note());
    }

    /**
     * A last price other than the present one was typed in; a form sends the present one along with every other change.
     */
    private void typePrice(@Nullable BigDecimal price, LocalDate today, long lastPriceId) {
        if (lastPrice == null || price == null ? lastPrice != price : lastPrice.compareTo(price) != 0) {
            lastPrice = price == null ? null : price.setScale(PRICE_SCALE, RoundingMode.UNNECESSARY);
            typedPrice = new TypedPrice(lastPrice, today, lastPriceId);
        }
    }

    /**
     * FM-P-4: what one package cost last follows from what was typed in and what was bought, and from nothing else.
     *
     * @param latest the latest purchase of this barcode that counts, {@code null} without one
     */
    void followPurchases(@Nullable ProductPrice latest) {
        if (latest != null && (typedPrice == null || typedPrice.yieldsTo(latest))) {
            lastPrice = latest.getBarcodePrice();
        } else {
            lastPrice = typedPrice == null ? null : typedPrice.price();
        }
    }

    public Product getProduct() {
        return product;
    }

    public String getBarcode() {
        return barcode;
    }

    public String getNormalizedBarcode() {
        return normalizedBarcode;
    }

    public @Nullable BigDecimal getAmount() {
        return amount;
    }

    public @Nullable Unit getUnit() {
        return unit;
    }

    public @Nullable Store getStore() {
        return store;
    }

    public @Nullable BigDecimal getLastPrice() {
        return lastPrice;
    }

    public @Nullable String getNote() {
        return note;
    }
}
