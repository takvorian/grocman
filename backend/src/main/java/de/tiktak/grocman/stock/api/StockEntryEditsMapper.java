package de.tiktak.grocman.stock.api;

import de.tiktak.grocman.stock.api.StockEntriesPreviewResponse.StockEntriesPreviewBookingResponse;
import de.tiktak.grocman.stock.api.StockEntriesPreviewResponse.StockEntryPreviewResponse;
import de.tiktak.grocman.stock.domain.BookingSource;
import de.tiktak.grocman.stock.domain.StockEntryChanges;
import de.tiktak.grocman.stock.domain.StockEntryEdits;
import de.tiktak.grocman.stock.domain.StockEntryEditsPreview;
import de.tiktak.grocman.stock.domain.StockEntryEditsView;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/** Maps the common change of several stock entries (W06.6) and its preview. */
@Component
public class StockEntryEditsMapper {

    private final StockMapper stock;

    public StockEntryEditsMapper(StockMapper stock) {
        this.stock = stock;
    }

    public StockEntryEdits toEdits(StockEntriesPatchRequest request, BookingSource source) {
        return new StockEntryEdits(new StockEntryEdits.Head(request.transferKeyId(), request.correctionKeyId(),
                request.occurredAt(), request.note(), source),
                request.entries().stream().map(StockEntryEditsMapper::toLine).toList(),
                !Boolean.FALSE.equals(request.useDefaults()));
    }

    private static StockEntryEdits.Line toLine(StockEntryEditRequest entry) {
        return new StockEntryEdits.Line(entry.stockEntryId(), entry.version(), entry.dueDate(), entry.chillFrom(),
                entry.locationId().orElse(null), Boolean.TRUE.equals(entry.confirmNotFreezable()),
                new StockEntryChanges(entry.note(), entry.containerTypeId(), entry.tareWeight()));
    }

    public StockEntriesPatchResponse toResponse(StockEntryEditsView view) {
        return new StockEntriesPatchResponse(view.transactions().stream().map(stock::toResponse).toList(),
                view.entries().stream().map(stock::toResponse).toList(), null);
    }

    public StockEntriesPatchResponse toResponse(StockEntryEditsPreview preview) {
        return new StockEntriesPatchResponse(List.of(), List.of(), new StockEntriesPreviewResponse(
                preview.occurredAt(), toResponse(preview.transfer()), toResponse(preview.correction()),
                preview.entries().stream().map(StockEntryEditsMapper::toResponse).toList()));
    }

    private static @Nullable StockEntriesPreviewBookingResponse toResponse(
            StockEntryEditsPreview.@Nullable Booking booking) {
        return booking == null ? null
                : new StockEntriesPreviewBookingResponse(StockMapper.toRef(booking.key()), booking.keyRequired());
    }

    private static StockEntryPreviewResponse toResponse(StockEntryEditsPreview.Entry entry) {
        return new StockEntryPreviewResponse(entry.stockEntryId(), StockMapper.toRef(entry.product()),
                entry.transferred(), entry.corrected(), StockMapper.toRef(entry.locationFrom()),
                StockMapper.toRef(entry.location()), entry.dueDateOld(), entry.dueDate(), entry.chillFromOld(),
                entry.chillFrom(), entry.frozenOn(), StockMapper.toRef(entry.containerType()), entry.tareWeight(),
                entry.note(), entry.freezing(), entry.thawing(), entry.notFreezable());
    }
}
