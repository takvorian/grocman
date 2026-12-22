package de.tiktak.grocman.masterdata.domain;

import java.math.BigDecimal;
import org.jspecify.annotations.Nullable;

/**
 * A conversion as read after the transaction (W07.2, W07.3): 1 {@code fromUnit} = {@code factor} × {@code toUnit},
 * valid in both directions (FM-U-2).
 *
 * @param factor with {@value UnitConversion#FACTOR_SCALE} decimal places, as stored
 */
public record ConversionView(long id, long version, ConversionScope scope, UnitSummary fromUnit, UnitSummary toUnit,
        BigDecimal factor, @Nullable String note) {

    static ConversionView of(UnitConversion conversion) {
        return new ConversionView(conversion.getId(), conversion.getVersion(), conversion.getScopeType(),
                UnitSummary.of(conversion.getFromUnit()), UnitSummary.of(conversion.getToUnit()),
                conversion.getFactor(), conversion.getNote().orElse(null));
    }
}
