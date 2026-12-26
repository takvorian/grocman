package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.masterdata.domain.Product;
import de.tiktak.grocman.masterdata.domain.ReferencedUnits;
import de.tiktak.grocman.masterdata.domain.Resolution;
import de.tiktak.grocman.masterdata.domain.Unit;
import de.tiktak.grocman.masterdata.domain.UnitReference;
import java.math.BigDecimal;
import java.util.List;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;

/**
 * Amount and unit as a user entered them (API-C-9, FM-U-5), for every booking type. The units of all lines are read
 * together before, with {@code UnitService.findReferenced} (Q-NF-1).
 */
final class EnteredUnits {

    private EnteredUnits() {
    }

    /** An inactive unit is accepted only where the product uses it itself. */
    static @Nullable Unit find(ReferencedUnits named, String field, String value, Product product,
            List<FieldViolation> violations) {
        Unit unit = named.find(new UnitReference(field, value), violations);
        if (unit != null && !unit.isActive() && !isUnitOf(product, unit)) {
            violations.add(new FieldViolation(field, ErrorCodes.FIELD_REFERENCE_INACTIVE));
        }
        return unit;
    }

    /**
     * The amount in the stock unit (FM-U-5). One that does not convert is refused like any other wrong entry, at the
     * unit or the amount of its line.
     *
     * @param path what stands before the names of the fields, e.g. {@code lines[2].}
     * @return {@code null} after adding {@code CONVERSION_NOT_FOUND} or {@code CONVERSION_OUT_OF_RANGE}
     */
    static @Nullable BigDecimal stockAmount(Resolution resolution, String path, Product product,
            List<FieldViolation> violations) {
        return switch (resolution) {
            case Resolution.Resolved resolved -> resolved.result().result();
            case Resolution.NoPath noPath -> {
                violations.add(new FieldViolation(path + "unit", ErrorCodes.CONVERSION_NOT_FOUND,
                        noPath.fromUnit().name(), noPath.toUnit().name(), product.getName()));
                yield null;
            }
            case Resolution.OutOfRange outOfRange -> {
                violations.add(new FieldViolation(path + "amount", ErrorCodes.CONVERSION_OUT_OF_RANGE,
                        outOfRange.fromUnit().name(), outOfRange.toUnit().name()));
                yield null;
            }
        };
    }

    private static boolean isUnitOf(Product product, Unit unit) {
        return Stream.of(product.getStockUnit(), product.getPurchaseUnit(), product.getConsumeUnit())
                .anyMatch(unit::equals);
    }
}
