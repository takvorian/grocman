package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.common.domain.BookingType;
import de.tiktak.grocman.masterdata.domain.InstallationCalendar;
import de.tiktak.grocman.masterdata.domain.UnitSummary;
import de.tiktak.grocman.stock.persistence.StockBookingRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Component;

/**
 * The last purchase of a product (W04.2), read from the journal and not from the price history: a purchase without
 * price is one too. A purchase that was reversed is none; found or cooked stock was not bought. The last one is that of
 * the latest day, of one day the one recorded last; a day that was left out is that of the booking.
 */
@Component
class LastPurchases {

    private static final Limit ONE = Limit.of(1);

    private final StockBookingRepository bookings;
    private final InstallationCalendar calendar;

    LastPurchases(StockBookingRepository bookings, InstallationCalendar calendar) {
        this.bookings = bookings;
        this.calendar = calendar;
    }

    Optional<LastPurchase> find(long productId) {
        return Stream.concat(bookings.findPurchasesByDay(productId, BookingType.PURCHASE, ONE).stream(),
                        withoutDay(productId).stream())
                .max(Comparator.comparing(this::dayOf).thenComparing(PurchaseDay::rowId))
                .map(last -> describe(last, productId));
    }

    private List<PurchaseDay> withoutDay(long productId) {
        return bookings.findLastPurchaseWithoutDay(productId, BookingType.PURCHASE)
                .map(moment -> bookings.findPurchasesWithoutDay(productId, BookingType.PURCHASE,
                        calendar.startOf(calendar.dayOf(moment)), ONE)).orElse(List.of());
    }

    private LocalDate dayOf(PurchaseDay purchase) {
        return dayOfRow(purchase.purchasedOn(), purchase);
    }

    /** The day of a row of the same booking. */
    private LocalDate dayOfRow(@Nullable LocalDate purchasedOn, PurchaseDay booked) {
        return purchasedOn == null ? calendar.dayOf(booked.occurredAt()) : purchasedOn;
    }

    /** All lines of the product in the same booking, of the same day and store, are one purchase. */
    private LastPurchase describe(PurchaseDay last, long productId) {
        List<StockBooking> rows = bookings.findByTransaction(last.transactionId()).stream()
                .filter(row -> row.getProduct().getId() == productId).toList();
        StockBooking latest = rows.stream().filter(row -> row.getId() == last.rowId()).findFirst().orElseThrow();
        List<StockBooking> bought = rows.stream()
                .filter(row -> dayOfRow(row.getAfter().purchasedOn(), last).equals(dayOf(last))
                        && Objects.equals(latest.getAfter().store(), row.getAfter().store())).toList();
        return new LastPurchase(last.transactionId(), dayOf(last), StockViews.store(latest.getAfter().store()),
                bought.stream().map(StockBooking::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add),
                UnitSummary.of(latest.getUnit()), price(bought));
    }

    /** What the rows cost together; {@code null} when one has no price: the others are not the whole purchase. */
    private static @Nullable BigDecimal price(List<StockBooking> bought) {
        BigDecimal price = BigDecimal.ZERO;
        for (StockBooking row : bought) {
            BigDecimal perUnit = row.getAfter().pricePerUnit();
            if (perUnit == null) {
                return null;
            }
            price = price.add(EntryPrice.unrounded(perUnit, row.getAmount()));
        }
        return EntryPrice.shown(price);
    }
}
