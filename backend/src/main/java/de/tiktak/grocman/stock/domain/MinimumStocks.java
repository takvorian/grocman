package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.masterdata.domain.ConversionContext;
import de.tiktak.grocman.masterdata.domain.ConversionSum;
import de.tiktak.grocman.masterdata.domain.ConvertedSum;
import de.tiktak.grocman.masterdata.domain.UnitConversionResolver;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/** The one place that compares the stock of products with their minimum stock (FM-S-3, FM-P-2). */
@Component
class MinimumStocks {

    private final UnitConversionResolver resolver;

    MinimumStocks(UnitConversionResolver resolver) {
        this.resolver = resolver;
    }

    /** Stock that converts alike: of one product, bought with one barcode or without any. */
    private record Source(StockedProduct product, @Nullable Long barcodeId) {

        private ConversionSum.Part part(BigDecimal amount) {
            return new ConversionSum.Part(amount, product.stockUnitId(), barcodeId == null
                    ? ConversionContext.forProduct(product.id(), product.parentProductId())
                    : ConversionContext.forBarcode(barcodeId, product.id(), product.parentProductId()));
        }
    }

    /** By product id; products without a minimum stock are missing. */
    Map<Long, MinimumStock> of(HouseStock stock, StatusRules rules) {
        List<StockedProduct> products = stock.products().stream().filter(StockedProduct::hasMinimum).toList();
        List<ConvertedSum> available = resolver.sumEach(products.stream()
                .map(product -> available(product, stock, rules)).toList());
        Map<Long, MinimumStock> minimums = new HashMap<>();
        for (int index = 0; index < products.size(); index++) {
            ConvertedSum sum = available.get(index);
            minimums.put(products.get(index).id(), new MinimumStock(products.get(index).minStockAmount(),
                    sum.amount(), !sum.complete()));
        }
        return minimums;
    }

    /**
     * The stock of the product and of its child products, as far as it counts: in every state, also past a best-before
     * date, but not what is to be discarded (FM-S-6), which a shopping list has to replace (FM-SH-8).
     */
    private static ConversionSum available(StockedProduct product, HouseStock stock, StatusRules rules) {
        Map<Source, BigDecimal> amounts = new LinkedHashMap<>();
        Stream.concat(Stream.of(product), stock.childrenOf(product).stream())
                .flatMap(owner -> stock.entriesOf(owner).stream()
                        .filter(entry -> !rules.isToDiscard(entry, owner.dueType()) && countsOpened(entry, product))
                        .map(entry -> Map.entry(new Source(owner, entry.productBarcodeId()), entry.amount())))
                .forEach(amount -> amounts.merge(amount.getKey(), amount.getValue(), BigDecimal::add));
        return new ConversionSum(amounts.entrySet().stream()
                .map(amount -> amount.getKey().part(amount.getValue())).toList(), product.stockUnitId());
    }

    /** Whether opened stock counts is decided by the product that has the minimum, also for its child products. */
    private static boolean countsOpened(OpenEntry entry, StockedProduct withMinimum) {
        return !entry.opened() || !withMinimum.openedCountsAsMissing();
    }
}
