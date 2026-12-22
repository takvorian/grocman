package de.tiktak.grocman.masterdata.domain;

import java.math.BigDecimal;

/** One amount to convert, for {@link UnitConversionResolver#tryResolveAll}. */
public record ConversionQuery(BigDecimal amount, long fromUnitId, long toUnitId) {
}
