package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.error.NotFoundException;
import de.tiktak.grocman.masterdata.persistence.ProductRepository;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Nutrition values of amounts (FM-NU-5), for recipes, meal plan, stock and the product page: an amount in any unit is
 * converted into the reference unit of the product's nutrition table (FM-U-3) and the values are scaled with it.
 */
@Service
public class NutritionService {

    private final ProductRepository products;
    private final UnitConversionResolver conversions;

    NutritionService(ProductRepository products, UnitConversionResolver conversions) {
        this.products = products;
        this.conversions = conversions;
    }

    /**
     * The nutrition values of amounts of one product. The conversions are loaded once, however many amounts are asked
     * for. The arithmetic is exact along the path; only the values are rounded, never the converted amount.
     *
     * @param context the conversions that count, of this product or of one of its barcodes ({@link ConversionContext},
     *     {@link ConversionContexts})
     * @throws IllegalArgumentException when the context belongs to another product or to none: an error of the caller
     * @return one result per amount, in their order
     * @throws NotFoundException 404 when the product does not exist
     * @throws de.tiktak.grocman.common.error.ValidationException 400 {@code UNIT_UNKNOWN} on {@code [i].from}; units
     *     read from stored records always exist
     */
    @Transactional(readOnly = true)
    public List<NutritionOfAmount> ofAmounts(long productId, List<NutritionQuery> amounts, ConversionContext context) {
        if (!context.productId().equals(Optional.of(productId))) {
            throw new IllegalArgumentException("The conversion context is not the one of the product");
        }
        Product product = NamedRecords.find(products, productId);
        Unit refUnit = product.getNutritionRefUnit();
        BigDecimal refAmount = product.getNutritionRefAmount();
        if (refUnit == null || refAmount == null) {
            return amounts.stream().map(amount -> notComputable(NutritionGap.NO_NUTRITION_TABLE)).toList();
        }
        List<ConversionQuery> queries = amounts.stream()
                .map(amount -> new ConversionQuery(amount.amount(), amount.unitId(), refUnit.getId())).toList();
        return conversions.findExact(queries, context).stream()
                .map(converted -> converted.map(amount -> scaled(product.getNutritionValues(), refAmount, amount))
                        .orElse(notComputable(NutritionGap.NO_CONVERSION))).toList();
    }

    private static NutritionOfAmount scaled(NutritionValues table, BigDecimal refAmount, ExactConversion amount) {
        NutritionValues values = table.map(value -> amount.scaled(value, refAmount));
        return values.fitAmounts() ? new NutritionOfAmount.Computed(values)
                : notComputable(NutritionGap.OUT_OF_RANGE);
    }

    private static NutritionOfAmount notComputable(NutritionGap reason) {
        return new NutritionOfAmount.NotComputable(reason);
    }
}
