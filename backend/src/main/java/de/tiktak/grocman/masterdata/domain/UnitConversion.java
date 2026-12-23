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
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * A unit conversion (FM-U-1, FM-U-2): 1 {@code fromUnit} = {@code factor} × {@code toUnit}, valid in both directions.
 * The unordered pair is kept as {@code lowUnitId}/{@code highUnitId}, so that the unique constraint
 * {@code uk_unit_conversion_pair} allows at most one conversion per scope and pair whatever its direction, on every
 * database. The scope is fixed at creation; {@code scopeOwnerId} is the product or barcode of the scope, 0 for
 * {@link ConversionScope#GLOBAL}. The scope is set in one place, the constructor, together with the reference (and
 * foreign key) to its owner: {@code product} for {@link ConversionScope#PRODUCT}, {@code productBarcode} for
 * {@link ConversionScope#BARCODE}, whose product follows from the barcode.
 */
@Entity
public class UnitConversion extends BaseEntity {

    /** Decimal places of a factor ({@code DECIMAL(18,6)}). */
    public static final int FACTOR_SCALE = 6;
    /** Longest note (column {@code unit_conversion.note}). */
    public static final int NOTE_MAX_LENGTH = 500;
    /** {@link #getScopeOwnerId()} of a global conversion. */
    public static final long GLOBAL_OWNER = 0L;
    private static final int SCOPE_LENGTH = 10;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "from_unit_id", nullable = false)
    private Unit fromUnit;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "to_unit_id", nullable = false)
    private Unit toUnit;

    @Column(nullable = false, precision = 18, scale = FACTOR_SCALE)
    private BigDecimal factor;

    @Column(length = NOTE_MAX_LENGTH)
    private @Nullable String note;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = SCOPE_LENGTH, updatable = false)
    private ConversionScope scopeType;

    @Column(nullable = false, updatable = false)
    private long scopeOwnerId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "product_id", updatable = false)
    private @Nullable Product product;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "product_barcode_id", updatable = false)
    private @Nullable ProductBarcode productBarcode;

    @Column(nullable = false)
    private long lowUnitId;

    @Column(nullable = false)
    private long highUnitId;

    protected UnitConversion() {
    }

    private UnitConversion(ConversionScope scope, @Nullable Product product, @Nullable ProductBarcode barcode) {
        this.scopeType = scope;
        this.product = product;
        this.productBarcode = barcode;
        this.scopeOwnerId = switch (scope) {
            case GLOBAL -> GLOBAL_OWNER;
            case PRODUCT -> product.getId();
            case BARCODE -> barcode.getId();
        };
    }

    /** A global conversion: 1 {@code from} = {@code factor} × {@code to}. */
    public static UnitConversion global(Unit from, Unit to, BigDecimal factor, @Nullable String note) {
        UnitConversion conversion = new UnitConversion(ConversionScope.GLOBAL, null, null);
        conversion.change(from, to, factor, note);
        return conversion;
    }

    /** A conversion of a (saved) product: 1 {@code from} = {@code factor} × {@code to}. */
    static UnitConversion ofProduct(Product product, Unit from, Unit to, BigDecimal factor, @Nullable String note) {
        UnitConversion conversion = new UnitConversion(ConversionScope.PRODUCT, product, null);
        conversion.change(from, to, factor, note);
        return conversion;
    }

    /** The conversion of a (saved) barcode with content: 1 {@code purchaseUnit} = content (FM-P-4). */
    static UnitConversion ofBarcode(ProductBarcode barcode, Unit purchaseUnit) {
        UnitConversion conversion = new UnitConversion(ConversionScope.BARCODE, null, barcode);
        conversion.change(purchaseUnit, barcode.getUnit(), barcode.getAmount(), null);
        return conversion;
    }

    /**
     * Replaces units, factor and note; the scope stays.
     *
     * @param factor greater than 0, at most {@value #FACTOR_SCALE} decimal places; stored with exactly that many, as
     *     the database returns it
     */
    public final void change(Unit from, Unit to, BigDecimal factor, @Nullable String note) {
        this.fromUnit = from;
        this.toUnit = to;
        this.factor = factor.setScale(FACTOR_SCALE, RoundingMode.UNNECESSARY);
        this.note = note;
        this.lowUnitId = Math.min(from.getId(), to.getId());
        this.highUnitId = Math.max(from.getId(), to.getId());
    }

    public Unit getFromUnit() {
        return fromUnit;
    }

    public Unit getToUnit() {
        return toUnit;
    }

    public BigDecimal getFactor() {
        return factor;
    }

    public Optional<String> getNote() {
        return Optional.ofNullable(note);
    }

    public ConversionScope getScopeType() {
        return scopeType;
    }

    public long getScopeOwnerId() {
        return scopeOwnerId;
    }

    /** The product of a conversion of scope {@link ConversionScope#PRODUCT}. */
    public @Nullable Product getProduct() {
        return product;
    }

    /** The barcode of a conversion of scope {@link ConversionScope#BARCODE}. */
    public @Nullable ProductBarcode getProductBarcode() {
        return productBarcode;
    }

    public long getLowUnitId() {
        return lowUnitId;
    }

    public long getHighUnitId() {
        return highUnitId;
    }
}
