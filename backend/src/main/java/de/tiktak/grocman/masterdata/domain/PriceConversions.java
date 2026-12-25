package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.error.BusinessRuleException;
import de.tiktak.grocman.common.error.ErrorCodes;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.ToLongFunction;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * Prices per unit in the stock unit and in other units (FM-PR-1, FM-PR-6).
 *
 * <p>How much of the stock unit a package holds is converted once, when its price is recorded, and stored with the
 * entry: a conversion changed later does not rewrite history (FM-PR-8). It is a step of the calculation and no amount
 * of the stock, so it has {@value ProductPrice#STOCK_AMOUNT_SCALE} decimal places: with four, a piece of a pack of six
 * (0.1667 of it) for 1.00 would make 5.9988 per pack.
 *
 * <p>Every price per unit is the price of the package divided by that content, converted on where another unit is
 * asked for. The arithmetic is exact and rounded once, half up, to {@value ProductPrice#PRICE_SCALE} decimal places; a
 * rounded price per unit is never calculated with: 1.29 for 500 g is 0.0026 per g, which would make 2.60 per kg instead
 * of 2.58.
 */
@Component
class PriceConversions {

    private final UnitConversionResolver conversions;

    PriceConversions(UnitConversionResolver conversions) {
        this.conversions = conversions;
    }

    /**
     * What a package holds and costs in the present stock unit; the content of its barcode counts (FM-U-3).
     *
     * @return empty when the content or the price is too large to be stored, or too small and would become 0
     * @throws BusinessRuleException 422 {@code CONVERSION_NOT_FOUND} when the unit of the package does not convert into
     *     the stock unit (FM-U-4)
     */
    Optional<StockUnitPrice> perStockUnit(Product product, PriceDraft draft, PriceReferences references) {
        BigDecimal content = require(draft.packAmount(), references.packUnit(), product.getStockUnit(), product,
                ConversionContexts.of(product, references.barcode())).rounded(ProductPrice.STOCK_AMOUNT_SCALE);
        return content.signum() == 0 || !UnitConverter.fitsAmount(content) ? Optional.empty()
                : perUnit(draft.packPrice(), content, product.getStockUnit());
    }

    /**
     * The price per {@code unit} of a package whose content in it is known.
     *
     * @return empty when the price is too large to be stored, or too small and would become 0
     */
    Optional<StockUnitPrice> perUnit(BigDecimal packPrice, BigDecimal content, Unit unit) {
        BigDecimal price = new Quotient(packPrice, content).rounded(ProductPrice.PRICE_SCALE);
        return ProductPrice.isStorablePrice(price) && !vanishes(packPrice, price)
                ? Optional.of(new StockUnitPrice(unit, content, price)) : Optional.empty();
    }

    /**
     * Requires that prices of the product can be shown per {@code unit}: its stock unit converts into it, or is the
     * package of a barcode whose content does.
     *
     * @throws BusinessRuleException 422 {@code CONVERSION_NOT_FOUND}
     */
    void requireConvertible(Product product, Unit unit) {
        Unit stockUnit = product.getStockUnit();
        ConversionContext context = ConversionContexts.of(product, null);
        List<ConversionQuery> contents = conversions.findPackagesOfProduct(product.getId()).stream()
                .filter(content -> content.fromUnitId() == stockUnit.getId())
                .map(content -> new ConversionQuery(BigDecimal.ONE, content.toUnitId(), unit.getId())).toList();
        if (conversions.findExact(contents, context).stream().allMatch(Optional::isEmpty)) {
            require(BigDecimal.ONE, stockUnit, unit, product, context);
        }
    }

    private ExactConversion require(BigDecimal amount, Unit from, Unit to, Product product,
            ConversionContext context) {
        return conversions.findExact(List.of(new ConversionQuery(amount, from.getId(), to.getId())), context)
                .getFirst().orElseThrow(() -> new BusinessRuleException(ErrorCodes.CONVERSION_NOT_FOUND,
                        from.getName(), to.getName(), product.getName()));
    }

    /**
     * The prices per another unit. A barcode says what its own package holds and nothing else: a price recorded for
     * packages of its barcode goes on with their content. Everything else is converted as the product does it, so that
     * "per package" means the package of the product for every entry, whatever sizes were bought. The number of queries
     * does not grow with the number of prices.
     *
     * @param unitIdOf the unit asked for
     * @return one per price, in their order; empty without a conversion from the stock unit it was recorded in, or when
     *     the price is too large or too small to be shown
     */
    List<Optional<ConvertedPrice>> convert(List<ProductPrice> prices, ToLongFunction<ProductPrice> unitIdOf) {
        List<Optional<ConversionStep>> packages = packages(prices);
        List<ConversionQuery> queries = new ArrayList<>();
        for (int index = 0; index < prices.size(); index++) {
            ProductPrice price = prices.get(index);
            queries.add(new ConversionQuery(price.getStockAmount(),
                    packages.get(index).map(ConversionStep::toUnitId).orElse(price.getUnit().getId()),
                    unitIdOf.applyAsLong(price)));
        }
        List<Optional<ExactConversion>> found = conversions.findEachExact(queries,
                prices.stream().map(price -> ConversionContexts.of(price.getProduct(), null)).toList());
        List<Optional<ConvertedPrice>> converted = new ArrayList<>();
        for (int index = 0; index < prices.size(); index++) {
            BigDecimal packPrice = prices.get(index).getPackPrice();
            converted.add(content(queries.get(index), packages.get(index), found.get(index))
                    .map(content -> new ConvertedPrice(content, content.shareOf(packPrice, BigDecimal.ONE)))
                    .filter(price -> isShowable(packPrice, price)));
        }
        return converted;
    }

    /** For each price whose content counts packages of its barcode, what one of them holds. */
    private List<Optional<ConversionStep>> packages(List<ProductPrice> prices) {
        Map<Long, ConversionStep> contents = conversions.findPackages(prices.stream()
                .map(ProductPrice::getProductBarcode).filter(Objects::nonNull).map(ProductBarcode::getId)
                .collect(Collectors.toSet()));
        return prices.stream().map(price -> Optional.ofNullable(price.getProductBarcode())
                .map(barcode -> contents.get(barcode.getId()))
                .filter(content -> content.fromUnitId() == price.getUnit().getId())).toList();
    }

    /**
     * @param query from the content of the barcode's package, if there is one, else from the recorded unit
     * @param found its conversion. Without one, packages are still packages: nothing but the barcode knows their
     *     content, so there is no other package the price could be shown for
     */
    private static Optional<ExactConversion> content(ConversionQuery query, Optional<ConversionStep> ownPackage,
            Optional<ExactConversion> found) {
        if (ownPackage.isEmpty()) {
            return found;
        }
        ConversionStep content = ownPackage.get();
        return found.map(conversion -> conversion.startingWith(content))
                .or(() -> content.fromUnitId() == query.toUnitId()
                        ? Optional.of(new ExactConversion(query.amount(), List.of())) : Optional.empty());
    }

    private static boolean isShowable(BigDecimal packPrice, ConvertedPrice price) {
        return UnitConverter.fitsAmount(price.perUnit()) && !vanishes(packPrice, price.perUnit());
    }

    private static boolean vanishes(BigDecimal price, BigDecimal converted) {
        return price.signum() != 0 && converted.signum() == 0;
    }
}
