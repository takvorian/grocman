package de.tiktak.grocman.stock.api;

import de.tiktak.grocman.stock.domain.BookingHead;
import de.tiktak.grocman.stock.domain.BookingSource;
import de.tiktak.grocman.stock.domain.BookingView;
import de.tiktak.grocman.stock.domain.CorrectionDraft;
import de.tiktak.grocman.stock.domain.CorrectionPreview;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/** Maps corrections and their previews. */
@Component
public class CorrectionMapper {

    private final StockMapper stock;
    private final LineNames names;

    public CorrectionMapper(StockMapper stock, LineNames names) {
        this.stock = stock;
        this.names = names;
    }

    /**
     * Finds the records the lines name (API-SCRIPT-2) before anything is locked; what is wrong with a line or a name
     * stands in the draft, because a closed entry is reported before it.
     */
    public CorrectionDraft toDraft(CorrectionRequest request, BookingSource source) {
        return new CorrectionDraft(new BookingHead(request.keyId(), request.occurredAt(), request.note(), source),
                CorrectionLines.toDraft(request.lines(), names), !Boolean.FALSE.equals(request.useDefaults()));
    }

    public CorrectionResponse toResponse(BookingView booking) {
        BookingResponse response = stock.toResponse(booking);
        return new CorrectionResponse(response.transaction(), response.entries(), null);
    }

    public CorrectionResponse toResponse(CorrectionPreview preview) {
        return new CorrectionResponse(null, List.of(), new CorrectionPreviewResponse(preview.occurredAt(),
                StockMapper.toRef(preview.key()), preview.keyRequired(),
                preview.lines().stream().map(CorrectionMapper::toResponse).toList()));
    }

    private static CorrectionPreviewResponse.CorrectionPreviewLineResponse toResponse(CorrectionPreview.Line line) {
        return new CorrectionPreviewResponse.CorrectionPreviewLineResponse(line.stockEntryId(),
                StockMapper.toRef(line.product()), toResponse(line.before()), toResponse(line.after()),
                line.difference(), StockMapper.toRef(line.unit()), line.enteredDifference(),
                StockMapper.toRef(line.enteredUnit()), line.value(), line.notFreezable(), line.warnings());
    }

    private static CorrectionPreviewResponse.@Nullable CorrectedContentResponse toResponse(
            CorrectionPreview.@Nullable Content content) {
        return content == null ? null : new CorrectionPreviewResponse.CorrectedContentResponse(
                content.amount() == null ? null : StockMapper.toResponse(content.amount()),
                StockMapper.toRef(content.state()), StockMapper.toRef(content.location()), content.dueDate(),
                content.chillFrom(), content.purchasedOn(), content.pricePerUnit(), content.value(), content.opened(),
                content.openedOn(), content.frozenOn(), StockMapper.toRef(content.containerType()),
                content.tareWeight(), content.statuses());
    }
}
