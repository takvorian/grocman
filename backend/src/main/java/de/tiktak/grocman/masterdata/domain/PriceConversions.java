package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.error.BusinessRuleException;
import de.tiktak.grocman.common.error.ErrorCodes;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.ToLongFunction;
import org.springframework.stereotype.Component;

/**
 * Prices per unit in the stock unit and in other units (FM-PR-1, FM-PR-6).
 *
 * <p>How much of the stock unit a package holds is converted once, when its price is recorded, and stored with the
 * entry: a conversion changed later does not rewrite history (FM-PR-8). For another unit that amount is converted on,
 * and the price of the package is divided by it. The rounded price per stock unit is never converted: 1.29 for 500 g
 * is 0.0026 per g, which would make 2.60 per kg instead of 2.58. The arithmetic is exact and rounded once, half up, to
 * {@value ProductPrice#PRICE_SCALE} decimal places.
 */
@Component
class PriceConversions {

    private final UnitConversionResolver conversions;

    PriceConversions(UnitConversionResolver conversions) {
        this.conversions = conversions;
    }

    /**
     * What a package holds and costs in the stock unit; the content of its barcode counts (FM-U-3).
     *
     * @return empty when the amount or the price is too large to be stored, or too small and would become 0
     * @throws BusinessRuleException 422 {@code CONVERSION_NOT_FOUND} when the unit of the package does not convert into
     *     the stock unit (FM-U-4)
     */
    Optional<StockUnitPrice> perStockUnit(Product product, PriceDraft draft, PriceReferences references) {
        BigDecimal amount = require(draft.packAmount(), references.packUnit(), product.getStockUnit(), product,
                ConversionContexts.of(product, references.barcode())).rounded();
        if (amount.signum() == 0 || !UnitConverter.fitsAmount(amount)) {
            return Optional.empty();
        }
        BigDecimal price = draft.packPrice().divide(amount, ProductPrice.PRICE_SCALE, RoundingMode.HALF_UP);
        return ProductPrice.isStorablePrice(price) && !vanishes(draft.packPrice(), price)
                ? Optional.of(new StockUnitPrice(amount, price)) : Optional.empty();
    }

    /**
     * Requires that prices of the product can be shown per {@code unit}.
     *
     * @throws BusinessRuleException 422 {@code CONVERSION_NOT_FOUND}
     */
    void requireConvertible(Product product, Unit unit) {
        require(BigDecimal.ONE, product.getStockUnit(), unit, product, ConversionContexts.of(product, null));
    }

    private ExactConversion require(BigDecimal amount, Unit from, Unit to, Product product,
            ConversionContext context) {
        return conversions.findExact(List.of(new ConversionQuery(amount, from.getId(), to.getId())), context)
                .getFirst().orElseThrow(() -> new BusinessRuleException(ErrorCodes.CONVERSION_NOT_FOUND,
                        from.getName(), to.getName(), product.getName()));
    }

    /**
     * The prices per another unit, with the conversions of their barcodes and products; the number of queries does not
     * grow with the number of prices.
     *
     * @param unitIdOf the unit asked for
     * @return one per price, in their order; empty without a conversion from the stock unit it was recorded in, or when
     *     the price is too large or too small to be shown
     */
    List<Optional<ConvertedPrice>> convert(List<ProductPrice> prices, ToLongFunction<ProductPrice> unitIdOf) {
        List<ConversionQuery> queries = prices.stream().map(price -> new ConversionQuery(price.getStockAmount(),
                price.getUnit().getId(), unitIdOf.applyAsLong(price))).toList();
        List<ConversionContext> contexts = prices.stream()
                .map(price -> ConversionContexts.of(price.getProduct(), price.getProductBarcode())).toList();
        List<Optional<ExactConversion>> contents = conversions.findEachExact(queries, contexts);
        List<Optional<ConvertedPrice>> converted = new ArrayList<>();
        for (int index = 0; index < prices.size(); index++) {
            BigDecimal packPrice = prices.get(index).getPackPrice();
            converted.add(contents.get(index).map(content -> new ConvertedPrice(content,
                    content.shareOf(packPrice, BigDecimal.ONE))).filter(price -> isShowable(packPrice, price)));
        }
        return converted;
    }

    private static boolean isShowable(BigDecimal packPrice, ConvertedPrice price) {
        return UnitConverter.fitsAmount(price.perUnit()) && !vanishes(packPrice, price.perUnit());
    }

    private static boolean vanishes(BigDecimal price, BigDecimal converted) {
        return price.signum() != 0 && converted.signum() == 0;
    }
}
