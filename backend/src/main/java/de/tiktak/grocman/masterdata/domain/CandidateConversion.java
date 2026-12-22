package de.tiktak.grocman.masterdata.domain;

import java.math.BigDecimal;

/**
 * A conversion offered to the resolution (FM-U-3): 1 {@code fromUnitId} = {@code factor} × {@code toUnitId}, valid
 * in both directions (FM-U-2), found at {@code level} of the conversion context.
 *
 * @param factor greater than 0
 */
public record CandidateConversion(long conversionId, long fromUnitId, long toUnitId, BigDecimal factor,
        ResolutionLevel level) {

    public CandidateConversion {
        if (fromUnitId == toUnitId) {
            throw new IllegalArgumentException("A conversion connects two different units");
        }
        if (factor.signum() <= 0) {
            throw new IllegalArgumentException("A conversion factor is greater than 0");
        }
    }
}
