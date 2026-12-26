package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.masterdata.domain.Product;
import de.tiktak.grocman.masterdata.domain.Unit;
import de.tiktak.grocman.masterdata.domain.UnitReference;
import de.tiktak.grocman.masterdata.domain.UnitService;
import de.tiktak.grocman.masterdata.domain.UnitSummary;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/** The unit a user entered an amount in, by id or abbreviation (API-C-9), for every booking type. */
@Component
class EnteredUnits {

    private final UnitService units;
    private final EntityManager entityManager;

    EnteredUnits(UnitService units, EntityManager entityManager) {
        this.units = units;
        this.entityManager = entityManager;
    }

    /** An inactive unit is accepted only where the product uses it itself. */
    @Nullable Unit find(String field, String value, Product product, List<FieldViolation> violations) {
        try {
            UnitSummary found = units.requireReferenced(new UnitReference(field, value));
            Unit unit = entityManager.getReference(Unit.class, found.id());
            if (!found.active() && !isUnitOf(product, unit)) {
                violations.add(new FieldViolation(field, ErrorCodes.FIELD_REFERENCE_INACTIVE));
            }
            return unit;
        } catch (ValidationException unknown) {
            violations.addAll(unknown.getViolations());
            return null;
        }
    }

    private static boolean isUnitOf(Product product, Unit unit) {
        return Stream.of(product.getStockUnit(), product.getPurchaseUnit(), product.getConsumeUnit())
                .anyMatch(unit::equals);
    }
}
