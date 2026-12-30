package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.key.domain.BookingKeyService;
import de.tiktak.grocman.key.domain.KeyTag;
import de.tiktak.grocman.masterdata.domain.ContainerType;
import de.tiktak.grocman.masterdata.domain.Location;
import de.tiktak.grocman.masterdata.domain.RecordRef;
import de.tiktak.grocman.masterdata.domain.Store;
import de.tiktak.grocman.masterdata.domain.UnitSummary;
import de.tiktak.grocman.security.domain.UserDirectory;
import de.tiktak.grocman.stock.persistence.StockBookingRepository;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/** Makes the views of entries and transactions, inside the transaction that read or booked them. */
@Component
class StockViews {

    private final StockAmounts amounts;
    private final BookingKeyService keys;
    private final UserDirectory users;
    private final StockBookingRepository bookings;

    StockViews(StockAmounts amounts, BookingKeyService keys, UserDirectory users, StockBookingRepository bookings) {
        this.amounts = amounts;
        this.keys = keys;
        this.users = users;
        this.bookings = bookings;
    }

    BookingView booking(BookedTransaction booked) {
        return new BookingView(transaction(booked),
                entries(booked.rows().stream().map(StockBooking::getStockEntry).toList()));
    }

    /** One view per entry, in their order; the second amounts are converted together. */
    List<StockEntryView> entries(List<StockEntry> entries) {
        List<StockAmount> described = amounts.describe(entries.stream().map(entry -> new StockAmounts.Item(
                entry.getProduct(), entry.getProductBarcodeId(), entry.getContent().amount())).toList());
        Set<Long> inOtherUnit = closedInAnotherUnit(entries);
        List<StockEntryView> views = new ArrayList<>();
        for (int index = 0; index < entries.size(); index++) {
            StockEntry entry = entries.get(index);
            views.add(entry(entry, described.get(index),
                    inOtherUnit.contains(entry.getId()) ? null : entry.getContent().pricePerUnit()));
        }
        return views;
    }

    /** FM-U-6: a used-up entry keeps the price per unit it was closed with, which means nothing in another unit. */
    private Set<Long> closedInAnotherUnit(List<StockEntry> entries) {
        Set<Long> closed = entries.stream().filter(StockEntry::isClosed).map(StockEntry::getId)
                .collect(Collectors.toSet());
        return closed.isEmpty() ? Set.of() : bookings.findClosedInAnotherUnit(closed);
    }

    private static StockEntryView entry(StockEntry entry, StockAmount amount, @Nullable BigDecimal pricePerUnit) {
        EntryContent content = entry.getContent();
        return new StockEntryView(entry.getId(), entry.getVersion(), RecordRef.of(entry.getProduct()),
                StateView.of(content.state()), amount, RecordRef.of(content.location()), content.dueDate(),
                content.chillFrom(), content.purchasedOn(), EntryPrice.shown(pricePerUnit),
                EntryPrice.value(pricePerUnit, content.amount()), store(entry.getStore()),
                entry.getProductBarcodeId(), content.opened(), content.openedOn(), content.frozenOn(),
                containerType(content.containerType()), content.tareWeight(), entry.getNote(), entry.getClosedAt(),
                entry.getExternalRef(), entry.getCreatedAt());
    }

    StockTransactionView transaction(BookedTransaction booked) {
        return transactions(List.of(booked)).getFirst();
    }

    /** One view per transaction, in their order; the keys and the users of all are read together. */
    List<StockTransactionView> transactions(List<BookedTransaction> booked) {
        Map<Long, KeyTag> tags = keys.findTags(ids(booked, StockTransaction::getKeyId)).stream()
                .collect(Collectors.toMap(KeyTag::id, Function.identity()));
        Map<Long, String> names = users.displayNames(ids(booked, StockTransaction::getUserId));
        return booked.stream().map(next -> transaction(next, tags, names)).toList();
    }

    private static Set<Long> ids(List<BookedTransaction> booked, Function<StockTransaction, @Nullable Long> id) {
        return booked.stream().map(BookedTransaction::transaction).map(id).filter(Objects::nonNull)
                .collect(Collectors.toSet());
    }

    private static StockTransactionView transaction(BookedTransaction booked, Map<Long, KeyTag> tags,
            Map<Long, String> names) {
        StockTransaction transaction = booked.transaction();
        Long keyId = transaction.getKeyId();
        Long userId = transaction.getUserId();
        return new StockTransactionView(transaction.getId(), transaction.getBookingType(),
                keyId == null ? null : tags.get(keyId), transaction.getOccurredAt(), transaction.getCreatedAt(), userId,
                userId == null ? null : names.get(userId), transaction.getSource(), transaction.getNote(),
                transaction.getReferenceType(), transaction.getReferenceId(), transaction.getReversesTransactionId(),
                transaction.getReversedByTransactionId(), booked.rows().stream().map(StockViews::row).toList());
    }

    private static StockTransactionView.Row row(StockBooking row) {
        EntryContent before = row.getBefore();
        EntryContent after = row.getAfter();
        EntryContent held = row.isEntryCreated() ? null : before; // a created entry only comes from the other one
        return new StockTransactionView.Row(row.getId(), row.getStockEntry().getId(), RecordRef.of(row.getProduct()),
                row.isEntryCreated(), row.getAmount(), held == null ? null : held.amount(),
                after.amount(), UnitSummary.of(row.getUnit()), row.getEnteredAmount(),
                row.getEnteredUnit() == null ? null : UnitSummary.of(row.getEnteredUnit()),
                EntryPrice.shown(after.pricePerUnit()), EntryPrice.valueChange(held == null ? null
                        : EntryPrice.Share.of(held), EntryPrice.Share.of(after)),
                before == null ? null : location(before.location()), location(after.location()),
                before == null ? null : StateView.of(before.state()), StateView.of(after.state()),
                before == null ? null : before.dueDate(), after.dueDate(),
                before == null ? null : before.chillFrom(), after.chillFrom(),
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
