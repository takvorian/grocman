package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.domain.UnitKind;
import java.math.BigDecimal;
import java.util.Collection;
import org.jspecify.annotations.Nullable;

/**
 * What a product says about its package without any barcode (FM-P-4, D40), for a caller that has to decide what the
 * content of a barcode means before product, units and conversions are saved: an import and its preview.
 */
public final class PackageUnits {

    private static final int FACTOR_SCALE = 6;

    private PackageUnits() {
    }

    /** A unit, saved or not. */
    public record UnitOfKind(long id, UnitKind kind) {
    }

    /**
     * The unit that stands for one package with a barcode of the product, by the rule of {@link BarcodeConversions};
     * {@code null}: none does.
     */
    public static @Nullable UnitOfKind packageUnit(@Nullable UnitOfKind purchaseUnit, UnitOfKind stockUnit) {
        return BarcodeConversions.packageUnit(purchaseUnit, stockUnit, UnitOfKind::kind);
    }

    /**
     * What a product itself says about its package in the unit of a content.
     *
     * @param isSame whether the content is exactly one package; not rounded
     * @param ofOne what one package holds, as precise as a factor
     */
    public record Comparison(boolean isSame, BigDecimal ofOne) {
    }

    /**
     * Compares the content of a barcode with one package of its product.
     *
     * @param conversions of the product, its parent product and the global ones; never of a barcode
     * @return {@code null} when no way leads from the package to that unit
     */
    public static @Nullable Comparison compare(UnitOfKind packageUnit, BigDecimal content, long unitId,
            Collection<CandidateConversion> conversions) {
        return UnitConverter.over(conversions).path(packageUnit.id(), unitId)
                .map(steps -> new ExactConversion(BigDecimal.ONE, steps))
                .map(one -> new Comparison(one.isExactly(content), one.rounded(FACTOR_SCALE))).orElse(null);
    }

    /** Whether amounts in one unit can be given in the other one. */
    public static boolean isConvertible(long unitId, long otherUnitId, Collection<CandidateConversion> conversions) {
        return UnitConverter.over(conversions).path(unitId, otherUnitId).isPresent();
    }
}
