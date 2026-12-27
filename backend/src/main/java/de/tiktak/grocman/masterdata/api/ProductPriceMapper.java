package de.tiktak.grocman.masterdata.api;

import de.tiktak.grocman.masterdata.domain.PriceChanges;
import de.tiktak.grocman.masterdata.domain.PriceDraft;
import de.tiktak.grocman.masterdata.domain.PriceHistory;
import de.tiktak.grocman.masterdata.domain.PriceStatistics;
import de.tiktak.grocman.masterdata.domain.ProductPriceView;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/** Maps requests and views of prices. */
@Component
public class ProductPriceMapper {

    private final UnitMapper units;

    public ProductPriceMapper(UnitMapper units) {
        this.units = units;
    }

    public PriceDraft toDraft(ProductPriceCreateRequest request) {
        return new PriceDraft(request.date(), request.storeId(), request.packPrice(), request.packAmount(),
                request.packUnitId(), request.productBarcodeId(), Boolean.TRUE.equals(request.discounted()),
                request.note());
    }

    public PriceChanges toChanges(ProductPricePatchRequest request) {
        return new PriceChanges(request.date(), request.storeId(), request.packPrice(), request.packAmount(),
                request.packUnitId(), request.productBarcodeId(), request.discounted(), request.note(),
                request.excluded());
    }

    public ProductPriceResponse toResponse(ProductPriceView view) {
        ProductPriceView.StoreRef store = view.store();
        ProductPriceView.BarcodeRef barcode = view.barcode();
        return new ProductPriceResponse(view.id(), view.version(), view.date(),
                store == null ? null
                        : new ProductPriceResponse.PriceStoreRef(store.id(), store.name(), store.color()),
                view.pricePerUnit(), units.toRef(view.unit()), view.packPrice(), view.packAmount(),
                units.toRef(view.packUnit()), view.stockAmount(),
                barcode == null ? null
                        : new ProductPriceResponse.PriceBarcodeRef(barcode.id(), barcode.barcode()),
                view.source(), view.discounted(), view.excluded(), view.note(),
                view.stockTransactionId());
    }

    public PriceHistoryResponse toResponse(PriceHistory history) {
        return new PriceHistoryResponse(history.from(), history.to(), units.toRef(history.unit()),
                history.entries().stream().map(entry -> new PriceHistoryResponse.PriceHistoryEntryResponse(
                        toResponse(entry.recorded()), entry.price())).toList(),
                toResponse(history.statistics()));
    }

    private static PriceHistoryResponse.@Nullable PriceStatisticsResponse toResponse(
            @Nullable PriceStatistics figures) {
        return figures == null ? null : new PriceHistoryResponse.PriceStatisticsResponse(figures.count(),
                figures.last(), figures.lowest(), figures.highest(), figures.mean(), figures.change(),
                figures.changePercent());
    }
}
