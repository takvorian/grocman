package de.tiktak.grocman.stock.api;

import de.tiktak.grocman.stock.domain.BookingHead;
import de.tiktak.grocman.stock.domain.BookingSource;
import de.tiktak.grocman.stock.domain.BookingView;
import de.tiktak.grocman.stock.domain.StateChangeDraft;
import de.tiktak.grocman.stock.domain.StateChangePreview;
import java.util.List;
import org.springframework.stereotype.Component;

/** Maps state changes and their previews (FM-BK-15). */
@Component
public class StateChangeMapper {

    private final StockMapper stock;

    public StateChangeMapper(StockMapper stock) {
        this.stock = stock;
    }

    public StateChangeDraft toDraft(StateChangeRequest request, BookingSource source) {
        return new StateChangeDraft(new BookingHead(request.keyId(), request.occurredAt(), request.note(), source),
                request.lines().stream().map(StateChangeMapper::toLine).toList(),
                !Boolean.FALSE.equals(request.useDefaults()));
    }

    private static StateChangeDraft.Line toLine(StateChangeLineRequest line) {
        StateChangeResultRequest result = line.resultAmount();
        return new StateChangeDraft.Line(line.stockEntryId(), line.version(), line.actionId(), line.amount(),
                line.unit(), result == null ? null : new StateChangeDraft.Result(result.amount(), result.unit()),
                DivisionMapper.toDates(line.dueDate(), line.chillFrom(), line.leaveEmpty()),
                line.locationId(), Boolean.TRUE.equals(line.confirmNotFreezable()));
    }

    public StateChangeResponse toResponse(BookingView booking) {
        BookingResponse response = stock.toResponse(booking);
        return new StateChangeResponse(response.transaction(), response.entries(), null);
    }

    public StateChangeResponse toResponse(StateChangePreview preview) {
        return new StateChangeResponse(null, List.of(), new StateChangePreviewResponse(preview.occurredAt(),
                StockMapper.toRef(preview.key()), preview.keyRequired(),
                preview.lines().stream().map(StateChangeMapper::toResponse).toList()));
    }

    private static StateChangePreviewResponse.StateChangePreviewLineResponse toResponse(StateChangePreview.Line line) {
        return new StateChangePreviewResponse.StateChangePreviewLineResponse(line.stockEntryId(),
                StockMapper.toRef(line.product()), StockMapper.toRef(line.action()), line.yieldFactor(),
                line.dueMode(), line.dueDays(), StockMapper.toRef(line.stateFrom()),
                StockMapper.toRef(line.stateTo()), StockMapper.toResponse(line.taken()),
                line.priceMissing(),
                DivisionMapper.toResponse(line.result()),
                line.rest() == null ? null : DivisionMapper.toResponse(line.rest()));
    }
}
