package de.tiktak.grocman.masterdata.api;

import de.tiktak.grocman.common.api.UnitRef;
import java.math.BigDecimal;
import java.util.List;

/**
 * The answer of {@code GET /api/v1/unit-conversions/resolve} (FM-U-3): the converted amount and its calculation path.
 *
 * @param amount the amount given, in {@code fromUnit}
 * @param result the amount in {@code toUnit}, rounded once, half up, to four decimal places
 * @param steps the conversions used, in order from {@code fromUnit} to {@code toUnit}; empty when both are the same
 *     unit
 */
public record ConversionResolutionResponse(BigDecimal amount, UnitRef fromUnit, UnitRef toUnit, BigDecimal result,
        List<ConversionStepResponse> steps) {
}
