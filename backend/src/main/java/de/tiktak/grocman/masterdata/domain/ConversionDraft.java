package de.tiktak.grocman.masterdata.domain;

import java.math.BigDecimal;
import org.jspecify.annotations.Nullable;

/**
 * A conversion as entered (W07.2, W07.3): 1 {@code fromUnitId} = {@code factor} × {@code toUnitId}.
 *
 * @param factor greater than 0, at most {@value UnitConversion#FACTOR_SCALE} decimal places
 */
public record ConversionDraft(long fromUnitId, long toUnitId, BigDecimal factor, @Nullable String note) {
}
