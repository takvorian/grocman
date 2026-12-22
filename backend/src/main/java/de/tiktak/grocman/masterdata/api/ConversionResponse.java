package de.tiktak.grocman.masterdata.api;

import de.tiktak.grocman.masterdata.domain.ConversionScope;
import java.math.BigDecimal;
import org.jspecify.annotations.Nullable;

/**
 * A unit conversion (W07.2, W07.3): 1 {@code fromUnit} = {@code factor} × {@code toUnit}, valid in both directions
 * (FM-U-2).
 *
 * @param scope where it applies (FM-U-1)
 * @param factor with six decimal places, as stored
 */
public record ConversionResponse(Long id, Long version, ConversionScope scope, UnitRef fromUnit, UnitRef toUnit,
        BigDecimal factor, @Nullable String note) {
}
