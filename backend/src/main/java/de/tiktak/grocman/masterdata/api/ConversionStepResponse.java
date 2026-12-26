package de.tiktak.grocman.masterdata.api;

import de.tiktak.grocman.common.api.UnitRef;
import de.tiktak.grocman.masterdata.domain.ResolutionLevel;
import java.math.BigDecimal;

/**
 * One step of a calculation path (FM-U-3): from {@code fromUnit} to {@code toUnit} with the conversion
 * {@code conversionId}.
 *
 * @param factor the factor of the conversion as stored (1 of its from unit = factor × its to unit)
 * @param inverse the conversion is used against its direction: the step divides by {@code factor} instead of
 *     multiplying (FM-U-2)
 * @param level where the conversion came from: barcode, product, parent product or global
 */
public record ConversionStepResponse(UnitRef fromUnit, UnitRef toUnit, Long conversionId, BigDecimal factor,
        Boolean inverse, ResolutionLevel level) {
}
