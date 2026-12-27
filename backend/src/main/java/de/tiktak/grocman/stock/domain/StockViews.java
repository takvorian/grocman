package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.key.domain.BookingKeyService;
import de.tiktak.grocman.key.domain.KeyTag;
import de.tiktak.grocman.masterdata.domain.ContainerType;
import de.tiktak.grocman.masterdata.domain.Location;
import de.tiktak.grocman.masterdata.domain.RecordRef;
import de.tiktak.grocman.masterdata.domain.Store;
import de.tiktak.grocman.masterdata.domain.UnitSummary;
import de.tiktak.grocman.security.domain.UserDirectory;
import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/** Makes the views of entries and transactions, inside the transaction that read or booked them. */
@Component
class StockViews {

    private final StockAmounts amounts;
    private final BookingKeyService keys;
    private final UserDirectory users;

    StockViews(StockAmounts amounts, BookingKeyService keys, UserDirectory users) {
        this.amounts = amounts;
        this.keys = keys;
        this.users = users;
    }

    BookingView booking(BookedTransaction booked) {
        return new BookingView(transaction(booked),
                entries(booked.rows().stream().map(StockBooking::getStockEntry).toList()));
    }

    /** One view per entry, in their order; the second amounts are converted together. */
    List<StockEntryView> entries(List<StockEntry> entries) {
        List<StockAmount> described = amounts.describe(entries.stream().map(entry -> new StockAmounts.Item(
                entry.getProduct(), entry.getProductBarcodeId(), entry.getContent().amount())).toList());
        List<StockEntryView> views = new ArrayList<>();
        for (int index = 0; index < entries.size(); index++) {
            views.add(entry(entries.get(index), described.get(index)));
        }
        return views;
    }

    private static StockEntryView entry(StockEntry entry, StockAmount amount) {
        EntryContent content = entry.getContent();
        return new StockEntryView(entry.getId(), entry.getVersion(), RecordRef.of(entry.getProduct()),
                StateView.of(content.state()), amount, RecordRef.of(content.location()), content.dueDate(),
                content.chillFrom(), content.purchasedOn(), EntryPrice.shown(content.pricePerUnit()),
                EntryPrice.value(content.pricePerUnit(), content.amount()), store(entry.getStore()),
                entry.getProductBarcodeId(), content.opened(), content.openedOn(), content.frozenOn(),
                containerType(content.containerType()), content.tareWeight(), entry.getNote(), entry.getClosedAt(),
                entry.getExternalRef(), entry.getCreatedAt());
    }

    StockTransactionView transaction(BookedTransaction booked) {
        StockTransaction transaction = booked.transaction();
        Long keyId = transaction.getKeyId();
        KeyTag key = keyId == null ? null : keys.findTags(List.of(keyId)).stream().findFirst().orElse(null);
        Long userId = transaction.getUserId();
        return new StockTransactionView(transaction.getId(), transaction.getBookingType(), key,
                transaction.getOccurredAt(), transaction.getCreatedAt(), userId,
                userId == null ? null : users.displayNames(List.of(userId)).get(userId), transaction.getSource(),
                transaction.getNote(), transaction.getReferenceType(), transaction.getReferenceId(),
                transaction.getReversesTransactionId(), transaction.getReversedByTransactionId(),
                booked.rows().stream().map(StockViews::row).toList());
    }

    private static StockTransactionView.Row row(StockBooking row) {
        EntryContent before = row.getBefore();
        EntryContent after = row.getAfter();
        return new StockTransactionView.Row(row.getId(), row.getStockEntry().getId(), RecordRef.of(row.getProduct()),
                row.isEntryCreated(), row.getAmount(), UnitSummary.of(row.getUnit()), row.getEnteredAmount(),
                row.getEnteredUnit() == null ? null : UnitSummary.of(row.getEnteredUnit()),
                EntryPrice.shown(after.pricePerUnit()), EntryPrice.value(after.pricePerUnit(), row.getAmount()),
                before == null ? null : location(before.location()), location(after.location()),
                before == null ? null : StateView.of(before.state()), StateView.of(after.state()),
                before == null ? null : before.dueDate(), after.dueDate(),
                before == null ? null : before.opened(), after.opened());
    }

    static @Nullable RecordRef location(@Nullable Location location) {
        return location == null ? null : RecordRef.of(location);
    }

    static @Nullable RecordRef store(@Nullable Store store) {
        return store == null ? null : RecordRef.of(store);
    }

    static @Nullable RecordRef containerType(@Nullable ContainerType type) {
        return type == null ? null : new RecordRef(type.getId(), type.getName());
    }
}
