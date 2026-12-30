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
     * What one package holds in another unit, as precise as an amount is stored.
     *
     * @param conversions of the product, its parent product and the global ones; never of a barcode
     * @return {@code null} when no way leads from the package to that unit
     */
    public static @Nullable BigDecimal contentOfOne(UnitOfKind packageUnit, long unitId,
            Collection<CandidateConversion> conversions) {
        return UnitConverter.over(conversions).path(packageUnit.id(), unitId)
                .map(steps -> UnitConverter.follow(steps, BigDecimal.ONE, BigDecimal.ONE)).orElse(null);
    }
}
