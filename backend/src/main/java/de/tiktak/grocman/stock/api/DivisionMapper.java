package de.tiktak.grocman.stock.api;

import de.tiktak.grocman.stock.domain.BookingHead;
import de.tiktak.grocman.stock.domain.BookingSource;
import de.tiktak.grocman.stock.domain.BookingView;
import de.tiktak.grocman.stock.domain.DivisionPreview;
import de.tiktak.grocman.stock.domain.EmptyField;
import de.tiktak.grocman.stock.domain.EmptyFields;
import de.tiktak.grocman.stock.domain.EnteredDates;
import de.tiktak.grocman.stock.domain.OpeningDraft;
import de.tiktak.grocman.stock.domain.SplitDraft;
import de.tiktak.grocman.stock.domain.TransferDraft;
import java.time.LocalDate;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/** Maps openings, transfers and splits, and their previews. */
@Component
public class DivisionMapper {

    private final StockMapper stock;

    public DivisionMapper(StockMapper stock) {
        this.stock = stock;
    }

    /** A switch that is on unless the request turns it off. */
    private static boolean isOn(@Nullable Boolean value) {
        return !Boolean.FALSE.equals(value);
    }

    public TransferDraft toDraft(TransferRequest request, BookingSource source) {
        return new TransferDraft(new BookingHead(request.keyId(), request.occurredAt(), request.note(), source),
                request.lines().stream().map(line -> new TransferDraft.Line(line.stockEntryId(), line.version(),
                        line.amount(), line.unit(), line.locationId(),
                        toDates(line.dueDate(), line.chillFrom(), line.leaveEmpty()),
                        Boolean.TRUE.equals(line.confirmNotFreezable()))).toList(),
                isOn(request.useDefaults()));
    }

    public OpeningDraft toDraft(OpeningRequest request, BookingSource source) {
        return new OpeningDraft(new BookingHead(request.keyId(), request.occurredAt(), request.note(), source),
                request.stockEntryId(), request.amount(), request.unit(), request.locationId(), request.move(),
                request.dueDate(), Boolean.TRUE.equals(request.confirmNotFreezable()), isOn(request.useDefaults()));
    }

    public SplitDraft toDraft(SplitRequest request, BookingSource source) {
        SplitRestRequest rest = request.rest();
        return new SplitDraft(new BookingHead(request.keyId(), request.occurredAt(), request.note(), source),
                request.stockEntryId(), request.version(),
                request.parts().stream().map(part -> new SplitDraft.Part(part.amount(), part.unit(),
                        new SplitDraft.Changes(part.locationId(), part.opened(),
                                toContainer(part.container()), Boolean.TRUE.equals(part.confirmNotFreezable()),
                                toDates(part.dueDate(), part.chillFrom(), part.leaveEmpty())))).toList(),
                rest == null ? null : new SplitDraft.Changes(rest.locationId(), rest.opened(),
                        toContainer(rest.container()), Boolean.TRUE.equals(rest.confirmNotFreezable()),
                        toDates(rest.dueDate(), rest.chillFrom(), rest.leaveEmpty())),
                isOn(request.useDefaults()));
    }

    static EnteredDates toDates(@Nullable LocalDate dueDate, @Nullable LocalDate chillFrom,
            @Nullable List<EmptyField> leaveEmpty) {
        return new EnteredDates(dueDate, chillFrom, EmptyFields.of(leaveEmpty));
    }

    private static SplitDraft.@Nullable Container toContainer(@Nullable SplitContainerRequest container) {
        return container == null ? null
                : new SplitDraft.Container(container.containerTypeId(), container.tareWeight());
    }

    public DivisionResponse toResponse(BookingView booking) {
        BookingResponse response = stock.toResponse(booking);
        return new DivisionResponse(response.transaction(), response.entries(), null);
    }

    public DivisionResponse toResponse(DivisionPreview preview) {
        return new DivisionResponse(null, List.of(), new DivisionPreviewResponse(preview.occurredAt(),
                StockMapper.toRef(preview.key()), preview.keyRequired(),
                preview.lines().stream().map(DivisionMapper::toResponse).toList()));
    }

    private static DivisionPreviewResponse.DivisionPreviewLineResponse toResponse(DivisionPreview.Line line) {
        return new DivisionPreviewResponse.DivisionPreviewLineResponse(line.stockEntryId(),
                StockMapper.toRef(line.product()), StockMapper.toRef(line.state()),
                line.parts().stream().map(DivisionMapper::toResponse).toList(),
                line.rest() == null ? null : toResponse(line.rest()));
    }

    static DivisionPreviewResponse.DivisionPreviewPartResponse toResponse(DivisionPreview.Part part) {
        return new DivisionPreviewResponse.DivisionPreviewPartResponse(part.newEntry(),
                StockMapper.toResponse(part.amount()), part.pricePerUnit(), part.value(),
                StockMapper.toRef(part.locationFrom()), StockMapper.toRef(part.location()), part.dueDateOld(),
                part.dueDate(), part.chillFromOld(), part.chillFrom(), part.opened(), part.openedOn(), part.frozenOn(),
                StockMapper.toRef(part.containerType()), part.tareWeight(), part.freezing(), part.thawing(),
                part.notFreezable());
    }
}
