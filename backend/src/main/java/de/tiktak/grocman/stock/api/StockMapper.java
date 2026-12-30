package de.tiktak.grocman.stock.api;

import de.tiktak.grocman.common.api.ProductStockResponse;
import de.tiktak.grocman.common.api.Ref;
import de.tiktak.grocman.common.api.StateAmountResponse;
import de.tiktak.grocman.common.api.StockAmountResponse;
import de.tiktak.grocman.common.api.StockStateRef;
import de.tiktak.grocman.common.api.UnitRef;
import de.tiktak.grocman.key.domain.KeyTag;
import de.tiktak.grocman.masterdata.domain.RecordRef;
import de.tiktak.grocman.masterdata.domain.UnitSummary;
import de.tiktak.grocman.stock.domain.BookingView;
import de.tiktak.grocman.stock.domain.ProductStock;
import de.tiktak.grocman.stock.domain.StateAmount;
import de.tiktak.grocman.stock.domain.StateView;
import de.tiktak.grocman.stock.domain.StockAmount;
import de.tiktak.grocman.stock.domain.StockEntryChanges;
import de.tiktak.grocman.stock.domain.StockEntryView;
import de.tiktak.grocman.stock.domain.StockTransactionView;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/** Maps stock entries and transactions, the same for every booking type. */
@Component
public class StockMapper {

    public BookingResponse toResponse(BookingView booking) {
        return new BookingResponse(toResponse(booking.transaction()),
                booking.entries().stream().map(this::toResponse).toList());
    }

    public StockEntryResponse toResponse(StockEntryView entry) {
        return new StockEntryResponse(entry.id(), entry.version(), toRef(entry.product()), toRef(entry.state()),
                toResponse(entry.amount()), toRef(entry.location()), entry.dueDate(), entry.chillFrom(),
                entry.purchasedOn(), entry.pricePerUnit(), entry.value(), toRef(entry.store()),
                entry.productBarcodeId(), entry.opened(), entry.openedOn(), entry.frozenOn(),
                toRef(entry.containerType()), entry.tareWeight(), entry.note(), entry.closedAt(),
                entry.externalRef(), entry.createdAt());
    }

    public StockTransactionResponse toResponse(StockTransactionView view) {
        return new StockTransactionResponse(view.id(), view.type(), toRef(view.key()), view.occurredAt(),
                view.createdAt(), view.userId(), view.userName(), view.source(), view.note(), view.referenceType(),
                view.referenceId(), view.reversesTransactionId(), view.reversedByTransactionId(),
                view.rows().stream().map(StockMapper::toResponse).toList());
    }

    static StockBookingResponse toResponse(StockTransactionView.Row row) {
        return new StockBookingResponse(row.id(), row.stockEntryId(), toRef(row.product()), row.entryCreated(),
                row.amount(), row.amountOld(), row.amountNew(), toRef(row.unit()), row.enteredAmount(),
                toRef(row.enteredUnit()), row.pricePerUnit(), row.value(), toRef(row.locationFrom()),
                toRef(row.locationTo()), toRef(row.stateFrom()), toRef(row.stateTo()), row.dueDateOld(),
                row.dueDateNew(), row.chillFromOld(), row.chillFromNew(), row.openedOld(), row.openedNew());
    }

    public StockEntryChanges toChanges(StockEntryPatchRequest request) {
        return new StockEntryChanges(request.note(), request.containerTypeId(), request.tareWeight());
    }

    static StockAmountResponse toResponse(StockAmount amount) {
        StockAmount.SecondAmount second = amount.second();
        return new StockAmountResponse(amount.amount(), toRef(amount.unit()), second == null ? null
                : new StockAmountResponse.SecondAmountResponse(second.amount(), toRef(second.unit())));
    }

    static List<StateAmountResponse> toStateAmounts(List<StateAmount> byState) {
        return byState.stream().map(amount -> new StateAmountResponse(toRef(amount.state()),
                toResponse(amount.amount()))).toList();
    }

    static ProductStockResponse toResponse(ProductStock stock) {
        return new ProductStockResponse(toResponse(stock.amount()), toStateAmounts(stock.byState()));
    }

    static @Nullable Ref toRef(@Nullable RecordRef record) {
        return record == null ? null : new Ref(record.id(), record.name());
    }

    static @Nullable UnitRef toRef(@Nullable UnitSummary unit) {
        return unit == null ? null
                : new UnitRef(unit.id(), unit.name(), unit.namePlural(), unit.abbreviation(), unit.decimals(),
                        unit.kind());
    }

    static @Nullable BookingKeyRef toRef(@Nullable KeyTag key) {
        return key == null ? null : new BookingKeyRef(key.id(), key.name(), key.color());
    }

    static @Nullable StockStateRef toRef(@Nullable StateView state) {
        return state == null ? null : new StockStateRef(state.id(), state.name(), state.color());
    }
}
