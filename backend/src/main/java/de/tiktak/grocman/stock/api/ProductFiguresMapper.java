package de.tiktak.grocman.stock.api;

import de.tiktak.grocman.common.api.UnitAmount;
import de.tiktak.grocman.common.api.UnitRef;
import de.tiktak.grocman.stock.api.ProductFiguresResponse.AveragePriceResponse;
import de.tiktak.grocman.stock.api.ProductFiguresResponse.LastPurchaseResponse;
import de.tiktak.grocman.stock.api.ProductFiguresResponse.ReadablePriceResponse;
import de.tiktak.grocman.stock.api.ProductFiguresResponse.StockFiguresResponse;
import de.tiktak.grocman.stock.api.ProductFiguresResponse.UsageResponse;
import de.tiktak.grocman.stock.api.ProductFiguresResponse.UsedAmountResponse;
import de.tiktak.grocman.stock.domain.LastPurchase;
import de.tiktak.grocman.stock.domain.ProductFigures;
import de.tiktak.grocman.stock.domain.ProductStockDetails;
import de.tiktak.grocman.stock.domain.ProductUsage;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/** Maps the key figures of a product. */
@Component
public class ProductFiguresMapper {

    public ProductFiguresResponse toResponse(ProductFigures figures) {
        return new ProductFiguresResponse(StockMapper.toRef(figures.product()),
                StockMapper.toResponse(figures.stock().stock()), toFigures(figures.stock()),
                toResponse(figures.averagePrice()),
                toResponse(figures.lastPurchase()), toResponse(figures.usage()));
    }

    private static @Nullable AveragePriceResponse toResponse(ProductFigures.@Nullable AveragePrice average) {
        return average == null ? null : new AveragePriceResponse(average.from(), average.to(),
                StockMapper.toRef(average.unit()), average.price(), average.count(), average.notComparable(),
                average.readable() == null ? null : new ReadablePriceResponse(average.readable().price(),
                        StockMapper.toRef(average.readable().unit()), average.readable().count()));
    }

    private static StockFiguresResponse toFigures(ProductStockDetails stock) {
        return new StockFiguresResponse(stock.entries(), StockMapper.toResponse(stock.opened()), stock.value(),
                stock.entriesAtLastPrice(), stock.entriesWithoutPrice());
    }

    private static @Nullable LastPurchaseResponse toResponse(@Nullable LastPurchase last) {
        return last == null ? null : new LastPurchaseResponse(last.transactionId(), last.date(),
                StockMapper.toRef(last.store()), new UnitAmount(last.amount(), StockMapper.toRef(last.unit())),
                last.price());
    }

    private static UsageResponse toResponse(ProductUsage usage) {
        UnitRef unit = StockMapper.toRef(usage.unit());
        return new UsageResponse(usage.from(), usage.to(), toResponse(usage.consumption(), unit),
                toResponse(usage.spoilage(), unit));
    }

    private static UsedAmountResponse toResponse(ProductUsage.Used used, UnitRef unit) {
        return new UsedAmountResponse(used.amount() == null ? null : new UnitAmount(used.amount(), unit),
                used.notConverted().stream()
                        .map(apart -> new UnitAmount(apart.amount(), StockMapper.toRef(apart.unit()))).toList());
    }
}
