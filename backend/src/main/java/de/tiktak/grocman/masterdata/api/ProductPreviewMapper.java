package de.tiktak.grocman.masterdata.api;

import de.tiktak.grocman.common.api.Ref;
import de.tiktak.grocman.common.api.StockAmountResponse;
import de.tiktak.grocman.common.api.UnitRef;
import de.tiktak.grocman.masterdata.domain.InitialStockPreview;
import de.tiktak.grocman.masterdata.domain.ProductPreview;
import de.tiktak.grocman.masterdata.domain.RecordRef;
import de.tiktak.grocman.masterdata.domain.UnitSummary;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/** Maps the preview of a new product. */
@Component
public class ProductPreviewMapper {

    private final UnitMapper units;

    public ProductPreviewMapper(UnitMapper units) {
        this.units = units;
    }

    public ProductPreviewResponse toResponse(ProductPreview preview) {
        return new ProductPreviewResponse(refs(preview.units()), preview.barcodes().stream()
                .map(barcode -> new ProductPreviewResponse.PreviewedBarcodeResponse(barcode.barcode(),
                        refs(barcode.units()))).toList(),
                preview.initialStock() == null ? null : toResponse(preview.initialStock()));
    }

    private List<UnitRef> refs(List<UnitSummary> summaries) {
        return summaries.stream().map(units::toRef).toList();
    }

    private ProductPreviewResponse.InitialStockPreviewResponse toResponse(InitialStockPreview stock) {
        return new ProductPreviewResponse.InitialStockPreviewResponse(stock.occurredAt(),
                stock.key() == null ? null : new Ref(stock.key().id(), stock.key().name()), stock.keyRequired(),
                stock.lines().stream().map(this::toResponse).toList());
    }

    private ProductPreviewResponse.InitialStockPreviewLineResponse toResponse(InitialStockPreview.Line line) {
        return new ProductPreviewResponse.InitialStockPreviewLineResponse(line.amount(),
                line.unit() == null ? null : units.toRef(line.unit()),
                line.stockAmount() == null ? null : toResponse(line.stockAmount()), ref(line.location()),
                line.dueDate(), line.chillFrom(), line.purchasedOn(), line.price(), line.pricePerUnit(),
                ref(line.store()), line.opened(), line.openedOn(), line.frozenOn(), ref(line.containerType()),
                line.tareWeight(), line.note(), line.notFreezable());
    }

    private StockAmountResponse toResponse(InitialStockPreview.StockAmount amount) {
        return new StockAmountResponse(amount.amount(), units.toRef(amount.unit()), amount.secondUnit() == null ? null
                : new StockAmountResponse.SecondAmountResponse(amount.secondAmount(),
                        units.toRef(amount.secondUnit())));
    }

    private static @Nullable Ref ref(@Nullable RecordRef record) {
        return record == null ? null : new Ref(record.id(), record.name());
    }
}
