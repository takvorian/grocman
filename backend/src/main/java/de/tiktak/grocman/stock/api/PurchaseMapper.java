package de.tiktak.grocman.stock.api;

import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.masterdata.domain.PriceProposal;
import de.tiktak.grocman.stock.domain.BookingHead;
import de.tiktak.grocman.stock.domain.BookingSource;
import de.tiktak.grocman.stock.domain.BookingView;
import de.tiktak.grocman.stock.domain.PurchaseDraft;
import de.tiktak.grocman.stock.domain.PurchasePreview;
import java.util.Iterator;
import java.util.List;
import java.util.stream.IntStream;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/** Maps purchases and their previews. */
@Component
public class PurchaseMapper {

    private final StockMapper stock;
    private final LineNames names;

    public PurchaseMapper(StockMapper stock, LineNames names) {
        this.stock = stock;
        this.names = names;
    }

    /**
     * Finds the records the lines name (API-SCRIPT-2); in the transaction of a booking before its locks.
     *
     * @throws ValidationException 400 for names that are blank or stand beside an id
     * @throws de.tiktak.grocman.common.error.BusinessRuleException 422 {@code NAME_NOT_RESOLVED}
     */
    public PurchaseDraft toDraft(PurchaseRequest request, BookingSource source) {
        List<LineNames.Given> given = IntStream.range(0, request.lines().size())
                .mapToObj(index -> given("lines[" + index + "].", request.lines().get(index))).toList();
        List<FieldViolation> violations = given.stream().map(LineNames::violationsOf).flatMap(List::stream).toList();
        if (!violations.isEmpty()) {
            throw new ValidationException(violations);
        }
        Iterator<LineNames.Ids> ids = names.resolve(given).iterator();
        return new PurchaseDraft(new BookingHead(request.keyId(), request.occurredAt(), request.note(), source),
                request.lines().stream().map(line -> toDraft(line, ids.next())).toList(),
                !Boolean.FALSE.equals(request.useDefaults()));
    }

    private static LineNames.Given given(String path, PurchaseLineRequest line) {
        return new LineNames.Given(path, line.productId(), line.productName(), line.unit(), line.unitName(),
                line.locationId(), line.locationName(), line.storeId(), line.storeName());
    }

    private static PurchaseDraft.Line toDraft(PurchaseLineRequest line, LineNames.Ids ids) {
        return new PurchaseDraft.Line(ids.productId(), line.productBarcodeId(), line.amount(), ids.unit(),
                ids.locationId(), line.dueDate(), line.chillFrom(), line.price(), ids.storeId(),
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
                line.frozenOn(), line.notFreezable(), toResponse(line.priceProposal()));
    }

    private static PurchasePreviewResponse.@Nullable PriceProposalResponse toResponse(
            @Nullable PriceProposal proposal) {
        return proposal == null ? null : new PurchasePreviewResponse.PriceProposalResponse(proposal.price(),
                proposal.date(), StockMapper.toRef(proposal.store()));
    }
}
