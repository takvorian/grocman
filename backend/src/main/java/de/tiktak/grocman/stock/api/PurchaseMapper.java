package de.tiktak.grocman.stock.api;

import de.tiktak.grocman.stock.domain.BookingHead;
import de.tiktak.grocman.stock.domain.BookingSource;
import de.tiktak.grocman.stock.domain.BookingView;
import de.tiktak.grocman.stock.domain.PurchaseDraft;
import de.tiktak.grocman.stock.domain.PurchasePreview;
import java.util.List;
import org.springframework.stereotype.Component;

/** Maps purchases and their previews. */
@Component
public class PurchaseMapper {

    private final StockMapper stock;

    public PurchaseMapper(StockMapper stock) {
        this.stock = stock;
    }

    public PurchaseDraft toDraft(PurchaseRequest request, BookingSource source) {
        return new PurchaseDraft(new BookingHead(request.keyId(), request.occurredAt(), request.note(), source),
                request.lines().stream().map(PurchaseMapper::toDraft).toList(),
                !Boolean.FALSE.equals(request.useDefaults()));
    }

    private static PurchaseDraft.Line toDraft(PurchaseLineRequest line) {
        return new PurchaseDraft.Line(line.productId(), line.productBarcodeId(), line.amount(), line.unit(),
                line.locationId(), line.dueDate(), line.chillFrom(), line.price(), line.storeId(),
                line.purchasedOn(), Boolean.TRUE.equals(line.opened()), line.containerTypeId(), line.tareWeight(),
                line.note(), Boolean.TRUE.equals(line.confirmNotFreezable()));
    }

    public PurchaseResponse toResponse(BookingView booking) {
        BookingResponse response = stock.toResponse(booking);
        return new PurchaseResponse(response.transaction(), response.entries(), null);
    }

    public PurchaseResponse toResponse(PurchasePreview preview) {
        return new PurchaseResponse(null, List.of(), new PurchasePreviewResponse(preview.occurredAt(),
                StockMapper.toRef(preview.key()), preview.keyRequired(),
                preview.lines().stream().map(PurchaseMapper::toResponse).toList()));
    }

    private static PurchasePreviewResponse.PurchasePreviewLineResponse toResponse(PurchasePreview.Line line) {
        return new PurchasePreviewResponse.PurchasePreviewLineResponse(StockMapper.toRef(line.product()),
                line.productBarcodeId(), line.amount(), StockMapper.toRef(line.unit()),
                line.stockAmount() == null ? null : StockMapper.toResponse(line.stockAmount()),
                StockMapper.toRef(line.location()), line.dueDate(), line.chillFrom(), line.purchasedOn(),
                line.price(), line.pricePerUnit(), StockMapper.toRef(line.store()), line.opened(),
                StockMapper.toRef(line.containerType()), line.tareWeight(), line.note(), line.openedOn(),
                line.frozenOn(), line.notFreezable());
    }
}
