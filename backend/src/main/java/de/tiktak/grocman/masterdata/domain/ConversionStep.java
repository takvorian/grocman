package de.tiktak.grocman.masterdata.domain;

import java.math.BigDecimal;

/**
 * One step of a calculation path (FM-U-3): the conversion used and whether it was used against its own direction
 * (FM-U-2: amount ÷ factor instead of amount × factor).
 */
public record ConversionStep(CandidateConversion conversion, boolean inverse) implements PathStep {

    @Override
    public BigDecimal factor() {
        return conversion.factor();
    }

    /** The unit the step converts from. */
    public long fromUnitId() {
        return inverse ? conversion.toUnitId() : conversion.fromUnitId();
    }

    /** The unit the step converts to. */
    public long toUnitId() {
        return inverse ? conversion.fromUnitId() : conversion.toUnitId();
    }
}
