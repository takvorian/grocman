package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.NotFoundException;
import de.tiktak.grocman.masterdata.domain.InstallationCalendar;
import de.tiktak.grocman.masterdata.domain.PriceHistory;
import de.tiktak.grocman.masterdata.domain.PriceHistoryQuery;
import de.tiktak.grocman.masterdata.domain.PriceHistoryService;
import de.tiktak.grocman.masterdata.domain.PriceStatistics;
import de.tiktak.grocman.masterdata.domain.Product;
import de.tiktak.grocman.masterdata.domain.RecordRef;
import de.tiktak.grocman.masterdata.domain.RecordReferences;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The key figures of a product (W04.2). Each comes from the one place that knows it; all see the same state of the
 * database. They are those of the product itself: its child products have stock, prices and bookings of their own.
 */
@Service
public class ProductFiguresService {

    /** The default period, every store, the stock unit. */
    private static final PriceHistoryQuery USUAL_HISTORY = new PriceHistoryQuery(null, null, null, null);

    private final ProductStockService stocks;
    private final RecordReferences references;
    private final PriceHistoryService prices;
    private final LastPurchases purchases;
    private final ProductUsages usages;
    private final InstallationCalendar calendar;

    ProductFiguresService(ProductStockService stocks, RecordReferences references, PriceHistoryService prices,
            LastPurchases purchases, ProductUsages usages, InstallationCalendar calendar) {
        this.stocks = stocks;
        this.references = references;
        this.prices = prices;
        this.purchases = purchases;
        this.usages = usages;
        this.calendar = calendar;
    }

    /**
     * @param withAveragePrice whether the reader may see what follows from the price history (D63)
     * @throws NotFoundException 404 when the product does not exist
     */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public ProductFigures of(long productId, boolean withAveragePrice) {
        ProductStockDetails stock = stocks.findDetails(productId)
                .orElseThrow(() -> new NotFoundException(ErrorCodes.NOT_FOUND));
        Product product = references.findProducts(List.of(productId)).get(productId);
        return new ProductFigures(RecordRef.of(product), stock, withAveragePrice ? averagePrice(productId) : null,
                purchases.find(productId).orElse(null), usages.of(product));
    }

    private ProductFigures.AveragePrice averagePrice(long productId) {
        PriceHistory history = prices.history(productId, USUAL_HISTORY);
        PriceStatistics statistics = history.statistics();
        int notComparable = Math.toIntExact(history.entries().stream()
                .filter(entry -> entry.price() == null && !entry.recorded().excluded()).count());
        return new ProductFigures.AveragePrice(history.from(), calendar.today(), history.unit(),
                statistics == null ? null : statistics.mean(), statistics == null ? 0 : statistics.count(),
                notComparable, readable(prices.readable(productId, USUAL_HISTORY, history)));
    }

    private static ProductFigures.@Nullable ReadablePrice readable(PriceHistory history) {
        PriceStatistics statistics = history.statistics();
        return statistics == null ? null
                : new ProductFigures.ReadablePrice(history.unit(), statistics.mean(), statistics.count());
    }
}
