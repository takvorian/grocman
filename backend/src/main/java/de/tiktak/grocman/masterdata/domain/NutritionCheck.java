package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.masterdata.persistence.UnitRepository;
import java.math.BigDecimal;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/** FM-NU-4: judges the nutrition values of a product; the reference amount is converted into grams where possible. */
@Component
class NutritionCheck {

    private final UnitRepository units;
    private final UnitConversionResolver conversions;

    NutritionCheck(UnitRepository units, UnitConversionResolver conversions) {
        this.units = units;
        this.conversions = conversions;
    }

    Set<NutritionWarning> warnings(Product product) {
        return product.getNutritionValues().warnings(referenceGrams(product));
    }

    /** {@code null} without a conversion into grams, or when the user deleted the shipped unit gram. */
    private @Nullable BigDecimal referenceGrams(Product product) {
        Unit refUnit = product.getNutritionRefUnit();
        BigDecimal refAmount = product.getNutritionRefAmount();
        Unit gram = units.findByShippedUnit(ShippedUnit.GRAM).orElse(null);
        if (refUnit == null || refAmount == null || gram == null) {
            return null;
        }
        Product parent = product.getParentProduct();
        ConversionContext context = ConversionContext.forProduct(product.getId(),
                parent == null ? null : parent.getId());
        return conversions.tryResolve(refAmount, refUnit.getId(), gram.getId(), context)
                instanceof Resolution.Resolved resolved ? resolved.result().result() : null;
    }
}
