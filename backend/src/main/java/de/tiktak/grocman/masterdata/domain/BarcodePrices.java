package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.masterdata.persistence.ProductBarcodeRepository;
import de.tiktak.grocman.masterdata.persistence.ProductPriceRepository;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * The last price of the package with a barcode (FM-P-4, FM-PR-5: {@code product_barcode.last_price}). It follows the
 * latest purchase of the barcode that is not excluded, by its date and then in the order of recording. One package is
 * the content of the barcode; without a content, one of the unit that stands for it ({@link BarcodeConversions}).
 *
 * <p>A price typed in at the barcode ({@link TypedPrice}) stays until a purchase that was made on the same day or later
 * is recorded after it, and comes back when the purchases after it no longer count. The callers hold the locks of the
 * products.
 */
@Component
class BarcodePrices {

    private final ProductPriceRepository prices;
    private final ProductBarcodeRepository barcodes;
    private final UnitConversionResolver conversions;

    BarcodePrices(ProductPriceRepository prices, ProductBarcodeRepository barcodes,
            UnitConversionResolver conversions) {
        this.prices = prices;
        this.barcodes = barcodes;
        this.conversions = conversions;
    }

    /** What one package with a barcode is. */
    private record Content(BigDecimal amount, Unit unit) {

        static @Nullable Content of(@Nullable ProductBarcode barcode) {
            if (barcode == null) {
                return null;
            }
            if (barcode.getAmount() != null && barcode.getUnit() != null) {
                return new Content(barcode.getAmount(), barcode.getUnit());
            }
            Unit unit = BarcodeConversions.packageUnit(barcode.getProduct());
            return unit == null ? null : new Content(BigDecimal.ONE, unit);
        }
    }

    /** A bought amount on its way to the unit in which the content of its package is given. */
    private record InPackages(ExactConversion amount, BigDecimal content) {

        BigDecimal priceOfOne(BigDecimal paid) {
            return amount.shareOf(paid, content).rounded(ProductPrice.PRICE_SCALE);
        }

        Quotient count() {
            return amount.dividedBy(content);
        }
    }

    /** One per amount; empty when its package is unknown or the amount does not convert into the content. */
    private List<Optional<InPackages>> inPackages(List<BoughtAmount> amounts) {
        List<@Nullable Content> contents = amounts.stream().map(bought -> Content.of(bought.barcode())).toList();
        List<ConversionQuery> queries = new ArrayList<>();
        List<ConversionContext> contexts = new ArrayList<>();
        for (int index = 0; index < amounts.size(); index++) {
            BoughtAmount bought = amounts.get(index);
            Content content = contents.get(index);
            if (content != null) {
                queries.add(new ConversionQuery(bought.amount(), bought.unit().getId(), content.unit().getId()));
                contexts.add(ConversionContexts.of(bought.product(), bought.barcode()));
            }
        }
        var converted = conversions.findEachExact(queries, contexts).iterator();
        return contents.stream().map(content -> content == null ? Optional.<InPackages>empty()
                : converted.next().map(amount -> new InPackages(amount, content.amount()))).toList();
    }

    /** What one package costs, one per price; empty also when that cannot be stored. */
    List<Optional<BigDecimal>> ofOnePackage(List<ObservedPrice> observed) {
        List<Optional<InPackages>> bought = inPackages(observed.stream().map(price -> new BoughtAmount(
                price.product(), price.store(), price.amount(), price.unit(), price.barcode())).toList());
        List<Optional<BigDecimal>> ofOne = new ArrayList<>();
        for (int index = 0; index < observed.size(); index++) {
            BigDecimal paid = observed.get(index).price();
            ofOne.add(bought.get(index).map(amount -> amount.priceOfOne(paid)).filter(price ->
                    ProductPrice.isStorablePrice(price) && !PriceConversions.vanishes(paid, price)));
        }
        return ofOne;
    }

    /** What whole packages cost at the last price of their barcode, one per amount; empty for anything else. */
    List<Optional<BigDecimal>> ofWholePackages(List<BoughtAmount> amounts) {
        List<Optional<InPackages>> bought = inPackages(amounts);
        List<Optional<BigDecimal>> costs = new ArrayList<>();
        for (int index = 0; index < amounts.size(); index++) {
            ProductBarcode barcode = amounts.get(index).barcode();
            BigDecimal lastPrice = barcode == null ? null : barcode.getLastPrice();
            costs.add(lastPrice == null ? Optional.empty() : bought.get(index).map(InPackages::count)
                    .filter(Quotient::isWhole)
                    .map(count -> count.times(lastPrice).rounded(ProductPrice.PRICE_SCALE)));
        }
        return costs;
    }

    /**
     * The last prices of the barcodes of these entries follow what counts now: the entries were recorded, deleted,
     * excluded as outliers or included again (FM-PR-4). They are what they would be had the entries that do not count
     * never been recorded.
     */
    void follow(List<ProductPrice> changed) {
        Map<Long, ProductBarcode> followed = changed.stream().filter(price -> price.getBarcodePrice() != null)
                .map(ProductPrice::getProductBarcode)
                .collect(Collectors.toMap(ProductBarcode::getId, barcode -> barcode, (first, _) -> first));
        Map<Long, ProductPrice> latest = latest(followed.keySet());
        followed.forEach((id, barcode) -> barcode.followPurchases(latest.get(id)));
        barcodes.flush();
    }

    /** The latest purchase that counts of each barcode, by its id. */
    private Map<Long, ProductPrice> latest(Set<Long> barcodeIds) {
        List<BarcodePriceDay> days = barcodeIds.isEmpty() ? List.of() : prices.findLatestDaysOfBarcodes(barcodeIds);
        if (days.isEmpty()) {
            return Map.of();
        }
        Map<Long, ProductPrice> latest = new HashMap<>();
        prices.findOfBarcodes(barcodeIds, days.stream().map(BarcodePriceDay::date).collect(Collectors.toSet()))
                .stream().sorted(ProductPrice.CHRONOLOGICAL)
                .forEach(price -> latest.put(price.getProductBarcode().getId(), price));
        return latest;
    }
}
