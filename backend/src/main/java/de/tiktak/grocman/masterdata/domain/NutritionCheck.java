package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.masterdata.persistence.UnitRepository;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * FM-NU-4: judges the nutrition values of products; the reference amount is converted into grams where possible. The
 * number of queries does not grow with the number of products.
 */
@Component
class NutritionCheck {

    /**
     * A product whose values are judged, saved or not.
     *
     * @param productId {@code null} for a new one
     * @param refAmount {@code null} without nutrition table, like {@code refUnitId}
     */
    record Subject(@Nullable Long productId, @Nullable Long parentId, @Nullable BigDecimal refAmount,
            @Nullable Long refUnitId, NutritionValues values) {

        static Subject of(Product product) {
            return new Subject(product.getId(), idOf(product.getParentProduct()), product.getNutritionRefAmount(),
                    product.getNutritionRefUnit() == null ? null : product.getNutritionRefUnit().getId(),
                    product.getNutritionValues());
        }

        /** As the product will be saved. */
        static Subject of(ProductBatch.Checked checked) {
            ProductDraft draft = checked.row().draft();
            NutritionDraft nutrition = draft.nutrition();
            Unit refUnit = checked.references().nutritionRefUnit();
            return new Subject(idOf(checked.row().current()), draft.links().parentProductId(),
                    nutrition == null ? null : ProductDefaults.nutritionRefAmount(nutrition),
                    refUnit == null ? null : refUnit.getId(),
                    nutrition == null ? NutritionValues.UNKNOWN : nutrition.values());
        }

        private static @Nullable Long idOf(@Nullable Product product) {
            return product == null ? null : product.getId();
        }

        private boolean hasReference() {
            return refAmount != null && refUnitId != null;
        }

        private ConversionContext context() {
            return productId == null ? ConversionContext.forNewProduct(parentId)
                    : ConversionContext.forProduct(productId, parentId);
        }
    }

    private final UnitRepository units;
    private final UnitConversionResolver conversions;

    NutritionCheck(UnitRepository units, UnitConversionResolver conversions) {
        this.units = units;
        this.conversions = conversions;
    }

    /** The warnings per product, in the order of the products. */
    List<Set<NutritionWarning>> warnings(List<Subject> products) {
        Map<Subject, BigDecimal> grams = referenceGrams(products.stream().filter(Subject::hasReference).distinct()
                .toList());
        return products.stream().map(product -> product.values().warnings(grams.get(product))).toList();
    }

    /** None without a conversion into grams, or when the user deleted the shipped unit gram. */
    private Map<Subject, BigDecimal> referenceGrams(List<Subject> products) {
        Optional<Unit> gram = products.isEmpty() ? Optional.empty() : units.findByShippedUnit(ShippedUnit.GRAM);
        return gram.map(unit -> referenceGrams(products, unit.getId())).orElse(Map.of());
    }

    private Map<Subject, BigDecimal> referenceGrams(List<Subject> products, long gram) {
        List<ConversionQuery> queries = new ArrayList<>();
        products.forEach(product -> queries.add(new ConversionQuery(product.refAmount(), product.refUnitId(), gram)));
        List<Optional<BigDecimal>> amounts = conversions.convertEach(queries, products.stream().map(Subject::context)
                .toList());
        Map<Subject, BigDecimal> grams = new HashMap<>();
        for (int index = 0; index < products.size(); index++) {
            Subject product = products.get(index);
            amounts.get(index).ifPresent(amount -> grams.put(product, amount));
        }
        return grams;
    }
}
