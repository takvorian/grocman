package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.error.BusinessRuleException;
import de.tiktak.grocman.common.error.ErrorCodes;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.ToLongFunction;
import org.springframework.stereotype.Component;

/**
 * Prices per unit in other units (FM-PR-1, FM-PR-6). A price per unit converts against its amount: 1 kg is 1000 g, so
 * the price per kg is 1000 times the price per g. The arithmetic is exact and rounded once, half up, to
 * {@value ProductPrice#PRICE_SCALE} decimal places.
 *
 * <p>A price per small unit is rounded heavily when it is stored (1.29 for 500 g is 0.0026 per g, which would make 2.60
 * per kg). Therefore the price and the amount of the package are used in its place as long as they still say the same:
 * their quotient, rounded, is the stored price. After a change of the conversions it may not be; then the stored price
 * counts, because history does not change.
 */
@Component
class PriceConversions {

    private final UnitConversionResolver conversions;

    PriceConversions(UnitConversionResolver conversions) {
        this.conversions = conversions;
    }

    /**
     * The price per stock unit of a package.
     *
     * @return empty when it is too large to be stored, or too small and would become 0
     * @throws BusinessRuleException 422 {@code CONVERSION_NOT_FOUND} when the unit of the package does not convert into
     *     the stock unit (FM-U-4)
     */
    Optional<BigDecimal> perStockUnit(Product product, PriceDraft draft, PriceReferences references) {
        ProductBarcode barcode = references.barcode();
        ConversionContext context = barcode == null ? ConversionContexts.of(product)
                : ConversionContexts.of(barcode);
        ExactConversion stockUnit = oneOf(product.getStockUnit(), references.packUnit(), product, context);
        BigDecimal price = stockUnit.scaled(draft.packPrice(), draft.packAmount());
        boolean storable = price.precision() - price.scale() <= ProductPrice.PRICE_INTEGER_DIGITS;
        return storable && !vanishes(draft.packPrice(), price) ? Optional.of(price) : Optional.empty();
    }

    /**
     * Requires that prices of the product can be shown per {@code unit}.
     *
     * @throws BusinessRuleException 422 {@code CONVERSION_NOT_FOUND}
     */
    void requireConvertible(Product product, Unit unit) {
        oneOf(unit, product.getStockUnit(), product, ConversionContexts.of(product));
    }

    /** One {@code unit}, to be expressed in {@code other}. */
    private ExactConversion oneOf(Unit unit, Unit other, Product product, ConversionContext context) {
        return conversions.findExact(List.of(new ConversionQuery(BigDecimal.ONE, unit.getId(), other.getId())),
                context).getFirst().orElseThrow(() -> new BusinessRuleException(ErrorCodes.CONVERSION_NOT_FOUND,
                        other.getName(), unit.getName(), product.getName()));
    }

    /**
     * The prices per another unit, with the conversions of their products; the number of queries does not grow with the
     * number of prices.
     *
     * @param unitIdOf the unit asked for
     * @return one per price, in their order; empty without a conversion, or when it is too large or too small to be
     *     shown
     */
    List<Optional<BigDecimal>> convert(List<ProductPrice> prices, ToLongFunction<ProductPrice> unitIdOf) {
        List<ConversionContext> contexts = prices.stream().map(price -> ConversionContexts.of(price.getProduct())).toList();
        List<ConversionQuery> toRecorded = new ArrayList<>();
        List<ConversionQuery> toPack = new ArrayList<>();
        for (ProductPrice price : prices) {
            long recordedIn = price.getUnit().getId();
            toRecorded.add(new ConversionQuery(BigDecimal.ONE, unitIdOf.applyAsLong(price), recordedIn));
            toPack.add(new ConversionQuery(BigDecimal.ONE, recordedIn, price.getPackUnit().getId()));
        }
        List<Optional<ExactConversion>> found = conversions.findEachExact(joined(toRecorded, toPack),
                joined(contexts, contexts));
        List<Optional<BigDecimal>> converted = new ArrayList<>();
        for (int index = 0; index < prices.size(); index++) {
            ProductPrice price = prices.get(index);
            Optional<ExactConversion> pack = found.get(prices.size() + index);
            converted.add(found.get(index).map(unit -> perUnit(price, unit, pack))
                    .filter(result -> UnitConverter.fitsAmount(result)
                            && !vanishes(price.getPricePerUnit(), result)));
        }
        return converted;
    }

    private static <T> List<T> joined(List<T> first, List<T> second) {
        List<T> joined = new ArrayList<>(first);
        joined.addAll(second);
        return joined;
    }

    private static BigDecimal perUnit(ProductPrice price, ExactConversion unit, Optional<ExactConversion> pack) {
        return pack.filter(content -> content.scaled(price.getPackPrice(), price.getPackAmount())
                        .compareTo(price.getPricePerUnit()) == 0)
                .map(content -> unit.followedBy(content).scaled(price.getPackPrice(), price.getPackAmount()))
                .orElseGet(() -> unit.scaled(price.getPricePerUnit(), BigDecimal.ONE));
    }

    private static boolean vanishes(BigDecimal price, BigDecimal converted) {
        return price.signum() != 0 && converted.signum() == 0;
    }
}
