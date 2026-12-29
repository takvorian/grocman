package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.domain.UnitKind;
import java.math.BigDecimal;

/**
 * A conversion offered to the resolution (FM-U-3): 1 {@code fromUnitId} = {@code factor} × {@code toUnitId}, valid
 * in both directions (FM-U-2), found at {@code level} of the conversion context.
 *
 * @param factor greater than 0
 * @param betweenMeasures whether both units have a size of their own ({@link UnitKind#isMeasure}); a global conversion
 *     between such units is a fact that no product changes (D32)
 */
public record CandidateConversion(long conversionId, long fromUnitId, long toUnitId, BigDecimal factor,
        ResolutionLevel level, boolean betweenMeasures) {

    public CandidateConversion {
        if (fromUnitId == toUnitId) {
            throw new IllegalArgumentException("A conversion connects two different units");
        }
        if (factor.signum() <= 0) {
            throw new IllegalArgumentException("A conversion factor is greater than 0");
        }
    }

    /** A global conversion between measures, such as 1 kg = 1000 g. */
    boolean isGlobalMeasure() {
        return level == ResolutionLevel.GLOBAL && betweenMeasures;
    }
}
