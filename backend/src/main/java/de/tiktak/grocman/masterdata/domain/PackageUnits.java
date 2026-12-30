package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.domain.UnitKind;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Collection;
import java.util.Optional;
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
     * @param isSame whether an amount in packages is stored the same with the content as without it
     * @param ofOne what one package holds, as precise as a factor
     */
    public record Comparison(boolean isSame, BigDecimal ofOne) {
    }

    /**
     * Compares the content of a barcode with one package of its product, as amounts of the stock: each is converted
     * exactly and rounded once. Where the stock unit cannot tell them apart from nothing, or is not reached, the unit of
     * the content decides.
     *
     * @param content not rounded
     * @param conversions of the product, its parent product and the global ones; never of a barcode
     * @return {@code null} when no way leads from the package to that unit
     */
    public static @Nullable Comparison compare(UnitOfKind packageUnit, BigDecimal content, long unitId,
            long stockUnitId, Collection<CandidateConversion> conversions) {
        UnitConverter converter = UnitConverter.over(conversions);
        ExactConversion one = converted(converter, BigDecimal.ONE, packageUnit.id(), unitId).orElse(null);
        if (one == null) {
            return null;
        }
        Optional<BigDecimal> stockOfOne = stored(converter, BigDecimal.ONE, packageUnit.id(), stockUnitId);
        Optional<BigDecimal> stockOfContent = stored(converter, content, unitId, stockUnitId);
        boolean same = stockOfOne.isPresent() || stockOfContent.isPresent() ? stockOfOne.equals(stockOfContent)
                : one.rounded(UnitConverter.AMOUNT_SCALE)
                        .equals(content.setScale(UnitConverter.AMOUNT_SCALE, RoundingMode.HALF_UP));
        return new Comparison(same, one.rounded(FACTOR_SCALE));
    }

    private static Optional<ExactConversion> converted(UnitConverter converter, BigDecimal amount, long unitId,
            long otherUnitId) {
        return converter.path(unitId, otherUnitId).map(steps -> new ExactConversion(amount, steps));
    }

    /** The amount as the stock has it; empty without a way, and for one that rounds to 0. */
    private static Optional<BigDecimal> stored(UnitConverter converter, BigDecimal amount, long unitId,
            long stockUnitId) {
        return converted(converter, amount, unitId, stockUnitId).map(exact -> exact.rounded(UnitConverter.AMOUNT_SCALE))
                .filter(rounded -> rounded.signum() != 0);
    }

    /** Whether amounts in one unit can be given in the other one. */
    public static boolean isConvertible(long unitId, long otherUnitId, Collection<CandidateConversion> conversions) {
        return UnitConverter.over(conversions).path(unitId, otherUnitId).isPresent();
    }
}
