package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.masterdata.domain.ConversionContext;
import de.tiktak.grocman.masterdata.domain.ConversionQuery;
import de.tiktak.grocman.masterdata.domain.Resolution;
import de.tiktak.grocman.masterdata.domain.UnitConversionResolver;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * The one place that compares the stock of products with their minimum stock (FM-S-3, FM-P-2). Whether opened stock
 * counts is decided by the product that has the minimum, also for the stock of its child products.
 */
@Component
class MinimumStocks {

    private final UnitConversionResolver resolver;

    MinimumStocks(UnitConversionResolver resolver) {
        this.resolver = resolver;
    }

    /**
     * Stock of a child product to be converted for its parent: packages of one barcode are added up first, so that
     * three thirds are one.
     */
    private record Portion(StockedProduct parent, StockedProduct child, @Nullable Long barcodeId) {

        private ConversionContext context() {
            return barcodeId == null ? ConversionContext.forProduct(child.id(), parent.id())
                    : ConversionContext.forBarcode(barcodeId, child.id(), parent.id());
        }
    }

    /** What has been counted for a product so far. */
    private static final class Count {

        private BigDecimal available = BigDecimal.ZERO;
        private boolean incomplete;

        private void add(BigDecimal amount) {
            available = available.add(amount);
        }
    }

    /** By product id; products without a minimum stock are missing. */
    Map<Long, MinimumStock> of(HouseStock stock) {
        Map<Long, Count> counts = new HashMap<>();
        Map<Portion, BigDecimal> toConvert = new HashMap<>();
        List<StockedProduct> products = stock.products().stream().filter(StockedProduct::hasMinimum).toList();
        for (StockedProduct product : products) {
            Count count = new Count();
            counts.put(product.id(), count);
            counted(stock.entriesOf(product), product).forEach(entry -> count.add(entry.amount()));
            for (StockedProduct child : stock.childrenOf(product)) {
                for (OpenEntry entry : counted(stock.entriesOf(child), product)) {
                    if (child.stockUnitId() == product.stockUnitId()) {
                        count.add(entry.amount());
                    } else {
                        toConvert.merge(new Portion(product, child, entry.productBarcodeId()), entry.amount(),
                                BigDecimal::add);
                    }
                }
            }
        }
        convert(toConvert, counts);
        return products.stream().collect(Collectors.toMap(StockedProduct::id, product -> {
            Count count = counts.get(product.id());
            return new MinimumStock(product.minStockAmount(), count.available, count.incomplete);
        }));
    }

    private static List<OpenEntry> counted(List<OpenEntry> entries, StockedProduct product) {
        return product.openedCountsAsMissing() ? entries.stream().filter(entry -> !entry.opened()).toList() : entries;
    }

    private void convert(Map<Portion, BigDecimal> amounts, Map<Long, Count> counts) {
        if (amounts.isEmpty()) {
            return;
        }
        List<Portion> portions = List.copyOf(amounts.keySet());
        List<ConversionQuery> queries = new ArrayList<>();
        portions.forEach(portion -> queries.add(new ConversionQuery(amounts.get(portion),
                portion.child().stockUnitId(), portion.parent().stockUnitId())));
        List<Resolution> resolutions = resolver.tryResolveEach(queries,
                portions.stream().map(Portion::context).toList());
        for (int index = 0; index < portions.size(); index++) {
            Count count = counts.get(portions.get(index).parent().id());
            if (resolutions.get(index) instanceof Resolution.Resolved resolved) {
                count.add(resolved.result().result());
            } else {
                count.incomplete = true;
            }
        }
    }
}
