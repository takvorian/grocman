package de.tiktak.grocman.masterdata.domain;

import java.math.BigDecimal;
import java.util.List;
import java.util.stream.Stream;

/** Amounts in different units that are added up in one unit (FM-P-2), see {@link UnitConversionResolver#sumEach}. */
public record ConversionSum(List<Part> parts, long toUnitId) {

    /** @param context says which conversions count for this amount */
    public record Part(BigDecimal amount, long unitId, ConversionContext context) {
    }

    /** Without the parts that are in the unit of the sum already. */
    Stream<Part> partsToConvert() {
        return parts.stream().filter(this::isToConvert);
    }

    boolean isToConvert(Part part) {
        return part.unitId() != toUnitId;
    }
}
