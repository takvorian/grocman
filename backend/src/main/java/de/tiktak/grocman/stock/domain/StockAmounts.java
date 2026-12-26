package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.masterdata.domain.ConversionContexts;
import de.tiktak.grocman.masterdata.domain.ConversionQuery;
import de.tiktak.grocman.masterdata.domain.Product;
import de.tiktak.grocman.masterdata.domain.Resolution;
import de.tiktak.grocman.masterdata.domain.Unit;
import de.tiktak.grocman.masterdata.domain.UnitConversionResolver;
import de.tiktak.grocman.masterdata.domain.UnitSummary;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * The one place that chooses the second unit of a stock amount (FM-U-8): the purchase unit of the product, else its
 * consume unit; the first of them that is not the stock unit and into which the amount converts. The package of the
 * barcode an entry was bought with counts before that of the product. All amounts of a list are converted together.
 */
@Component
class StockAmounts {

    private final UnitConversionResolver resolver;

    StockAmounts(UnitConversionResolver resolver) {
        this.resolver = resolver;
    }

    /**
     * An amount to show.
     *
     * @param amount in the stock unit of {@code product}
     * @param productBarcodeId the barcode it was bought with
     */
    record Item(Product product, @Nullable Long productBarcodeId, BigDecimal amount) {

        private List<Unit> candidates() {
            return Stream.of(product.getPurchaseUnit(), product.getConsumeUnit())
                    .filter(unit -> unit != null && !unit.equals(product.getStockUnit())).distinct().toList();
        }
    }

    /** One amount per item, in their order. */
    List<StockAmount> describe(List<Item> items) {
        Iterator<Resolution> resolutions = resolve(items).iterator();
        return items.stream().map(item -> {
            StockAmount.SecondAmount second = null;
            for (int candidate = 0; candidate < item.candidates().size(); candidate++) {
                Resolution resolution = resolutions.next();
                if (second == null && resolution instanceof Resolution.Resolved resolved) {
                    second = new StockAmount.SecondAmount(resolved.result().result(), resolved.result().toUnit());
                }
            }
            return new StockAmount(item.amount(), UnitSummary.of(item.product().getStockUnit()), second);
        }).toList();
    }

    private List<Resolution> resolve(List<Item> items) {
        List<ConversionQuery> queries = new ArrayList<>();
        List<Item> owners = new ArrayList<>();
        items.forEach(item -> item.candidates().forEach(unit -> {
            queries.add(new ConversionQuery(item.amount(), item.product().getStockUnit().getId(), unit.getId()));
            owners.add(item);
        }));
        return queries.isEmpty() ? List.of() : resolver.tryResolveEach(queries, owners.stream()
                .map(item -> ConversionContexts.withBarcode(item.product(), item.productBarcodeId())).toList());
    }
}
