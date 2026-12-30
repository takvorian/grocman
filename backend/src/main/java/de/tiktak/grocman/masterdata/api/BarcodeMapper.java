package de.tiktak.grocman.masterdata.api;

import de.tiktak.grocman.common.api.ProductStockResponse;
import de.tiktak.grocman.common.api.Ref;
import de.tiktak.grocman.common.api.UnitRef;
import de.tiktak.grocman.masterdata.domain.BarcodeDraft;
import de.tiktak.grocman.masterdata.domain.BarcodeLookup;
import de.tiktak.grocman.masterdata.domain.BarcodeView;
import de.tiktak.grocman.masterdata.domain.ScannedProduct;
import de.tiktak.grocman.masterdata.domain.UnitSummary;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/** Maps barcode requests, views and lookups. */
@Component
public class BarcodeMapper {

    private final UnitMapper units;

    public BarcodeMapper(UnitMapper units) {
        this.units = units;
    }

    public BarcodeDraft toDraft(BarcodeCreateRequest request) {
        return new BarcodeDraft(request.barcode(), request.amount(), request.unitId(), request.storeId(),
                request.lastPrice(), request.note());
    }

    public BarcodeDraft toDraft(BarcodeUpdateRequest request) {
        return new BarcodeDraft(request.barcode(), request.amount(), request.unitId(), request.storeId(),
                request.lastPrice(), request.note());
    }

    /** The barcodes of a new product; absent means none. */
    public List<BarcodeDraft> toDrafts(@Nullable List<BarcodeCreateRequest> requests) {
        return requests == null ? List.of() : requests.stream().map(this::toDraft).toList();
    }

    public BarcodeResponse toResponse(BarcodeView view) {
        return new BarcodeResponse(view.id(), view.version(), view.barcode(), view.amount(), unitRef(view.unit()),
                view.store() == null ? null : new Ref(view.store().id(), view.store().name()), view.lastPrice(),
                view.note());
    }

    public BarcodeLookupResponse toResponse(BarcodeLookup lookup, @Nullable ProductStockResponse stock) {
        BarcodeView barcode = lookup.barcode();
        return new BarcodeLookupResponse(barcode.id(), barcode.barcode(), toResponse(lookup.product(), stock),
                barcode.amount(), unitRef(barcode.unit()), barcode.lastPrice());
    }

    private ScannedProductResponse toResponse(ScannedProduct product, @Nullable ProductStockResponse stock) {
        return new ScannedProductResponse(product.id(), product.name(), product.active(), product.stockTracked(),
                product.pictureFileId(), units.toRef(product.stockUnit()), unitRef(product.purchaseUnit()),
                unitRef(product.consumeUnit()), stock);
    }

    private @Nullable UnitRef unitRef(@Nullable UnitSummary unit) {
        return unit == null ? null : units.toRef(unit);
    }
}
