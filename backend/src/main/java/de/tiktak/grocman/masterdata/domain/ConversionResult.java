package de.tiktak.grocman.masterdata.domain;

import java.math.BigDecimal;
import java.util.List;

/**
 * A resolved conversion with its calculation path (FM-U-3, W07.4).
 *
 * @param amount the amount given, in {@code fromUnit}
 * @param result the amount in {@code toUnit}, rounded once, half up, to {@value UnitConverter#AMOUNT_SCALE} decimal
 *     places
 * @param steps the conversions used from {@code fromUnit} to {@code toUnit}; empty when both are the same unit
 */
public record ConversionResult(BigDecimal amount, UnitSummary fromUnit, UnitSummary toUnit, BigDecimal result,
        List<ResolvedStep> steps) {

    public ConversionResult {
        steps = List.copyOf(steps);
    }

    /**
     * {@code value}, given for {@code reference} in {@code toUnit}, for the amount of this result (FM-NU-5). Calculated
     * from the exact converted amount, not from the rounded {@code result}, and rounded once, half up, to
     * {@value UnitConverter#AMOUNT_SCALE} decimal places.
     *
     * @param reference greater than 0
     */
    BigDecimal scaled(BigDecimal value, BigDecimal reference) {
        return UnitConverter.follow(steps, value.multiply(amount), reference);
    }

    /**
     * One step of the path: from {@code fromUnit} to {@code toUnit} with conversion {@code conversionId}, which reads
     * 1 {@code conversionFrom} = {@code factor} × {@code conversionTo}.
     *
     * @param inverse the conversion is used against its direction: the step divides by {@code factor} instead of
     *     multiplying (FM-U-2)
     * @param level where the conversion came from (FM-U-3)
     */
    public record ResolvedStep(UnitSummary fromUnit, UnitSummary toUnit, long conversionId, BigDecimal factor,
            boolean inverse, ResolutionLevel level) implements PathStep {
    }
}
