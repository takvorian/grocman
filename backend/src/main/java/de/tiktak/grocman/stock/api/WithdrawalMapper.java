package de.tiktak.grocman.stock.api;

import de.tiktak.grocman.key.domain.BookingType;
import de.tiktak.grocman.stock.domain.BookingHead;
import de.tiktak.grocman.stock.domain.BookingSource;
import de.tiktak.grocman.stock.domain.BookingView;
import de.tiktak.grocman.stock.domain.StockAmount;
import de.tiktak.grocman.stock.domain.WithdrawalDraft;
import de.tiktak.grocman.stock.domain.WithdrawalPreview;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/** Maps consumptions, spoilages and their previews. */
@Component
public class WithdrawalMapper {

    private final StockMapper stock;

    public WithdrawalMapper(StockMapper stock) {
        this.stock = stock;
    }

    public WithdrawalDraft toDraft(ConsumptionRequest request, BookingSource source) {
        return new WithdrawalDraft(BookingType.CONSUME,
                new BookingHead(request.keyId(), request.occurredAt(), request.note(), source),
                request.referenceType(), request.referenceId(), request.lines().stream()
                        .map(line -> new WithdrawalDraft.Line(line.stockEntryId(), line.productId(), line.stateId(),
                                line.productBarcodeId(), line.amount(), line.unit())).toList());
    }

    public WithdrawalDraft toDraft(SpoilageRequest request, BookingSource source) {
        return new WithdrawalDraft(BookingType.SPOIL,
                new BookingHead(request.keyId(), request.occurredAt(), request.note(), source),
                request.referenceType(), request.referenceId(), request.lines().stream()
                        .map(line -> new WithdrawalDraft.Line(line.stockEntryId(), null, null, null, line.amount(),
                                line.unit())).toList());
    }

    public WithdrawalResponse toResponse(BookingView booking) {
        BookingResponse response = stock.toResponse(booking);
        return new WithdrawalResponse(response.transaction(), response.entries(), null);
    }

    public WithdrawalResponse toResponse(WithdrawalPreview preview) {
        return new WithdrawalResponse(null, List.of(), new WithdrawalPreviewResponse(preview.occurredAt(),
                StockMapper.toRef(preview.key()), preview.keyRequired(),
                preview.lines().stream().map(this::toResponse).toList()));
    }

    private WithdrawalPreviewResponse.WithdrawalPreviewLineResponse toResponse(WithdrawalPreview.Line line) {
        return new WithdrawalPreviewResponse.WithdrawalPreviewLineResponse(StockMapper.toRef(line.product()),
                line.stockEntryId(), StockMapper.toRef(line.state()), line.amount(), StockMapper.toRef(line.unit()),
                amount(line.requested()), amount(line.available()), line.availableAsEntered(), amount(line.missing()),
                line.entries().stream().map(this::toResponse).toList());
    }

    private WithdrawalPreviewResponse.WithdrawalPreviewEntryResponse toResponse(WithdrawalPreview.Take take) {
        return new WithdrawalPreviewResponse.WithdrawalPreviewEntryResponse(stock.toResponse(take.entry()),
                amount(take.taken()), take.value(), amount(take.rest()));
    }

    private static @Nullable StockAmountResponse amount(@Nullable StockAmount amount) {
        return amount == null ? null : StockMapper.toResponse(amount);
    }
}
