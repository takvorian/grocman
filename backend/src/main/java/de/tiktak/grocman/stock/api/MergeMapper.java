package de.tiktak.grocman.stock.api;

import de.tiktak.grocman.stock.domain.BookingHead;
import de.tiktak.grocman.stock.domain.BookingSource;
import de.tiktak.grocman.stock.domain.BookingView;
import de.tiktak.grocman.stock.domain.MergeDraft;
import de.tiktak.grocman.stock.domain.MergePreview;
import java.util.List;
import org.springframework.stereotype.Component;

/** Maps merges and their previews (FM-BK-14). */
@Component
public class MergeMapper {

    private final StockMapper stock;

    public MergeMapper(StockMapper stock) {
        this.stock = stock;
    }

    public MergeDraft toDraft(MergeRequest request, BookingSource source) {
        return new MergeDraft(new BookingHead(request.keyId(), request.occurredAt(), request.note(), source),
                request.targetEntryId(), request.entries().stream()
                        .map(entry -> new MergeDraft.Entry(entry.stockEntryId(), entry.version())).toList(),
                request.locationId(), request.dueDateRule(),
                DivisionMapper.toDates(request.dueDate(), request.chillFrom(), request.leaveEmpty()), request.opened(),
                Boolean.TRUE.equals(request.confirmNotFreezable()), !Boolean.FALSE.equals(request.useDefaults()));
    }

    public MergeResponse toResponse(BookingView booking) {
        BookingResponse response = stock.toResponse(booking);
        return new MergeResponse(response.transaction(), response.entries(), null);
    }

    public MergeResponse toResponse(MergePreview preview) {
        return new MergeResponse(null, List.of(), new MergePreviewResponse(preview.occurredAt(),
                StockMapper.toRef(preview.key()), preview.keyRequired(), StockMapper.toRef(preview.product()),
                StockMapper.toRef(preview.state()), preview.targetEntryId(), preview.dueDateEarliest(),
                preview.dueDateLatest(), toResponse(preview.result())));
    }

    private static MergePreviewResponse.MergePreviewResultResponse toResponse(MergePreview.Result result) {
        return new MergePreviewResponse.MergePreviewResultResponse(StockMapper.toResponse(result.amount()),
                StockMapper.toRef(result.location()), result.dueDate(), result.chillFrom(), result.purchasedOn(),
                result.pricePerUnit(), result.value(), result.priceMissing(), StockMapper.toRef(result.store()),
                result.productBarcodeId(), result.opened(), result.openedOn(), result.frozenOn(),
                StockMapper.toRef(result.containerType()), result.tareWeight(), result.note(), result.freezing(),
                result.thawing(), result.notFreezable());
    }
}
