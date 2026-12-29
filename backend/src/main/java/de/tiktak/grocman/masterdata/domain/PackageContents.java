package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.masterdata.persistence.ProductPriceRepository;
import de.tiktak.grocman.masterdata.persistence.UnitConversionRepository;
import de.tiktak.grocman.masterdata.persistence.UnitRepository;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * Products that keep their stock unit but get another purchase unit, which takes the conversion "1 package = content"
 * away from the unit that stood for the package until now (FM-P-4, {@link BarcodeConversions}). That is refused while
 * something recorded in that unit is read with it: a stock entry, a booking or a price of the barcode, which would
 * lose its meaning in every other unit (FM-U-3, D40, D68). What was recorded in another unit reads by itself and
 * refuses nothing, nor does a barcode with nothing recorded.
 *
 * <p>Nothing is lost either when the product says the same without its barcodes: a conversion of its own (or of its
 * parent product, or a global one) from the package into exactly the same content. One that says something else is no
 * substitute.
 *
 * <p>A change of the stock unit is judged by {@link StockUnitChanges}. Known limits: not judged is what takes a
 * conversion away without another purchase unit. A unit whose kind was changed counts with the next save of its
 * products; a conversion of the product that replaced the barcodes can be deleted afterwards; and a product whose
 * purchase unit was changed thanks to a conversion of its parent product can lose that parent afterwards.
 */
@Component
class PackageContents {

    private final UnitRepository units;
    private final UnitConversionRepository conversions;
    private final ProductPriceRepository prices;
    private final StockPackages stock;
    private final UnitConversionResolver resolver;

    PackageContents(UnitRepository units, UnitConversionRepository conversions, ProductPriceRepository prices,
            StockPackages stock, UnitConversionResolver resolver) {
        this.units = units;
        this.conversions = conversions;
        this.prices = prices;
        this.stock = stock;
        this.resolver = resolver;
    }

    /**
     * What refuses the products among these whose recorded packages would lose their content, by their ids. The number
     * of queries does not grow with the number of products.
     *
     * @param subjects each product at most once, locked by the caller
     */
    Map<Long, FieldViolation> losses(List<ProductRules.Subject> subjects) {
        Map<Long, ProductLinks> changed = subjects.stream().filter(ProductRules.Subject::changesPurchaseUnitOnly)
                .collect(Collectors.toMap(subject -> subject.current().getId(), subject -> subject.draft().links()));
        if (changed.isEmpty()) {
            return Map.of();
        }
        Map<Long, FieldViolation> losses = new HashMap<>();
        for (UnitConversion lost : withoutSubstitute(recorded(taken(changed)), changed)) {
            Product product = lost.getProductBarcode().getProduct();
            losses.putIfAbsent(product.getId(), new FieldViolation(ProductReferenceFinder.PURCHASE_UNIT_FIELD,
                    ErrorCodes.PACKAGE_CONTENT_IN_USE, lost.getFromUnit().getName(), product.getName()));
        }
        return losses;
    }

    /** The conversions of the barcodes that their unit loses. A unit that does not exist is refused elsewhere. */
    private List<UnitConversion> taken(Map<Long, ProductLinks> changed) {
        Set<Long> named = changed.values().stream().map(ProductLinks::purchaseUnitId).filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<Long, Unit> found = named.isEmpty() ? Map.of() : units.findAllById(named).stream()
                .collect(Collectors.toMap(Unit::getId, Function.identity()));
        return conversions.findOfBarcodesByProductIds(changed.keySet()).stream().filter(conversion -> {
            Product product = conversion.getProductBarcode().getProduct();
            Long purchaseUnitId = changed.get(product.getId()).purchaseUnitId();
            Unit purchaseUnit = purchaseUnitId == null ? null : found.get(purchaseUnitId);
            return (purchaseUnitId == null || purchaseUnit != null) && !conversion.getFromUnit()
                    .equals(BarcodeConversions.packageUnit(purchaseUnit, product.getStockUnit()));
        }).toList();
    }

    /** Those among them that something was recorded in. */
    private List<UnitConversion> recorded(List<UnitConversion> taken) {
        if (taken.isEmpty()) {
            return List.of();
        }
        List<Long> barcodeIds = taken.stream().map(UnitConversion::getScopeOwnerId).toList();
        Set<CountedPackage> counted = new HashSet<>(prices.findCountedPackages(barcodeIds));
        counted.addAll(stock.countedWith(barcodeIds));
        return taken.stream().filter(conversion -> counted.contains(new CountedPackage(conversion.getScopeOwnerId(),
                conversion.getFromUnit().getId()))).toList();
    }

    /** Those whose content the product itself does not say as well, with the parent it is to have. */
    private List<UnitConversion> withoutSubstitute(List<UnitConversion> recorded, Map<Long, ProductLinks> changed) {
        List<Optional<ExactConversion>> substitutes = recorded.isEmpty() ? List.of() : resolver.findEachExact(
                recorded.stream().map(conversion -> new ConversionQuery(BigDecimal.ONE,
                        conversion.getFromUnit().getId(), conversion.getToUnit().getId())).toList(),
                recorded.stream().map(conversion -> context(conversion.getProductBarcode().getProduct(), changed))
                        .toList());
        List<UnitConversion> lost = new ArrayList<>();
        for (int index = 0; index < recorded.size(); index++) {
            UnitConversion conversion = recorded.get(index);
            if (substitutes.get(index).filter(same -> same.isExactly(conversion.getFactor())).isEmpty()) {
                lost.add(conversion);
            }
        }
        return lost;
    }

    private static ConversionContext context(Product product, Map<Long, ProductLinks> changed) {
        @Nullable Long parentId = changed.get(product.getId()).parentProductId();
        return ConversionContext.forProduct(product.getId(), parentId);
    }
}
